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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Auction house sales history: how many of an item sold, how its price moved over the last day,
 * week and month, and the recent sales themselves (each with its upgrades), so an item can be priced
 * from what copies like it really sold for.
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
	 * @param points the price history, oldest first (empty if the lookup failed or this is a sales lookup)
	 * @param sales  for a sales lookup: the item's recent sales, grouped by price key (pets: one per rarity)
	 * @param found  the item exists
	 */
	private record Entry(List<Point> points, Map<String, List<PriceBook.Sale>> sales, boolean found, long fetched, long expires) {}

	private static final String API = "https://sky.coflnet.com/api/item/price/";
	private static final String SOLD_API = "https://sky.coflnet.com/api/auctions/tag/";
	/** How many of an item's most recent sales are read (about 150 KB for a busy item). */
	private static final int SALES_PER_ITEM = 400;
	private static final long OK_TTL = 30 * 60_000L;
	private static final long MISSING_TTL = 12 * 60 * 60_000L;
	private static final long ERROR_TTL = 5 * 60_000L;
	/** On average one request every 1.2 seconds, but a short burst of a few is allowed. */
	private static final long REFILL_MS = 1200;
	private static final int BURST = 5;
	private static final int MAX_QUEUE = 12;
	private static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
	private static final Set<String> GEM_QUALITIES = Set.of("ROUGH", "FLAWED", "FINE", "FLAWLESS", "PERFECT");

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
	 * The item's recent sales (up to the last 400, each with its upgrades), or null while they are still
	 * being looked up (the lookup starts in the background) or if there are none on record.
	 */
	public List<PriceBook.Sale> sales(ItemInfo info) {
		return salesOf(fetch(salesUrl(info.key()), true), info.key());
	}

	/** Like {@link #sales} but only answers from memory and never starts a lookup. */
	public List<PriceBook.Sale> peekSales(ItemInfo info) {
		return salesOf(fetch(salesUrl(info.key()), false), info.key());
	}

	/** True once the sales lookup for this item has an answer (even "none on record"). */
	public boolean salesKnown(ItemInfo info) {
		return cache.get(salesUrl(info.key())) != null;
	}

	/**
	 * For the live flipper: the item's recent sales, answered at once when in memory, otherwise the
	 * lookup jumps the queue. Answers null if the lookup failed or the item is unknown.
	 */
	public CompletableFuture<List<PriceBook.Sale>> salesAsync(ItemInfo info) {
		String url = salesUrl(info.key());
		Entry e = cache.get(url);
		if (e != null && System.currentTimeMillis() < e.expires()) {
			return CompletableFuture.completedFuture(salesOf(e, info.key()));
		}
		CompletableFuture<Entry> waiter = new CompletableFuture<>();
		waiters.computeIfAbsent(url, k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(waiter);
		enqueue(url);
		return waiter.thenApply(entry -> salesOf(entry, info.key()));
	}

	private static List<PriceBook.Sale> salesOf(Entry e, String priceKey) {
		if (e == null || !e.found()) return null;
		return e.sales().getOrDefault(priceKey, List.of());
	}

	/**
	 * Roughly how many sold in the last 30 days, judged from the recent sales list. A busy item's list
	 * holds only its newest sales, so its count is scaled up from the days the list covers.
	 */
	public static long soldPerMonth(List<PriceBook.Sale> sales, long now) {
		long month = 30L * DAY, oldest = now, n = 0;
		for (PriceBook.Sale s : sales) {
			if (s.end() < now - month) continue;
			n++;
			oldest = Math.min(oldest, s.end());
		}
		if (sales.size() < SALES_PER_ITEM - 20 || n == 0) return n; // the list holds everything on record
		long span = Math.max(HOUR, now - oldest);
		return Math.max(n, Math.round(n * (double) month / span));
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
						boolean sales = url.startsWith(SOLD_API);
						entry = new Entry(sales ? List.of() : parse(r.body()), sales ? parseSales(r.body()) : Map.of(), true, now, now + OK_TTL);
					} else if (r.status() == 429) {
						tokens = -25; // asked to slow down: about half a minute of silence
						entry = new Entry(List.of(), Map.of(), false, now, now + 60_000);
					} else if (r.status() == 400 || r.status() == 404) {
						entry = new Entry(List.of(), Map.of(), false, now, now + MISSING_TTL);
					} else {
						entry = new Entry(List.of(), Map.of(), false, now, now + ERROR_TTL);
					}
				} catch (Exception e) {
					entry = new Entry(List.of(), Map.of(), false, now, now + ERROR_TTL);
				}
				Entry old = cache.get(url);
				// Keep good old numbers if the refresh failed.
				if (entry.found() || old == null || !old.found()) cache.put(url, entry);
				else cache.put(url, new Entry(old.points(), old.sales(), true, old.fetched(), entry.expires()));
				if (cache.size() > 600) trim();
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

	/** Memory is not endless: when a lot of items have been looked up, forget the stale ones. */
	private void trim() {
		long now = System.currentTimeMillis();
		cache.entrySet().removeIf(e -> now >= e.getValue().expires());
	}

	/** Coflnet names pets PET_TYPE and takes the rarity as a filter. */
	static String url(String priceKey, String span, String extraQuery) {
		String tag = tag(priceKey);
		String query = tag.equals(priceKey) ? "" : "Rarity=" + priceKey.substring(tag.length() + 1);
		if (!extraQuery.isEmpty()) query = query.isEmpty() ? extraQuery : query + "&" + extraQuery;
		return API + enc(tag) + "/history/" + span + (query.isEmpty() ? "" : "?" + query);
	}

	/** The recent sales of an item. For pets one lookup covers every rarity of that pet. */
	static String salesUrl(String priceKey) {
		return SOLD_API + enc(tag(priceKey)) + "/sold?page=0&pageSize=" + SALES_PER_ITEM;
	}

	/** Our price key without the pet rarity: PET_TIGER_LEGENDARY -> PET_TIGER. */
	public static String tag(String priceKey) {
		if (priceKey.startsWith("PET_") && !priceKey.startsWith("PET_SKIN_") && !priceKey.startsWith("PET_ITEM_")) {
			int cut = priceKey.lastIndexOf('_');
			if (List.of(ItemKeys.PET_TIERS).contains(priceKey.substring(cut + 1))) return priceKey.substring(0, cut);
		}
		return priceKey;
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/**
	 * Reads Coflnet's list of sold auctions. Each one is turned back into the same item description the
	 * rest of the mod uses, so a sold copy can be compared with yours upgrade by upgrade.
	 */
	public static Map<String, List<PriceBook.Sale>> parseSales(String json) {
		JsonElement root = JsonParser.parseString(json);
		Map<String, List<PriceBook.Sale>> out = new java.util.HashMap<>();
		if (!root.isJsonArray()) return out;
		for (JsonElement el : root.getAsJsonArray()) {
			try {
				JsonObject a = el.getAsJsonObject();
				double price = a.get("highestBidAmount").getAsDouble();
				if (price <= 0) continue;
				String name = a.has("itemName") && !a.get("itemName").isJsonNull() ? a.get("itemName").getAsString() : "";
				int count = a.has("count") ? Math.max(1, a.get("count").getAsInt()) : 1;
				ItemInfo info = ItemInfo.parse(extraOf(a, name), count, name);
				if (info == null) continue;
				long end = LocalDateTime.parse(a.get("end").getAsString().replace("Z", "")).toInstant(ZoneOffset.UTC).toEpochMilli();
				String id = a.has("uuid") && !a.get("uuid").isJsonNull() ? a.get("uuid").getAsString() : String.valueOf(a.get("id"));
				out.computeIfAbsent(info.key(), k -> new ArrayList<>()).add(new PriceBook.Sale(id, info, price / count, end));
			} catch (RuntimeException ignored) {
				// one unreadable sale doesn't spoil the rest
			}
		}
		out.replaceAll((k, v) -> List.copyOf(v));
		return out;
	}

	/** Rebuilds an item's SkyBlock data from Coflnet's flattened form. */
	private static Map<String, Object> extraOf(JsonObject auction, String name) {
		Map<String, Object> extra = new java.util.HashMap<>();
		String tag = auction.get("tag").getAsString();
		Map<String, Object> gems = new java.util.HashMap<>();
		Map<String, Object> runes = new java.util.HashMap<>();
		JsonObject flat = auction.has("flattenedNbt") && auction.get("flattenedNbt").isJsonObject() ? auction.getAsJsonObject("flattenedNbt") : new JsonObject();
		for (Map.Entry<String, JsonElement> e : flat.entrySet()) {
			if (!e.getValue().isJsonPrimitive()) continue;
			String key = e.getKey(), value = e.getValue().getAsString();
			if (key.equals("hpc")) {
				extra.put("hot_potato_count", number(value));
			} else if (key.equals("ability_scroll")) {
				extra.put("ability_scroll", List.of(value.split(" ")));
			} else if (key.startsWith("RUNE_")) {
				runes.put(key.substring(5), number(value));
			} else if (key.endsWith("_gem") || GEM_QUALITIES.contains(value)) {
				gems.put(key, value);
			} else if (!key.contains(".")) {
				extra.put(key, number(value));
			}
		}
		if (!gems.isEmpty()) extra.put("gems", gems);
		if (!runes.isEmpty()) extra.put("runes", runes);
		if (auction.has("enchantments") && auction.get("enchantments").isJsonArray()) {
			Map<String, Object> enchants = new java.util.HashMap<>();
			for (JsonElement en : auction.getAsJsonArray("enchantments")) {
				JsonObject o = en.getAsJsonObject();
				enchants.put(o.get("type").getAsString(), o.get("level").getAsInt());
			}
			if (!enchants.isEmpty()) extra.put("enchantments", enchants);
		}
		if (tag.startsWith("PET_") && flat.has("type") && flat.has("tier")) {
			// Pets: the same petInfo text the game uses.
			JsonObject pet = new JsonObject();
			pet.addProperty("type", flat.get("type").getAsString());
			pet.addProperty("tier", flat.get("tier").getAsString());
			if (flat.has("heldItem")) pet.addProperty("heldItem", flat.get("heldItem").getAsString());
			if (flat.has("skin")) pet.addProperty("skin", flat.get("skin").getAsString());
			if (flat.has("candyUsed")) pet.addProperty("candyUsed", (int) Double.parseDouble(flat.get("candyUsed").getAsString()));
			extra.put("id", "PET");
			extra.put("petInfo", pet.toString());
		} else {
			extra.put("id", tag);
			// The reforge is only in the name: its first word ("Fabled Hyperion"). Words that aren't a
			// reforge are harmless, because only reforges with a stone are ever priced.
			for (String word : name.split(" ")) {
				String w = word.replaceAll("[^A-Za-z']", "");
				if (w.isEmpty()) continue;
				extra.put("modifier", w.toLowerCase(Locale.ROOT));
				break;
			}
		}
		return extra;
	}

	/** "5" -> 5, anything else stays text. */
	private static Object number(String value) {
		try {
			return (int) Math.min(Integer.MAX_VALUE, Long.parseLong(value));
		} catch (NumberFormatException e) {
			return value;
		}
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
