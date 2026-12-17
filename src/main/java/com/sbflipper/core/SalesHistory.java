package com.sbflipper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Auction house sales history for one item: how many sold in the last month and how jumpy the price is.
 *
 * Hypixel's own API only shows the last minute of sales, so the daily history comes from
 * Coflnet's free API (https://sky.coflnet.com/data). Their terms ask for about one request a second,
 * so lookups are queued, newest first, and each answer is remembered for half an hour.
 */
public final class SalesHistory {
	/**
	 * @param found      false if Coflnet has no history for this item
	 * @param soldMonth  auctions sold in the last 30 days
	 * @param weekScore  volatility over the last 7 days, 1 (calm) to 10 (wild), or 0 if too few sales
	 * @param monthScore the same over the last 30 days
	 */
	public record Stats(boolean found, long soldMonth, int weekScore, int monthScore) {
		/** The price moved much more this week than it usually does: a possible manipulation. */
		public boolean recentSpike() {
			return weekScore > 0 && monthScore > 0 && weekScore - monthScore >= 2;
		}
	}

	private record Entry(Stats stats, long expires) {}

	private static final String API = "https://sky.coflnet.com/api/item/price/";
	private static final long OK_TTL = 30 * 60_000L;
	private static final long MISSING_TTL = 12 * 60 * 60_000L;
	private static final long ERROR_TTL = 5 * 60_000L;
	private static final long GAP_MS = 1100;
	private static final int MAX_QUEUE = 6;

	private final Http http = new Http();
	private final Map<String, Entry> cache = new ConcurrentHashMap<>();
	private final LinkedBlockingDeque<String> queue = new LinkedBlockingDeque<>();
	private final AtomicInteger version = new AtomicInteger();
	private Thread worker;

	/** Changes whenever a new answer arrives, so callers know to redraw. */
	public int version() {
		return version.get();
	}

	/**
	 * Returns what is known about an item, or null while it is still being looked up
	 * (the lookup starts in the background).
	 *
	 * @param priceKey our price key, e.g. HYPERION or PET_TIGER_LEGENDARY
	 */
	public Stats get(String priceKey) {
		Entry e = cache.get(priceKey);
		if (e != null && System.currentTimeMillis() < e.expires()) return e.stats();
		enqueue(priceKey);
		return e != null ? e.stats() : null; // show the old numbers while refreshing
	}

	private synchronized void enqueue(String key) {
		if (queue.contains(key)) return;
		queue.offerFirst(key); // the item you are looking at right now goes first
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
				String key = queue.poll(30, TimeUnit.SECONDS);
				if (key == null) return; // idle: let the thread end, a new one starts on demand
				long pause = GAP_MS;
				try {
					Http.Response r = http.get(url(key), null);
					if (r.status() == 200) {
						cache.put(key, new Entry(compute(r.body(), LocalDate.now(ZoneOffset.UTC)), System.currentTimeMillis() + OK_TTL));
					} else if (r.status() == 429) {
						pause = 30_000; // asked to slow down
						cache.putIfAbsent(key, new Entry(new Stats(false, 0, 0, 0), System.currentTimeMillis() + 60_000));
					} else if (r.status() == 400 || r.status() == 404) {
						cache.put(key, new Entry(new Stats(false, 0, 0, 0), System.currentTimeMillis() + MISSING_TTL));
					} else {
						cache.put(key, new Entry(new Stats(false, 0, 0, 0), System.currentTimeMillis() + ERROR_TTL));
					}
				} catch (Exception e) {
					cache.put(key, new Entry(new Stats(false, 0, 0, 0), System.currentTimeMillis() + ERROR_TTL));
				}
				version.incrementAndGet();
				Thread.sleep(pause);
			}
		} catch (InterruptedException ignored) {
		}
	}

	/** Coflnet names pets PET_TYPE and takes the rarity as a filter. */
	static String url(String priceKey) {
		String tag = priceKey;
		String query = "";
		if (priceKey.startsWith("PET_") && !priceKey.startsWith("PET_SKIN_") && !priceKey.startsWith("PET_ITEM_")) {
			int cut = priceKey.lastIndexOf('_');
			String tier = priceKey.substring(cut + 1);
			if (List.of(ItemKeys.PET_TIERS).contains(tier)) {
				tag = priceKey.substring(0, cut);
				query = "?Rarity=" + tier;
			}
		}
		return API + URLEncoder.encode(tag, StandardCharsets.UTF_8) + "/history/month" + query;
	}

	/** Turns Coflnet's daily history (min, max, avg, volume, time) into our numbers. */
	static Stats compute(String json, LocalDate today) {
		JsonElement root = JsonParser.parseString(json);
		if (!root.isJsonArray()) return new Stats(false, 0, 0, 0);
		JsonArray days = root.getAsJsonArray();
		long sold = 0;
		List<Double> month = new ArrayList<>();
		List<Double> week = new ArrayList<>();
		for (JsonElement el : days) {
			JsonObject d = el.getAsJsonObject();
			long volume = d.get("volume").getAsLong();
			double avg = d.get("avg").getAsDouble();
			LocalDate day = LocalDateTime.parse(d.get("time").getAsString().replace("Z", "")).toLocalDate();
			if (day.isBefore(today.minusDays(31))) continue;
			sold += volume;
			// Today is still filling up, so its average is too jumpy to judge by.
			if (volume <= 0 || avg <= 0 || !day.isBefore(today)) continue;
			month.add(avg);
			if (!day.isBefore(today.minusDays(7))) week.add(avg);
		}
		return new Stats(!days.isEmpty(), sold, score(volatility(week)), score(volatility(month)));
	}

	/**
	 * Our volatility measure: the standard deviation of the day-to-day change in the average sale price,
	 * taken as log returns (so +50% and -33% count the same). 0.05 means the price typically moves about 5% a day.
	 * NaN if there are fewer than three days with sales.
	 */
	static double volatility(List<Double> prices) {
		if (prices.size() < 3) return Double.NaN;
		double[] returns = new double[prices.size() - 1];
		double mean = 0;
		for (int i = 1; i < prices.size(); i++) {
			returns[i - 1] = Math.log(prices.get(i) / prices.get(i - 1));
			mean += returns[i - 1];
		}
		mean /= returns.length;
		double var = 0;
		for (double r : returns) var += (r - mean) * (r - mean);
		return Math.sqrt(var / returns.length);
	}

	/** Upper bound of each score from 1 to 9; anything above the last is a 10. */
	private static final double[] STEPS = {0.03, 0.06, 0.10, 0.15, 0.22, 0.30, 0.45, 0.65, 1.00};

	/** Maps volatility to 1 (calm) .. 10 (wild). 0 means "not enough sales to tell". */
	static int score(double volatility) {
		if (Double.isNaN(volatility)) return 0;
		for (int i = 0; i < STEPS.length; i++) if (volatility <= STEPS[i]) return i + 1;
		return 10;
	}
}
