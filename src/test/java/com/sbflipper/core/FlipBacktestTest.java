package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Replays the live flipper on a week of real sold auctions. Point SBFLIP_FLIPTEST at a folder of saved
 * Coflnet "sold" pages (TAG_page.json) and SBFLIP_CACHE at the item data cache.
 *
 * <p>Every Buy It Now sale is treated as a new listing at the moment it was put up. The flipper then knows
 * only the sales that ended before that moment, and as "listed right now" the other BIN auctions that
 * were up at that moment (those that later sold). What really happened next is the test:
 * <ul>
 *   <li><b>Resold</b>: the very same item (same item uid) sold again within 7 days. Its second price is
 *       what a flipper really got for it.</li>
 *   <li><b>Later price</b>: what copies like it sold for in the 3 days after, for every candidate.</li>
 * </ul>
 * Writes one row per candidate to SBFLIP_FLIPTEST/rows.tsv and prints how the alerts would have done.
 */
class FlipBacktestTest {
	private static final long DAY = 24L * 3600 * 1000;

	record Sold(PriceBook.Sale sale, String uuid, String uid, long start, long end, boolean bin, String name, String tier) {
		double price() {
			return sale.price() * sale.info().count();
		}
	}

	@Test
	void flipsAgainstWhatHappenedNext() throws Exception {
		String dir = System.getenv("SBFLIP_FLIPTEST");
		assumeTrue(dir != null, "set SBFLIP_FLIPTEST to run");
		MarketService m = new MarketService(Path.of(System.getenv("SBFLIP_CACHE")), new Settings(), f -> {});
		PriceBook live = m.fresh().join();

		Map<String, List<Sold>> byKey = new TreeMap<>();
		try (var files = Files.list(Path.of(dir))) {
			for (Path f : files.sorted().toList()) {
				if (!f.toString().endsWith("_page.json")) continue;
				JsonElement root = JsonParser.parseString(Files.readString(f));
				if (!root.isJsonArray()) continue;
				for (JsonElement el : root.getAsJsonArray()) {
					Sold s = read(el);
					if (s != null) byKey.computeIfAbsent(s.sale().info().key(), k -> new ArrayList<>()).add(s);
				}
			}
		}

		FlipFinder.Filters loose = new FlipFinder.Filters(-Double.MAX_VALUE, Double.MAX_VALUE, 0, -10, 0);
		FlipFinder.Filters strict = new Settings().flipFilters();
		Path out = Path.of(dir, "rows.tsv");
		Tally before = new Tally("old rule"), after = new Tally("new rule");
		Tally beforeBlind = new Tally("old, no sales"), afterBlind = new Tally("new, no sales");
		try (BufferedWriter w = Files.newBufferedWriter(out)) {
			w.write("key\tprice\tvalue\tlbin\tlbin_listed\tlbin_match\tlbin_count\tsold\tsold_count\tsold_match\tsold_total\tcap\tcomparables"
					+ "\tper_month\tresale\tchecked\texp_profit\tdays\tresold\tlater\told_alert\tnew_alert\tlisted_s\tresale_listed_s\tvalue_nosales\tsold_low\tsold_high\tsold_per_day\tanchor\tanchor_nosales\n");
			for (Map.Entry<String, List<Sold>> e : byKey.entrySet()) {
				List<Sold> all = e.getValue();
				if (all.size() < 40) continue;
				all.sort(Comparator.comparingLong(Sold::end));
				long first = all.get(0).end(), last = all.get(all.size() - 1).end();
				Map<String, List<Sold>> byUid = new HashMap<>();
				for (Sold s : all) if (s.uid() != null) byUid.computeIfAbsent(s.uid(), k -> new ArrayList<>()).add(s);
				int n = 0;
				for (Sold c : all) {
					if (!c.bin() || c.start() < first + 2 * DAY || c.end() > last - 1 * DAY) continue;
					long t = c.start();
					List<PriceBook.Sale> history = new ArrayList<>();
					List<Auctions.Listing> listed = new ArrayList<>();
					List<PriceBook.Sale> later = new ArrayList<>();
					for (Sold s : all) {
						if (s.end() < t) history.add(s.sale());
						else if (s.bin() && s.start() < t && s != c) listed.add(listing(s));
						if (s != c && s.end() > c.end() && s.end() <= c.end() + 3 * DAY) later.add(s.sale());
					}
					if (history.size() < 10) continue;
					PriceBook book = new PriceBook(live.bazaar(), new Auctions(listed), live.data(), live.weights());
					Auctions.Listing cand = listing(c);
					FlipFinder.Flip f = FlipFinder.candidate(cand, book, loose, history, t);
					if (f == null) continue;
					// Only rows the flipper might care about: priced below its value, or really resold.
					Sold resold = null;
					for (Sold s : byUid.getOrDefault(c.uid(), List.of())) {
						if (s.start() >= c.end() - 60_000 && s.end() <= c.end() + 7 * DAY && s != c) {
							resold = s;
							break;
						}
					}
					if (f.value() < c.price() * 1.02 && resold == null) continue;
					PriceBook future = new PriceBook(live.bazaar(), Auctions.EMPTY, live.data());
					PriceBook.Valuation fv = later.size() >= 3 ? future.value(c.sale().info(), c.uuid(), later, Double.NaN, c.end() + 3 * DAY) : null;
					double laterValue = fv == null || fv.estimate() == null ? Double.NaN : fv.estimate().sold();
					PriceBook.Estimate est = f.valuation().estimate();
					// What the live flipper knows when the sales lookup is too slow: listings only.
					PriceBook.Valuation ns = new PriceBook(live.bazaar(), new Auctions(listed), live.data(), live.weights()).value(c.sale().info(), c.uuid(), null, Double.NaN, t);
					double noSales = ns == null || !ns.source().equals("AH") ? Double.NaN : ns.total();
					boolean oldAlert = oldRule(f, strict);
					boolean newAlert = FlipFinder.evaluateWith(cand, book, strict, history, t) != null;
					double resale = resold == null ? Double.NaN : resold.price();
					before.add(oldAlert, c.price(), resale, laterValue);
					after.add(newAlert, c.price(), resale, laterValue);
					// When the sales lookup is too slow the live flipper judges on listings alone.
					FlipFinder.Flip blind = FlipFinder.candidate(cand, book, strict, null, t);
					beforeBlind.add(blind != null && oldRule(blind, strict), c.price(), resale, laterValue);
					afterBlind.add(FlipFinder.evaluateWith(cand, book, strict, null, t) != null, c.price(), resale, laterValue);
					w.write(String.join("\t", e.getKey(), num(c.price()), num(f.value()), num(est.lbin()), num(est.lbinListed()), num(est.lbinMatch()),
							String.valueOf(est.lbinCount()), num(est.sold()), String.valueOf(est.soldCount()), num(est.soldMatch()), String.valueOf(est.soldTotal()),
							num(est.cap()), String.valueOf(f.valuation().comparables()), num(SalesHistory.soldPerMonth(history, t)),
							num(f.resale()), f.checked() ? "1" : "0", num(f.profit()), "", num(resale), num(laterValue),
							oldAlert ? "1" : "0", newAlert ? "1" : "0", String.valueOf((c.end() - c.start()) / 1000),
							resold == null ? "" : String.valueOf((resold.end() - resold.start()) / 1000), num(noSales), num(est.soldLow()), num(est.soldHigh()), num(est.soldPerDay()), num(est.anchor()),
							num(ns == null || ns.estimate() == null ? Double.NaN : ns.estimate().anchor())) + "\n");
					n++;
				}
				System.out.printf("FLIPTEST %-32s sales %4d candidates %4d%n", e.getKey(), all.size(), n);
			}
		}
		System.out.println(before);
		System.out.println(after);
		System.out.println(beforeBlind);
		System.out.println(afterBlind);
	}

	/** The rule before the realistic resale price: full value after fees minus price, enough listings. */
	private static boolean oldRule(FlipFinder.Flip f, FlipFinder.Filters s) {
		if (f.valuation().comparables() < s.minListings()) return false;
		double profit = Fees.netFromBin(f.value()) - f.listing().price();
		return profit >= s.minProfit() && profit / f.listing().price() >= s.minMargin() && f.value() >= s.minValue();
	}

	/** How a set of alerts turned out. */
	static final class Tally {
		final String name;
		int alerts, resold, resoldWin, later, laterWin;
		double resoldProfit, laterProfit;

		Tally(String name) {
			this.name = name;
		}

		void add(boolean alert, double price, double resale, double laterValue) {
			if (!alert) return;
			alerts++;
			if (!Double.isNaN(resale)) {
				resold++;
				double p = Fees.netFromBin(resale) - price;
				resoldProfit += p;
				if (p > 0) resoldWin++;
			}
			if (!Double.isNaN(laterValue)) {
				later++;
				double p = Fees.netFromBin(laterValue) - price;
				laterProfit += p;
				if (p > 0) laterWin++;
			}
		}

		@Override
		public String toString() {
			return String.format("FLIPTEST %-14s alerts %5d | resold %4d, profitable %5.1f%%, avg %8s | later price known %4d, profitable %5.1f%%, avg %8s",
					name, alerts, resold, resold == 0 ? 0 : 100.0 * resoldWin / resold, Coins.format(resold == 0 ? 0 : resoldProfit / resold),
					later, later == 0 ? 0 : 100.0 * laterWin / later, Coins.format(later == 0 ? 0 : laterProfit / later));
		}
	}

	private static Auctions.Listing listing(Sold s) {
		return new Auctions.Listing(s.uuid(), s.name(), s.tier(), s.sale().info(), s.price(), s.sale().price(), s.start());
	}

	private static Sold read(JsonElement el) {
		try {
			JsonObject a = el.getAsJsonObject();
			Map<String, List<PriceBook.Sale>> one = SalesHistory.parseSales("[" + a + "]");
			if (one.isEmpty()) return null;
			PriceBook.Sale sale = one.values().iterator().next().get(0);
			JsonObject flat = a.has("flattenedNbt") && a.get("flattenedNbt").isJsonObject() ? a.getAsJsonObject("flattenedNbt") : new JsonObject();
			String uid = flat.has("uid") ? flat.get("uid").getAsString() : null;
			boolean bin = a.has("bin") && a.get("bin").getAsBoolean();
			String name = a.has("itemName") && !a.get("itemName").isJsonNull() ? a.get("itemName").getAsString() : "";
			String tier = a.has("tier") && !a.get("tier").isJsonNull() ? a.get("tier").getAsString() : "";
			return new Sold(sale, a.get("uuid").getAsString(), uid, time(a, "start"), sale.end(), bin, name, tier);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static long time(JsonObject a, String field) {
		return LocalDateTime.parse(a.get(field).getAsString().replace("Z", "")).toInstant(ZoneOffset.UTC).toEpochMilli();
	}

	private static String num(double d) {
		return Double.isNaN(d) ? "" : String.valueOf(Math.round(d * 1000) / 1000.0);
	}
}
