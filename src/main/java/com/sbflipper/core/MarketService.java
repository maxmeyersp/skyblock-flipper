package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Keeps prices up to date in the background and watches for new auctions.
 *
 * How it stays fast and light:
 * <ul>
 *   <li>Bazaar prices refresh once a minute (Hypixel only updates them that often).</li>
 *   <li>The whole auction house (about 45 pages, roughly 55 MB) is only re-read every 15 minutes.</li>
 *   <li>In between, new auctions always appear on page 0, so only that one page is re-read, the
 *       moment Hypixel publishes it (once a minute). Around the expected time it asks "has this
 *       changed?" four times a second, which costs almost nothing until the answer is yes. Sold auctions
 *       are removed using Hypixel's "recently ended" list.</li>
 * </ul>
 * All state is touched from one background thread, never the game thread.
 */
public final class MarketService {
	private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
	private static final String AUCTIONS_URL = "https://api.hypixel.net/v2/skyblock/auctions?page=";
	private static final String ENDED_URL = "https://api.hypixel.net/v2/skyblock/auctions_ended";
	private static final String ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items";
	private static final long BAZAAR_TTL = 60_000;
	private static final int MAX_ALERTS_PER_UPDATE = 8;
	private static final long STATIC_TTL = 24L * 60 * 60 * 1000;
	/**
	 * What each upgrade is worth on each item. Rebuilt once a day by a job in the mod's repository from
	 * the sold auctions of the last weeks; the mod only fetches the finished file (a few hundred KB),
	 * keeps it on disk and looks for a newer one once a day.
	 */
	private static final String WEIGHTS_URL = "https://github.com/" + Updater.REPO + "/releases/download/data/weights.json.gz";
	private static final long WEIGHTS_TTL = 20L * 60 * 60 * 1000;
	/** While the new page is due: ask four times a second. If it is very late, ease off to once a second. */
	private static final long FAST_PROBE_MS = 250;
	private static final long FAST_PROBE_WINDOW = 20_000;
	/** Longest a live alert waits for the item's sales before going out without them. */
	private static final long SALES_WAIT_MS = 2500;

	private final Http http = new Http();
	private final Path cacheDir;
	private final Settings settings;
	private final Consumer<FlipFinder.Flip> onFlip;
	private final SalesHistory history;
	private final ScheduledExecutorService main = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "sbflipper-market"));
	private final ExecutorService pool = Executors.newFixedThreadPool(6, r -> daemon(r, "sbflipper-net"));

	private volatile PriceBook book;
	private volatile boolean active;
	private volatile String lastError = "";
	private volatile long lastLiveCheck;

	// Only touched on the "main" thread:
	private Bazaar bazaar;
	private long bazaarAt;
	private Auctions auctions;
	private long fullScanAt;
	private StaticData data;
	private long dataAt;
	private Weights weights = Weights.EMPTY;
	private long weightsCheckAt;
	private boolean partialStatic;
	private long retryAfter;
	private String pageZeroModified;
	private long nextProbeAt;
	private long probeDueAt;
	private Set<String> seen = new HashSet<>();

	public MarketService(Path cacheDir, Settings settings, Consumer<FlipFinder.Flip> onFlip) {
		this(cacheDir, settings, onFlip, null);
	}

	/**
	 * @param history sales history, used for the "sells well" filter and to sharpen values (may be null)
	 */
	public MarketService(Path cacheDir, Settings settings, Consumer<FlipFinder.Flip> onFlip, SalesHistory history) {
		this.history = history;
		this.cacheDir = cacheDir;
		this.settings = settings;
		this.onFlip = onFlip;
	}

	private static Thread daemon(Runnable r, String name) {
		Thread t = new Thread(r, name);
		t.setDaemon(true);
		t.setPriority(Thread.MIN_PRIORITY + 1);
		return t;
	}

	public void start() {
		main.scheduleWithFixedDelay(this::tick, 1000, 50, TimeUnit.MILLISECONDS);
	}

	/** Turn background updates on (while on Hypixel) or off. */
	public void setActive(boolean active) {
		this.active = active;
	}

	public boolean isActive() {
		return active;
	}

	/** Current prices, or null while the first download is still running. Safe from any thread. */
	public PriceBook book() {
		return book;
	}

	/** Prices that are at most a minute or so old; downloads first if needed. */
	public CompletableFuture<PriceBook> fresh() {
		return CompletableFuture.supplyAsync(() -> {
			retryAfter = 0;
			refresh();
			if (book == null) throw new RuntimeException(lastError.isEmpty() ? "Prices could not be loaded" : lastError);
			return book;
		}, main);
	}

	/** Forget everything so the next refresh downloads again (prices, recipes, item data). */
	public CompletableFuture<Void> clear() {
		return CompletableFuture.runAsync(() -> {
			bazaarAt = 0;
			fullScanAt = 0;
			dataAt = 0;
			retryAfter = 0;
			try {
				Files.deleteIfExists(cacheDir.resolve("neu-repo.zip"));
				Files.deleteIfExists(cacheDir.resolve("hypixel-items.json"));
			} catch (IOException ignored) {
			}
		}, main);
	}

	public String status() {
		PriceBook b = book;
		if (b == null) return lastError.isEmpty() ? "prices not loaded yet" : "prices not loaded: " + lastError;
		String s = b.bazaar().size() + " bazaar items, " + b.auctions().size() + " BIN auctions";
		if (lastLiveCheck > 0) s += ", last new-auction check " + (System.currentTimeMillis() - lastLiveCheck) / 1000 + "s ago";
		if (!lastError.isEmpty()) s += " (last error: " + lastError + ")";
		return s;
	}

	private void tick() {
		if (!active) return;
		try {
			if (System.currentTimeMillis() >= retryAfter) refresh();
			if (book != null) probe();
		} catch (Throwable t) {
			fail(t);
		}
	}

	private void fail(Throwable t) {
		Throwable cause = t;
		while (cause.getCause() != null && cause != cause.getCause()) cause = cause.getCause();
		lastError = String.valueOf(cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
		retryAfter = System.currentTimeMillis() + 15_000;
		nextProbeAt = Math.max(nextProbeAt, System.currentTimeMillis() + 5_000);
	}

	/** Downloads whatever is out of date. Each part fails on its own, so one bad download doesn't block the rest. */
	private void refresh() {
		long now = System.currentTimeMillis();
		boolean changed = false;
		boolean ok = true;

		if (data == null || now - dataAt >= STATIC_TTL) {
			try {
				data = loadStatic();
				// If only part of it loaded, try again in 5 minutes instead of tomorrow.
				dataAt = partialStatic ? now - STATIC_TTL + 5 * 60_000 : now;
				changed = true;
				if (partialStatic) ok = false;
			} catch (Exception e) {
				fail(e);
				ok = false;
				if (data == null) {
					data = StaticData.EMPTY;
					dataAt = now - STATIC_TTL + 5 * 60_000; // try again in 5 minutes
				}
			}
		}
		if (now >= weightsCheckAt) {
			weightsCheckAt = now + 30 * 60_000L;
			Weights loaded = loadWeights();
			if (loaded != null && loaded.time() != weights.time()) {
				weights = loaded;
				changed = true;
			}
		}
		if (bazaar == null || now - bazaarAt >= BAZAAR_TTL) {
			try {
				bazaar = Bazaar.parse(http.get(BAZAAR_URL));
				bazaarAt = now;
				changed = true;
			} catch (Exception e) {
				fail(e);
				ok = false;
			}
		}
		List<Auctions.Listing> fresh = null;
		if (auctions == null || now - fullScanAt >= Math.max(2, settings.fullScanMinutes) * 60_000L) {
			try {
				fresh = fullScan();
				fullScanAt = now;
				changed = true;
			} catch (Exception e) {
				fail(e);
				ok = false;
			}
		}
		if (changed && bazaar != null && auctions != null) {
			book = new PriceBook(bazaar, auctions, data, weights);
			if (ok) lastError = "";
		}
		if (fresh != null && settings.liveFlips && book != null) notifyFlips(fresh);
	}

	private StaticData loadStatic() throws IOException {
		Files.createDirectories(cacheDir);
		// The two sources are independent: if one is unreachable, still use the other.
		IOException problem = null;
		NeuRepo.Data neu = new NeuRepo.Data(List.of(), java.util.Map.of());
		try {
			Path zip = cacheDir.resolve("neu-repo.zip");
			if (stale(zip)) http.download(NeuRepo.ZIP_URL, zip);
			try (InputStream in = Files.newInputStream(zip)) {
				neu = NeuRepo.parseZip(in);
			}
		} catch (IOException e) {
			problem = new IOException("Couldn't load recipes: " + e.getMessage(), e);
		}
		StaticData result;
		try {
			Path items = cacheDir.resolve("hypixel-items.json");
			if (stale(items)) Files.writeString(items, http.get(ITEMS_URL));
			result = StaticData.parse(Files.readString(items), neu);
		} catch (IOException | RuntimeException e) {
			problem = new IOException("Couldn't load item data: " + e.getMessage(), e);
			result = new StaticData(java.util.Map.of(), java.util.Map.of(), neu.reforgeStones(), neu.recipes());
		}
		if (problem != null) {
			if (result.itemCount() == 0 && result.recipes().isEmpty()) throw problem;
			partialStatic = true;
			lastError = problem.getMessage();
		} else {
			partialStatic = false;
		}
		return result;
	}

	/**
	 * The upgrade weights: from disk, after fetching a newer file if the one on disk is about a day old.
	 * Never fails: without a file the mod works the weights out itself from each item's recent sales.
	 */
	private Weights loadWeights() {
		Path file = cacheDir.resolve("weights.json.gz");
		try {
			Files.createDirectories(cacheDir);
			if (!Files.exists(file) || System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() >= WEIGHTS_TTL) {
				http.download(WEIGHTS_URL, file);
			}
		} catch (IOException | RuntimeException ignored) {
			// not published yet or no connection: use the file from last time, if any
		}
		if (!Files.exists(file)) return null;
		try (InputStream in = new java.util.zip.GZIPInputStream(Files.newInputStream(file))) {
			return Weights.parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	/** The upgrade weights in use (empty until the file has loaded). */
	public Weights weights() {
		return weights;
	}

	private static boolean stale(Path file) throws IOException {
		return !Files.exists(file) || System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() >= STATIC_TTL;
	}

	/**
	 * Reads every auction page. Returns listings that were not known before (empty on the very first scan).
	 */
	private List<Auctions.Listing> fullScan() throws IOException {
		Auctions known = auctions == null ? Auctions.EMPTY : auctions;
		boolean first = auctions == null;
		Http.Response zero = http.get(AUCTIONS_URL + 0, null);
		if (zero.status() != 200) throw new IOException("HTTP " + zero.status() + " from auctions");
		Auctions.Page firstPage = Auctions.parsePage(zero.body(), known);
		List<CompletableFuture<Auctions.Page>> rest = new ArrayList<>();
		for (int page = 1; page < firstPage.totalPages(); page++) {
			int p = page;
			rest.add(CompletableFuture.supplyAsync(() -> {
				try {
					return Auctions.parsePage(http.get(AUCTIONS_URL + p), known);
				} catch (IOException e) {
					throw new RuntimeException(e.getMessage(), e);
				}
			}, pool));
		}
		List<Auctions.Listing> all = new ArrayList<>(firstPage.listings());
		Set<String> nowSeen = new HashSet<>(firstPage.nonBin());
		for (CompletableFuture<Auctions.Page> f : rest) {
			Auctions.Page page;
			try {
				page = f.join();
			} catch (RuntimeException e) {
				// The last pages can vanish while we read (auctions end); anything else is a real error.
				if (String.valueOf(e.getMessage()).contains("HTTP 404")) continue;
				throw e;
			}
			all.addAll(page.listings());
			nowSeen.addAll(page.nonBin());
		}
		List<Auctions.Listing> fresh = new ArrayList<>();
		for (Auctions.Listing l : all) {
			nowSeen.add(l.uuid());
			if (!first && !seen.contains(l.uuid())) fresh.add(l);
		}
		auctions = new Auctions(all);
		seen = nowSeen;
		pageZeroModified = zero.lastModified();
		scheduleProbe(zero.ageSeconds());
		return fresh;
	}

	/** Live flipper: checks page 0 for auctions listed since the last look. */
	private void probe() throws IOException {
		long now = System.currentTimeMillis();
		if (now < nextProbeAt) return;
		Http.Response r = http.get(AUCTIONS_URL + 0, pageZeroModified);
		lastLiveCheck = now;
		if (r.status() == 304) {
			nextProbeAt = now + (now - probeDueAt < FAST_PROBE_WINDOW ? FAST_PROBE_MS : 1000);
			return;
		}
		if (r.status() != 200) throw new IOException("HTTP " + r.status() + " from auctions");
		Auctions.Page page = Auctions.parsePage(r.body(), auctions);
		List<Auctions.Listing> fresh = new ArrayList<>();
		for (Auctions.Listing l : page.listings()) if (seen.add(l.uuid())) fresh.add(l);
		seen.addAll(page.nonBin());
		// Tell the player first, tidy up afterwards.
		if (settings.liveFlips) notifyFlips(fresh);

		pageZeroModified = r.lastModified();
		scheduleProbe(r.ageSeconds());
		Set<String> ended = Set.of();
		try {
			ended = endedAuctions();
		} catch (Exception ignored) {
		}
		if (!fresh.isEmpty() || !ended.isEmpty()) {
			auctions = auctions.with(fresh, ended);
			book = new PriceBook(bazaar, auctions, data, weights);
		}
	}

	/** The page is replaced once a minute: start asking half a second before the next one is due. */
	private void scheduleProbe(long ageSeconds) {
		probeDueAt = System.currentTimeMillis() + Math.max(1000, (60 - ageSeconds) * 1000 - 500);
		nextProbeAt = probeDueAt;
	}

	private void notifyFlips(List<Auctions.Listing> fresh) {
		PriceBook b = book;
		FlipFinder.Filters filters = settings.flipFilters();
		// First look on the plain value, so nothing is dropped just because its sales aren't loaded yet.
		List<FlipFinder.Flip> flips = new ArrayList<>();
		for (Auctions.Listing l : fresh) {
			FlipFinder.Flip flip = FlipFinder.candidate(l, b, filters, history == null ? null : history.peekSales(l.info()));
			if (flip != null) flips.add(flip);
		}
		// Best first, and never flood the chat.
		flips.sort((x, y) -> Double.compare(y.profit(), x.profit()));
		int minSold = settings.flipMinSold;
		for (FlipFinder.Flip flip : flips.subList(0, Math.min(MAX_ALERTS_PER_UPDATE, flips.size()))) {
			if (history == null) {
				confirm(flip, b, filters, null);
				continue;
			}
			// Before alerting, check the candidate against what copies like it really sold for. The sales
			// are usually in memory; if not, one quick lookup. If that takes too long, it is judged on its
			// listings alone, with the cautious resale price that goes with that.
			history.salesAsync(flip.listing().info()).completeOnTimeout(null, SALES_WAIT_MS, TimeUnit.MILLISECONDS).thenAccept(sales -> {
				if (sales != null && minSold > 0 && SalesHistory.soldPerMonth(sales, System.currentTimeMillis()) < minSold) return;
				PriceBook current = book;
				confirm(flip, current == null ? b : current, filters, sales);
			});
		}
	}

	private void confirm(FlipFinder.Flip candidate, PriceBook b, FlipFinder.Filters filters, List<PriceBook.Sale> sales) {
		FlipFinder.Flip checked = FlipFinder.evaluateWith(candidate.listing(), b, filters, sales);
		if (checked != null) alert(checked);
	}

	private void alert(FlipFinder.Flip flip) {
		try {
			onFlip.accept(flip);
		} catch (RuntimeException ignored) {
		}
	}

	/** Auctions sold in the last minute, so they stop counting as "lowest BIN". */
	private Set<String> endedAuctions() throws IOException {
		JsonObject root = JsonParser.parseString(http.get(ENDED_URL)).getAsJsonObject();
		Set<String> ids = new HashSet<>();
		if (root.has("auctions")) {
			for (JsonElement el : root.getAsJsonArray("auctions")) {
				JsonObject a = el.getAsJsonObject();
				if (a.has("auction_id")) ids.add(a.get("auction_id").getAsString());
			}
		}
		return ids;
	}
}
