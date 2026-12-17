package com.sbflipper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Auction house sales history: how many of an item sold, how its price moved over the last day,
 * week and month, and what copies with the same upgrades sold for.
 *
 * Hypixel's own API only shows the last minute of sales, so the history comes from Coflnet's free API
 * (https://sky.coflnet.com/data). Their terms ask for about one request a second, so lookups are
 * queued, newest first, sent one at a time, and each answer is remembered for half an hour.
 */
public final class SalesHistory {
	/**
	 * @param found       false if Coflnet has no history for this item
	 * @param soldMonth   auctions sold in the last 30 days
	 * @param dayChange   how the average sale price moved from a day ago to now (0.05 = up 5%), NaN if unknown
	 * @param weekChange  the same from a week ago to now
	 * @param monthChange the same from a month ago to now
	 */
	public record Stats(boolean found, long soldMonth, double dayChange, double weekChange, double monthChange) {
		public static final Stats MISSING = new Stats(false, 0, Double.NaN, Double.NaN, Double.NaN);
	}

	/** One point of a price history: the average sale price and number of sales in an hour or a day. */
	record Point(long time, double avg, long volume) {}

	/**
	 * @param points    the history, oldest first (empty if the lookup failed)
	 * @param found     the item exists and the filters were accepted
	 * @param badFilter Coflnet did not know one of the filters for this item
	 */
	private record Entry(List<Point> points, boolean found, boolean badFilter, long fetched, long expires) {}

	private static final String API = "https://sky.coflnet.com/api/item/price/";
	private static final long OK_TTL = 30 * 60_000L;
	private static final long MISSING_TTL = 12 * 60 * 60_000L;
	private static final long ERROR_TTL = 5 * 60_000L;
	/** A sold count this old is still good enough for the "sells well" filter. */
	private static final long COUNT_TTL = 6 * 60 * 60_000L;
	/** On average one request every 1.2 seconds, but a short burst of a few is allowed. */
	private static final long REFILL_MS = 1200;
	private static final int BURST = 4;
	private static final int MAX_QUEUE = 12;
	private static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
	private static final Set<String> WITHER_BLADES = Set.of("HYPERION", "ASTRAEA", "SCYLLA", "VALKYRIE", "NECRON_BLADE");
	private static final Set<String> BLADE_SCROLLS = Set.of("IMPLOSION_SCROLL", "SHADOW_WARP_SCROLL", "WITHER_SHIELD_SCROLL");

	private final Http http = new Http();
	private final Map<String, Entry> cache = new ConcurrentHashMap<>();
	private final Map<String, List<CompletableFuture<Entry>>> waiters = new ConcurrentHashMap<>();
	private final LinkedBlockingDeque<String> queue = new LinkedBlockingDeque<>();
	private final AtomicInteger version = new AtomicInteger();
	private Thread worker;
	private double tokens = BURST;
	private long tokensAt = System.currentTimeMillis();

	/** Changes whenever a new answer arrives, so callers know to redraw. */
	public int version() {
		return version.get();
	}

	/**
	 * Sold count and price changes for an item, or null while it is still being looked up
	 * (the lookup starts in the background).
	 *
	 * @param priceKey our price key, e.g. HYPERION or PET_TIGER_LEGENDARY
	 */
	public Stats get(String priceKey) {
		Entry month = fetch(url(priceKey, "month", ""), true);
		if (month == null) return null;
		if (!month.found()) return Stats.MISSING;
		Entry week = fetch(url(priceKey, "week", ""), true);
		return compute(month.points(), week == null ? List.of() : week.points(), System.currentTimeMillis());
	}

	/**
	 * What copies like this one (same recombobulator, stars, scrolls, ultimate enchantment, pet level range)
	 * sold for over the last week and month. Null while loading or if there is nothing to go by.
	 */
	public PriceBook.Sold sold(ItemInfo info) {
		return sold(info, true);
	}

	/** Like {@link #sold} but only answers from memory and never starts a lookup. */
	public PriceBook.Sold peekSold(ItemInfo info) {
		return sold(info, false);
	}

	private PriceBook.Sold sold(ItemInfo info, boolean request) {
		if (info.count() > 1) return null;
		String url = soldUrl(info, true);
		Entry e = fetch(url, request);
		if (e != null && e.badFilter()) {
			// This item has no such enchantment filter: ask again with only the general ones.
			String simple = soldUrl(info, false);
			e = simple.equals(url) ? null : fetch(simple, request);
		}
		if (e == null || !e.found()) return null;
		return computeSold(e.points(), System.currentTimeMillis());
	}

	/**
	 * How many sold in the last 30 days, for the live flipper's "sells well" filter. Answers at once
	 * when known, otherwise jumps the queue. A failed lookup answers -1.
	 */
	public CompletableFuture<Long> soldMonthAsync(String priceKey) {
		String url = url(priceKey, "month", "");
		Entry e = cache.get(url);
		long now = System.currentTimeMillis();
		if (e != null && (now < e.expires() || (e.found() && now - e.fetched() < COUNT_TTL))) {
			return CompletableFuture.completedFuture(count(e, now));
		}
		CompletableFuture<Entry> waiter = new CompletableFuture<>();
		waiters.computeIfAbsent(url, k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(waiter);
		enqueue(url);
		return waiter.thenApply(entry -> count(entry, System.currentTimeMillis()));
	}

	private static long count(Entry e, long now) {
		if (!e.found()) return e.points().isEmpty() && e.expires() - e.fetched() <= ERROR_TTL ? -1 : 0;
		return compute(e.points(), List.of(), now).soldMonth();
	}

	private Entry fetch(String url, boolean request) {
		Entry e = cache.get(url);
		if (e != null && System.currentTimeMillis() < e.expires()) return e;
		if (request) enqueue(url);
		return e; // show the old numbers while refreshing
	}

	private synchronized void enqueue(String url) {
		queue.remove(url);
		queue.offerFirst(url); // what you are looking at right now goes first
		while (queue.size() > MAX_QUEUE) queue.pollLast();
		if (worker == null || !worker.isAlive()) {
			worker = new Thread(this::work, "sbflipper-history");
			worker.setDaemon(true);
			worker.start();
		}
	}

	private void work() {
		try {
			while (true) {
				String url = queue.poll(30, TimeUnit.SECONDS);
				if (url == null) return; // idle: let the thread end, a new one starts on demand
				waitForToken();
				long now = System.currentTimeMillis();
				Entry entry;
				try {
					Http.Response r = http.get(url, null);
					now = System.currentTimeMillis();
					if (r.status() == 200) {
						entry = new Entry(parse(r.body()), true, false, now, now + OK_TTL);
					} else if (r.status() == 429) {
						tokens = -25; // asked to slow down: about half a minute of silence
						entry = new Entry(List.of(), false, false, now, now + 60_000);
					} else if (r.status() == 400 || r.status() == 404) {
						boolean badFilter = r.body() != null && r.body().contains("unknown_filter");
						entry = new Entry(List.of(), false, badFilter, now, now + MISSING_TTL);
					} else {
						entry = new Entry(List.of(), false, false, now, now + ERROR_TTL);
					}
				} catch (Exception e) {
					entry = new Entry(List.of(), false, false, now, now + ERROR_TTL);
				}
				Entry old = cache.get(url);
				// Keep good old numbers if the refresh failed.
				if (entry.found() || old == null || !old.found()) cache.put(url, entry);
				else cache.put(url, new Entry(old.points(), true, false, old.fetched(), entry.expires()));
				version.incrementAndGet();
				List<CompletableFuture<Entry>> waiting = waiters.remove(url);
				if (waiting != null) for (CompletableFuture<Entry> w : waiting) w.complete(cache.get(url));
			}
		} catch (InterruptedException ignored) {
		}
	}

	private void waitForToken() throws InterruptedException {
		while (true) {
			long now = System.currentTimeMillis();
			tokens = Math.min(BURST, tokens + (now - tokensAt) / (double) REFILL_MS);
			tokensAt = now;
			if (tokens >= 1) {
				tokens -= 1;
				return;
			}
			Thread.sleep((long) Math.max(50, (1 - tokens) * REFILL_MS));
		}
	}

	/** Coflnet names pets PET_TYPE and takes the rarity as a filter. */
	static String url(String priceKey, String span, String extraQuery) {
		String tag = priceKey;
		String query = "";
		if (priceKey.startsWith("PET_") && !priceKey.startsWith("PET_SKIN_") && !priceKey.startsWith("PET_ITEM_")) {
			int cut = priceKey.lastIndexOf('_');
			String tier = priceKey.substring(cut + 1);
			if (List.of(ItemKeys.PET_TIERS).contains(tier)) {
				tag = priceKey.substring(0, cut);
				query = "Rarity=" + tier;
			}
		}
		if (!extraQuery.isEmpty()) query = query.isEmpty() ? extraQuery : query + "&" + extraQuery;
		return API + enc(tag) + "/history/" + span + (query.isEmpty() ? "" : "?" + query);
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/**
	 * The month history of copies like this one. The filters used are the ones that move the price most
	 * and that Coflnet knows for every item: recombobulated or not, the star count, wither blade scrolls,
	 * the ultimate enchantment, and for pets a level range around this pet's level.
	 */
	static String soldUrl(ItemInfo info, boolean withEnchant) {
		String key = info.key();
		if (info.isPet()) {
			int lvl = info.petLevel();
			String range;
			if (lvl == 100 || lvl >= 200) range = String.valueOf(Math.min(lvl, 200));
			else range = Math.max(1, lvl - 10) + "-" + Math.min(lvl < 100 ? 99 : 199, lvl + 10);
			return url(key, "month", "PetLevel=" + range);
		}
		if (key.startsWith("ENCHANTMENT_") || key.contains("_RUNE_") || key.startsWith("PET_")) return url(key, "month", "");
		StringBuilder q = new StringBuilder();
		q.append("Recombobulated=").append(info.recomb());
		q.append("&Stars=").append(Math.max(0, Math.min(10, info.stars())));
		TreeSet<String> scrolls = new TreeSet<>();
		String ultimate = null;
		for (ItemInfo.Part part : info.parts()) {
			if (BLADE_SCROLLS.contains(part.priceId())) scrolls.add(part.priceId());
			if (part.priceId().startsWith("ENCHANTMENT_ULTIMATE_")) ultimate = part.priceId();
		}
		if (!scrolls.isEmpty()) q.append("&AbilityScroll=").append(enc(String.join(" ", scrolls)));
		else if (WITHER_BLADES.contains(key)) q.append("&AbilityScroll=None");
		if (withEnchant && ultimate != null) {
			int cut = ultimate.lastIndexOf('_');
			String name = ultimate.substring("ENCHANTMENT_".length(), cut).toLowerCase(Locale.ROOT);
			q.append('&').append(enc(name)).append('=').append(enc(ultimate.substring(cut + 1)));
		}
		return url(key, "month", q.toString());
	}

	/** Reads Coflnet's history points (min, max, avg, volume, time). */
	static List<Point> parse(String json) {
		JsonElement root = JsonParser.parseString(json);
		List<Point> out = new ArrayList<>();
		if (!root.isJsonArray()) return out;
		JsonArray arr = root.getAsJsonArray();
		for (JsonElement el : arr) {
			JsonObject d = el.getAsJsonObject();
			long time = LocalDateTime.parse(d.get("time").getAsString().replace("Z", "")).toInstant(ZoneOffset.UTC).toEpochMilli();
			out.add(new Point(time, d.get("avg").getAsDouble(), d.get("volume").getAsLong()));
		}
		out.sort((a, b) -> Long.compare(a.time(), b.time()));
		return out;
	}

	/**
	 * @param month daily points for the last month
	 * @param week  hourly points for the last week (may be empty: then only the daily points are used)
	 */
	static Stats compute(List<Point> month, List<Point> week, long now) {
		if (month.isEmpty() && week.isEmpty()) return Stats.MISSING;
		long sold = 0;
		for (Point p : month) if (p.time() >= now - 31 * DAY) sold += p.volume();

		// "Now" is the average of the last 24 hours of sales; quiet items fall back to the last few days.
		double current = average(week, now - DAY, now);
		if (Double.isNaN(current)) current = average(month, now - 3 * DAY, now);
		double dayAgo = average(week, now - 2 * DAY, now - DAY);
		double weekAgo = average(week, now - 8 * DAY, now - 6 * DAY);
		if (Double.isNaN(weekAgo)) weekAgo = average(month, now - 9 * DAY, now - 7 * DAY);
		double monthAgo = average(month, now - 32 * DAY, now - 28 * DAY);
		return new Stats(true, sold, change(dayAgo, current), change(weekAgo, current), change(monthAgo, current));
	}

	static PriceBook.Sold computeSold(List<Point> month, long now) {
		long weekCount = 0, monthCount = 0;
		for (Point p : month) {
			if (p.avg() <= 0 || p.time() < now - 31 * DAY) continue;
			monthCount += p.volume();
			if (p.time() >= now - 8 * DAY) weekCount += p.volume();
		}
		return new PriceBook.Sold(average(month, now - 8 * DAY, now + DAY), average(month, now - 31 * DAY, now + DAY),
				(int) Math.min(Integer.MAX_VALUE, weekCount), (int) Math.min(Integer.MAX_VALUE, monthCount));
	}

	/** Average sale price over points whose time is after {@code from} and up to {@code to}, weighted by sales. */
	private static double average(List<Point> points, long from, long to) {
		double sum = 0;
		long n = 0;
		for (Point p : points) {
			if (p.time() <= from || p.time() > to || p.volume() <= 0 || p.avg() <= 0) continue;
			sum += p.avg() * p.volume();
			n += p.volume();
		}
		return n == 0 ? Double.NaN : sum / n;
	}

	private static double change(double then, double now) {
		return Double.isNaN(then) || Double.isNaN(now) || then <= 0 ? Double.NaN : (now - then) / then;
	}
}
