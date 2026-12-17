package com.sbflipper.tools;

import com.sbflipper.core.Auctions;
import com.sbflipper.core.Coins;
import com.sbflipper.core.Http;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.MarketService;
import com.sbflipper.core.PriceBook;
import com.sbflipper.core.SalesHistory;
import com.sbflipper.core.Settings;
import com.sbflipper.core.Weights;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The daily job behind the upgrade weights. It is not part of the mod: GitHub runs it once a day
 * (.github/workflows/weights.yml).
 *
 * It keeps a rolling 30 days of sold auctions for every auction house item: each run adds the sales
 * since the last run and drops the ones that have become older than 30 days. From that it fits, for
 * every item, what each upgrade is really worth on it ({@link Weights}) and what a plain copy goes for,
 * and writes the small weights file that the mod downloads. The mod itself never reads the sales.
 *
 * Sold auctions come from Coflnet's free API (https://sky.coflnet.com), which reaches 7 days back, so
 * the first run starts with a week and the window fills up to 30 days from there. Their limits are
 * respected: one request at a time, about one every 1.25 seconds.
 *
 * Usage: WeightsJob &lt;folder&gt; [--minutes=150] [--max-tags=N] [--no-crawl]
 * The folder holds sales.tsv.gz (the rolling sales), state.tsv (when each item was last read) and gets
 * weights.json.gz and weights-report.txt.
 */
public final class WeightsJob {
	private static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
	private static final int WINDOW_DAYS = 30;
	/** Busy items sell thousands a day; this many a day per item is plenty to fit weights from. */
	private static final int MAX_PER_DAY = 100;
	private static final int PAGE = 1000, MAX_PAGES = 8;
	private static final long REQUEST_GAP_MS = 1250;
	/** An item needs this many sales in the window before it gets weights of its own. */
	private static final int MIN_SALES = 25;
	/**
	 * Items whose sold copies never carry any upgrade are read every other day instead of daily, and
	 * only their newest sales are kept: there are no weights to fit, only what the item goes for.
	 */
	private static final long PLAIN_RECHECK = 2 * DAY;
	private static final int PLAIN_KEEP = 60, PLAIN_MIN_SALES = 5;
	private static final long RECHECK = 20 * HOUR;
	/**
	 * Goes up whenever ItemInfo reads something new off an item that changes its price.
	 * 2 (0.8.0): plain items keep their newest sales; Crown of Avarice coins collected.
	 * 3 (0.8.2): kill counters and unlocked gemstone slots.
	 */
	private static final int FORMAT = 3;

	/** When an item was last read, and whether any of its sold copies had an upgrade. */
	private record State(long crawled, boolean plain) {}

	private final Path dir;
	private final Http http = new Http();
	private final Map<String, Map<String, String>> store = new TreeMap<>(); // tag -> auction id -> line
	private final Map<String, Long> newest = new HashMap<>();
	private final Map<String, State> state = new TreeMap<>();
	private long lastRequest;
	private int requests, added;

	private WeightsJob(Path dir) {
		this.dir = dir;
	}

	public static void main(String[] args) throws Exception {
		if (args.length == 0) {
			System.err.println("usage: WeightsJob <folder> [--minutes=150] [--max-tags=N] [--no-crawl]");
			System.exit(2);
		}
		int minutes = 150, maxTags = Integer.MAX_VALUE;
		boolean crawl = true;
		for (String a : args) {
			if (a.startsWith("--minutes=")) minutes = Integer.parseInt(a.substring(10));
			else if (a.startsWith("--max-tags=")) maxTags = Integer.parseInt(a.substring(11));
			else if (a.equals("--no-crawl")) crawl = false;
		}
		Path dir = Path.of(args[0]);
		Files.createDirectories(dir);
		WeightsJob job = new WeightsJob(dir);
		System.exit(job.run(minutes, maxTags, crawl));
	}

	private int run(int minutes, int maxTags, boolean crawl) throws Exception {
		long now = System.currentTimeMillis();
		PriceBook book = new MarketService(dir.resolve("cache"), new Settings(), f -> {}).fresh().join();
		System.out.println("prices loaded: " + book.bazaar().size() + " bazaar items, " + book.auctions().size() + " BIN auctions");
		load();
		System.out.println("stored sales: " + count() + " of " + store.size() + " items");

		if (crawl) crawl(book, now + minutes * 60_000L, maxTags);
		prune(System.currentTimeMillis());
		long sales = count();
		System.out.println("after this run: " + sales + " sales of " + store.size() + " items (" + added + " new, " + requests + " requests)");
		if (sales == 0) {
			System.err.println("No sales at all: nothing to fit. Not writing a weights file.");
			return 1;
		}
		save();

		Weights weights = fit(book, sales);
		try (var out = new GZIPOutputStream(Files.newOutputStream(dir.resolve("weights.json.gz")))) {
			out.write(weights.toJson().getBytes(StandardCharsets.UTF_8));
		}
		Files.writeString(dir.resolve("weights-report.txt"), report(weights));
		System.out.println("weights for " + weights.size() + " items written (" + Files.size(dir.resolve("weights.json.gz")) / 1024 + " KB)");
		return 0;
	}

	// ---------------------------------------------------------------------------------------------
	// Reading new sales

	private void crawl(PriceBook book, long deadline, int maxTags) {
		// Every item with a BIN listing right now, plus every item we already have sales of.
		Map<String, Integer> listed = new HashMap<>();
		for (Auctions.Listing l : book.auctions().all()) {
			String tag = tagOf(l.priceKey());
			if (tag != null) listed.merge(tag, 1, Integer::sum);
		}
		for (String tag : store.keySet()) listed.putIfAbsent(tag, 0);
		for (String tag : state.keySet()) listed.putIfAbsent(tag, 0); // read before, nothing listed right now
		long now = System.currentTimeMillis();
		List<String> due = new ArrayList<>();
		for (String tag : listed.keySet()) {
			State s = state.get(tag);
			if (s == null || now - s.crawled() >= (s.plain() ? PLAIN_RECHECK : RECHECK)) due.add(tag);
		}
		// Never read before first (busiest first), then whatever has waited longest.
		due.sort(Comparator.<String>comparingLong(t -> state.containsKey(t) ? state.get(t).crawled() : 0)
				.thenComparing(t -> -listed.get(t)));
		System.out.println(listed.size() + " items known, " + due.size() + " due for reading");

		int done = 0, failures = 0, slowDowns = 0;
		for (String tag : due) {
			if (done >= maxTags || System.currentTimeMillis() >= deadline) break;
			try {
				readTag(tag);
				failures = 0;
				done++;
			} catch (SlowDown e) {
				if (++slowDowns > 5) {
					System.out.println("Asked to slow down too often: stopping for today.");
					break;
				}
				pause(60_000);
			} catch (IOException | RuntimeException e) {
				System.out.println("  " + tag + ": " + e);
				if (++failures >= 15) {
					System.out.println("Too many failures in a row: stopping for today.");
					break;
				}
			}
			if (done % 200 == 0 && done > 0) System.out.println("  " + done + " of " + due.size() + " items read, " + requests + " requests, " + added + " new sales");
		}
		System.out.println(done + " items read, " + (due.size() - done) + " left for the next run");
	}

	private static final class SlowDown extends IOException {}

	/** Reads an item's sold auctions, newest first, back to the ones we already have. */
	private void readTag(String tag) throws IOException {
		Map<String, String> lines = store.computeIfAbsent(tag, t -> new LinkedHashMap<>());
		long known = newest.getOrDefault(tag, 0L);
		boolean anyUpgrade = false;
		for (String line : lines.values()) {
			if (hasUpgrades(line)) {
				anyUpgrade = true;
				break;
			}
		}
		for (int page = 0; page < MAX_PAGES; page++) {
			pause(lastRequest + REQUEST_GAP_MS - System.currentTimeMillis());
			lastRequest = System.currentTimeMillis();
			requests++;
			Http.Response r = http.get("https://sky.coflnet.com/api/auctions/tag/" + URLEncoder.encode(tag, StandardCharsets.UTF_8)
					+ "/sold?page=" + page + "&pageSize=" + PAGE, null);
			if (r.status() == 429) throw new SlowDown();
			if (r.status() == 400 || r.status() == 404) break; // not an item Coflnet knows
			if (r.status() != 200) throw new IOException("HTTP " + r.status());
			int onPage = 0;
			long oldest = Long.MAX_VALUE;
			for (List<PriceBook.Sale> group : SalesHistory.parseSales(r.body()).values()) {
				for (PriceBook.Sale s : group) {
					onPage++;
					oldest = Math.min(oldest, s.end());
					String line = encode(s);
					if (lines.putIfAbsent(s.id(), line) == null) added++;
					newest.merge(tag, s.end(), Math::max);
					anyUpgrade |= hasUpgrades(line);
				}
			}
			if (onPage < PAGE - 50 || oldest <= known) break; // reached the end, or sales we already have
			if (!anyUpgrade) break; // a thousand sales and not one upgrade: nothing to learn from more
		}
		// Of an item that never carries an upgrade only the newest sales are kept: enough to say what
		// it goes for.
		if (!anyUpgrade && lines.size() > PLAIN_KEEP) {
			List<String> byAge = new ArrayList<>(lines.keySet());
			byAge.sort(Comparator.comparingLong((String id) -> Long.parseLong(lines.get(id).split("\t", 3)[1])).reversed());
			for (String id : byAge.subList(PLAIN_KEEP, byAge.size())) lines.remove(id);
		}
		if (lines.isEmpty()) store.remove(tag);
		state.put(tag, new State(System.currentTimeMillis(), !anyUpgrade));
	}

	private static void pause(long ms) {
		if (ms <= 0) return;
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Coflnet's name for an item: pets go by type (PET_TIGER), single enchanted books and runes are skipped. */
	private static String tagOf(String priceKey) {
		if (priceKey.startsWith("ENCHANTMENT_") || priceKey.contains("_RUNE_")) return null;
		return SalesHistory.tag(priceKey);
	}

	// ---------------------------------------------------------------------------------------------
	// The rolling window

	/** Drops sales older than 30 days and thins out items that sell more than {@value MAX_PER_DAY} a day. */
	private void prune(long now) {
		for (var it = store.entrySet().iterator(); it.hasNext(); ) {
			Map<String, String> lines = it.next().getValue();
			Map<String, List<String>> perDay = new HashMap<>(); // price key + day -> auction ids
			for (var line = lines.entrySet().iterator(); line.hasNext(); ) {
				var e = line.next();
				String[] f = e.getValue().split("\t", -1);
				long end = Long.parseLong(f[1]);
				if (end < now - WINDOW_DAYS * DAY) {
					line.remove();
					continue;
				}
				perDay.computeIfAbsent(f[3] + "@" + end / DAY, k -> new ArrayList<>()).add(e.getKey());
			}
			for (List<String> ids : perDay.values()) {
				if (ids.size() <= MAX_PER_DAY) continue;
				// Which ones stay must not depend on the time of day or the price: go by the auction id.
				ids.sort(Comparator.comparingInt(String::hashCode));
				for (String id : ids.subList(MAX_PER_DAY, ids.size())) lines.remove(id);
			}
			if (lines.isEmpty()) it.remove();
		}
	}

	private long count() {
		long n = 0;
		for (Map<String, String> lines : store.values()) n += lines.size();
		return n;
	}

	// One sale per line: id, end, price, price key, pet level, stars, reforge, upgrades, traits.

	private static String encode(PriceBook.Sale s) {
		ItemInfo i = s.info();
		StringBuilder b = new StringBuilder();
		b.append(s.id()).append('\t').append(s.end()).append('\t').append(Math.round(s.price())).append('\t').append(i.key()).append('\t')
				.append(i.petLevel()).append('\t').append(i.stars()).append('\t').append(i.reforge()).append('\t');
		boolean first = true;
		for (ItemInfo.Part p : i.parts()) {
			if (!first) b.append(',');
			first = false;
			b.append(p.priceId()).append('*').append(trim(p.qty())).append('*').append(trim(p.factor()));
		}
		b.append('\t');
		first = true;
		for (String t : i.traits()) {
			if (!first) b.append(',');
			first = false;
			b.append(URLEncoder.encode(t, StandardCharsets.UTF_8));
		}
		return b.toString();
	}

	private static String trim(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
	}

	private static boolean hasUpgrades(String line) {
		String[] f = line.split("\t", -1);
		return !f[7].isEmpty() || !f[8].isEmpty() || !f[5].equals("0") || !f[4].equals("0");
	}

	private static PriceBook.Sale decode(String line) {
		String[] f = line.split("\t", -1);
		List<ItemInfo.Part> parts = new ArrayList<>();
		boolean recomb = false;
		if (!f[7].isEmpty()) {
			for (String p : f[7].split(",")) {
				String[] q = p.split("\\*");
				parts.add(new ItemInfo.Part(ItemInfo.pretty(q[0]), q[0], Double.parseDouble(q[1]), Double.parseDouble(q[2])));
				recomb |= q[0].equals("RECOMBOBULATOR_3000");
			}
		}
		List<String> traits = new ArrayList<>();
		if (!f[8].isEmpty()) for (String t : f[8].split(",")) traits.add(URLDecoder.decode(t, StandardCharsets.UTF_8));
		ItemInfo info = new ItemInfo(f[3], 1, Integer.parseInt(f[4]), recomb, Integer.parseInt(f[5]), f[6], List.copyOf(parts), List.copyOf(traits));
		return new PriceBook.Sale(f[0], info, Double.parseDouble(f[2]), Long.parseLong(f[1]));
	}

	private void load() throws IOException {
		Path sales = dir.resolve("sales.tsv.gz");
		if (Files.exists(sales)) {
			try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(sales)), StandardCharsets.UTF_8))) {
				String tag = null;
				for (String line; (line = in.readLine()) != null; ) {
					if (line.startsWith("#")) {
						tag = line.substring(1);
						continue;
					}
					if (tag == null || line.isEmpty()) continue;
					int tab = line.indexOf('\t'), tab2 = line.indexOf('\t', tab + 1);
					store.computeIfAbsent(tag, t -> new LinkedHashMap<>()).put(line.substring(0, tab), line);
					newest.merge(tag, Long.parseLong(line.substring(tab + 1, tab2)), Math::max);
				}
			}
		}
		Path st = dir.resolve("state.tsv");
		if (Files.exists(st)) {
			for (String line : Files.readAllLines(st)) {
				String[] f = line.split("\t");
				if (f.length < 3) continue;
				boolean plain = f[2].equals("1");
				int format = f.length >= 4 ? Integer.parseInt(f[3]) : 1;
				// Sales are stored already read into upgrades and traits. When the mod learns to read
				// something new off an item (FORMAT goes up), sales stored before that lack it, so the
				// item starts over: its stored sales are dropped and it is read again (the history
				// service reaches a week back).
				if (format < FORMAT) {
					store.remove(f[0]);
					newest.remove(f[0]);
					state.put(f[0], new State(0, plain));
					continue;
				}
				state.put(f[0], new State(Long.parseLong(f[1]), plain));
			}
		}
	}

	private void save() throws IOException {
		try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(dir.resolve("sales.tsv.gz"))), StandardCharsets.UTF_8))) {
			for (Map.Entry<String, Map<String, String>> e : store.entrySet()) {
				out.write("#" + e.getKey() + "\n");
				for (String line : e.getValue().values()) {
					out.write(line);
					out.write('\n');
				}
			}
		}
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, State> e : state.entrySet()) {
			b.append(e.getKey()).append('\t').append(e.getValue().crawled()).append('\t').append(e.getValue().plain() ? 1 : 0).append('\t').append(FORMAT).append('\n');
		}
		Files.writeString(dir.resolve("state.tsv"), b.toString());
	}

	// ---------------------------------------------------------------------------------------------
	// Fitting

	private Weights fit(PriceBook book, long sales) {
		long now = System.currentTimeMillis();
		// First with only the built-in guesses, to learn what each kind of upgrade
		// fetches on items of each price range across the whole auction house ...
		Weights none = Weights.EMPTY;
		Map<String, List<double[]>> seen = new TreeMap<>(); // kind -> {tier, weight, sales with it}
		forEachItem(book, now, none, (key, fit, features, prices, ends) -> {
			if (fit.item().n() < 40) return;
			int tier = Weights.tier(fit.item().price());
			fit.item().classes().forEach((kind, weight) -> {
				int support = fit.support().getOrDefault(kind, 0);
				if (support >= 15 && !kind.equals("pet level")) seen.computeIfAbsent(kind, k -> new ArrayList<>()).add(new double[]{tier, weight, support});
			});
		});
		Map<String, double[]> tiers = new TreeMap<>();
		for (Map.Entry<String, List<double[]>> e : seen.entrySet()) {
			double[] t = new double[Weights.TIERS];
			for (int tier = 0; tier < Weights.TIERS; tier++) {
				int which = tier;
				List<double[]> group = e.getValue().stream().filter(x -> (int) x[0] == which).sorted(Comparator.comparingDouble(x -> x[1])).toList();
				// The weight in the middle, counting each item by how many of its sales had the upgrade.
				double total = group.stream().mapToDouble(x -> Math.min(x[2], 300)).sum(), run = 0;
				t[tier] = Double.NaN;
				if (group.size() < 5) continue;
				for (double[] x : group) {
					run += Math.min(x[2], 300);
					if (run >= total / 2) {
						t[tier] = x[1];
						break;
					}
				}
			}
			tiers.put(e.getKey(), t);
		}
		// ... then again with those as the starting point, so an item with few sales of some upgrade
		// leans on what that upgrade fetches on similar items.
		Weights priors = new Weights(now, sales, tiers, Map.of());
		Map<String, Weights.Item> items = new TreeMap<>();
		forEachItem(book, now, priors, (key, fit, features, prices, ends) -> {
			Weights.Item item = fit.item();
			Map<String, Double> kinds = new TreeMap<>();
			item.classes().forEach((kind, weight) -> {
				if (Math.abs(weight - priors.prior(kind, item.price())) >= 0.03) kinds.put(kind, weight);
			});
			// A single upgrade's weight was written relative to its kind: keep the kind if any of them is kept.
			for (String feature : item.features().keySet()) kinds.putIfAbsent(Weights.kindOf(feature), item.classes().get(Weights.kindOf(feature)));
			Weights.Item kept = new Weights.Item(item.n(), item.price(), kinds, item.features(), item.flat(), item.levels());
			// What a plain copy goes for now, measured with exactly the weights the mod will read.
			items.put(key, kept.withBase(Weights.base(priors.model(kept, kept.price()), features, prices, ends, now)));
		});
		return new Weights(now, sales, tiers, items);
	}

	private interface FitSink {
		void accept(String key, Weights.Fit fit, List<Map<String, Double>> features, double[] prices, long[] ends);
	}

	private void forEachItem(PriceBook book, long now, Weights priors, FitSink sink) {
		for (Map<String, String> lines : store.values()) {
			Map<String, List<PriceBook.Sale>> byKey = new HashMap<>();
			for (String line : lines.values()) {
				PriceBook.Sale s = decode(line);
				byKey.computeIfAbsent(s.info().key(), k -> new ArrayList<>()).add(s);
			}
			for (Map.Entry<String, List<PriceBook.Sale>> e : byKey.entrySet()) {
				List<PriceBook.Sale> sales = e.getValue();
				boolean plain = sales.stream().allMatch(x -> book.upgrades(x.info()).isEmpty());
				if (sales.size() < (plain ? PLAIN_MIN_SALES : MIN_SALES)) continue;
				// Pets: first what the pet sells for at each level, which then is the "cost" of its level.
				double[][] curve = e.getKey().startsWith("PET_") ? levelCurve(sales) : null;
				List<Map<String, Double>> features = new ArrayList<>(sales.size());
				double[] prices = new double[sales.size()];
				long[] ends = new long[sales.size()];
				for (int i = 0; i < prices.length; i++) {
					Map<String, Double> f = book.upgrades(sales.get(i).info());
					if (curve != null) {
						f = new HashMap<>(f);
						f.put("pet level", Weights.interpolate(curve, sales.get(i).info().petLevel()));
					}
					features.add(f);
					prices[i] = sales.get(i).price();
					ends[i] = sales.get(i).end();
				}
				double[] sorted = prices.clone();
				Arrays.sort(sorted);
				double typical = sorted[sorted.length / 2];
				// A plain item has no weights to fit: a handful of sales is enough to say what it goes for
				// (French Bread sells five times a week, for less than half of what the listings ask).
				Weights.Fit fit = plain ? new Weights.Fit(new Weights.Item(prices.length, typical, Map.of(), Map.of(), Map.of()), Map.of())
						: Weights.fit(features, prices, ends, now, kind -> priors.prior(kind, typical));
				if (fit != null) sink.accept(e.getKey(), new Weights.Fit(fit.item().withLevels(curve), fit.support()), features, prices, ends);
			}
		}
	}

	/** Price by level from the pets sold without a held item, skin or candy (all of them if those are few). */
	private static double[][] levelCurve(List<PriceBook.Sale> sales) {
		List<PriceBook.Sale> clean = sales.stream().filter(s -> s.info().parts().isEmpty() && s.info().traits().isEmpty()).toList();
		List<PriceBook.Sale> use = clean.size() >= 20 ? clean : sales;
		int[] levels = new int[use.size()];
		double[] prices = new double[use.size()];
		for (int i = 0; i < levels.length; i++) {
			levels[i] = use.get(i).info().petLevel();
			prices[i] = use.get(i).price();
		}
		return Weights.levelCurve(levels, prices);
	}

	/** A readable summary of the file, for checking by eye. */
	private String report(Weights w) {
		StringBuilder b = new StringBuilder();
		b.append("Upgrade weights from ").append(w.sales()).append(" sold auctions, ").append(w.size()).append(" items\n");
		long oldest = Long.MAX_VALUE;
		for (Map<String, String> lines : store.values()) for (String l : lines.values()) oldest = Math.min(oldest, Long.parseLong(l.split("\t", 3)[1]));
		b.append("Sales cover the last ").append(String.format("%.1f", (System.currentTimeMillis() - oldest) / (double) DAY)).append(" days\n\n");
		b.append("What each kind of upgrade fetches (share of its cost) on items priced under 2M / 2M-20M / 20M-200M / above:\n");
		w.tiers().forEach((kind, t) -> b.append(String.format("  %-18s %s%n", kind, Arrays.toString(t))));
		b.append("\nThe 60 items with the most sales:\n");
		w.items().entrySet().stream().sorted((x, y) -> y.getValue().n() - x.getValue().n()).limit(60).forEach(e -> {
			Weights.Item i = e.getValue();
			b.append(String.format("  %-34s %5d sales, typical %8s, plain copy %8s  kinds %s%n      single upgrades %s%n      no price tag %s%n", e.getKey(), i.n(),
					Coins.format(i.price()), Coins.format(i.base()), new TreeMap<>(i.classes()), new TreeMap<>(i.features()), new TreeMap<>(i.flat())));
		});
		return b.toString();
	}
}
