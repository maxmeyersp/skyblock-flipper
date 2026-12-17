package com.sbflipper.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Accuracy check on real sales. Point SBFLIP_BACKTEST at a folder of saved Coflnet "sold" pages
 * (TAG_page.json) and SBFLIP_CACHE at the item data cache. For each item the older three quarters of
 * its sales are what the mod knows; each of the newest quarter is then valued and compared with what
 * it really sold for.
 */
class BacktestTest {
	@Test
	void valuesAgainstLaterSales() throws Exception {
		String dir = System.getenv("SBFLIP_BACKTEST");
		assumeTrue(dir != null, "set SBFLIP_BACKTEST to run");
		MarketService m = new MarketService(Path.of(System.getenv("SBFLIP_CACHE")), new Settings(), f -> {});
		PriceBook live = m.fresh().join();
		Map<String, List<PriceBook.Sale>> all = new TreeMap<>();
		try (var files = Files.list(Path.of(dir))) {
			for (Path f : files.sorted().toList()) {
				if (!f.toString().endsWith(".json")) continue;
				SalesHistory.parseSales(Files.readString(f)).forEach((k, v) -> all.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
			}
		}
		List<Double> every = new ArrayList<>(), everySold = new ArrayList<>(), everyHard = new ArrayList<>();
		System.out.println("\nBACKTEST median / mean error of the value against the real sold price");
		for (Map.Entry<String, List<PriceBook.Sale>> e : all.entrySet()) {
			List<PriceBook.Sale> sales = new ArrayList<>(e.getValue());
			if (sales.size() < 60) continue;
			sales.sort(Comparator.comparingLong(PriceBook.Sale::end));
			int cut = sales.size() * 3 / 4;
			List<PriceBook.Sale> train = List.copyOf(sales.subList(0, cut));
			List<PriceBook.Sale> test = sales.subList(cut, sales.size());
			PriceBook book = Variant.book(live, e.getKey(), train);
			double[] prices = train.stream().mapToDouble(PriceBook.Sale::price).sorted().toArray();
			double median = prices[prices.length / 2];
			List<Double> errors = new ArrayList<>(), soldErrors = new ArrayList<>(), hard = new ArrayList<>();
			java.util.Set<String> known = new java.util.HashSet<>();
			for (PriceBook.Sale s : train) known.add(signature(s.info()));
			int step = Math.max(1, test.size() / 300);
			for (int i = 0; i < test.size(); i += step) {
				PriceBook.Sale s = test.get(i);
				if (s.price() < median * 0.1 || s.price() > median * 10) continue;
				PriceBook.Valuation v = book.value(s.info(), null, train, Double.NaN);
				if (v == null || !v.source().equals("AH")) continue;
				errors.add(Math.abs(v.total() - s.price()) / s.price());
				// The "similar sold" number alone: today's listings can't be blamed for last week's prices.
				double sold = v.estimate().sold() / s.info().count();
				soldErrors.add(Double.isNaN(sold) ? 1 : Math.abs(sold - s.price()) / s.price());
				// "New mix": no copy with exactly these upgrades sold before, so the weights have to bridge the gap.
				if (!known.contains(signature(s.info()))) hard.add(soldErrors.get(soldErrors.size() - 1));
				if (e.getKey().equals(System.getenv("SBFLIP_ROWS")) && i % (step * 8) == 0) {
					PriceBook.Estimate est = v.estimate();
					System.out.printf("BACKTEST   real %8s value %8s | bin %8s listed %8s (%.0f%%, %d) | sold %8s (%d, %.0f%%) | cap %8s | %s %s%n",
							Coins.format(s.price()), Coins.format(v.total()), Coins.format(est.lbin()), Coins.format(est.lbinListed()), est.lbinMatch() * 100,
							est.lbinCount(), Coins.format(est.sold()), est.soldCount(), est.soldMatch() * 100, Coins.format(est.cap()), s.info().traits(),
							v.lines().stream().limit(5).map(x -> x.label() + "=" + Coins.format(x.coins())).toList());
				}
			}
			if (errors.isEmpty()) continue;
			every.addAll(errors);
			everySold.addAll(soldErrors);
			everyHard.addAll(hard);
			System.out.printf("BACKTEST %-30s train %5d test %4d | sold only: %s | new mixes (%4d): %s | with listings: %s%n", e.getKey(), train.size(), errors.size(),
					stats(soldErrors), hard.size(), stats(hard), stats(errors));
		}
		System.out.printf("BACKTEST %-30s %21d | sold only: %s | new mixes (%4d): %s | with listings: %s%n", "ALL (" + Variant.NAME + ")", every.size(),
				stats(everySold), everyHard.size(), stats(everyHard), stats(every));
	}

	private static String signature(ItemInfo info) {
		List<String> parts = new ArrayList<>();
		for (ItemInfo.Part p : info.parts()) parts.add(p.priceId() + "x" + p.qty());
		parts.sort(null);
		return parts + "|" + info.stars() + "|" + info.reforge() + "|" + info.petLevel() + "|" + info.traits();
	}

	private static String stats(List<Double> errors) {
		if (errors.isEmpty()) return "none";
		List<Double> sorted = new ArrayList<>(errors);
		sorted.sort(null);
		return String.format("median %5.1f%% mean %5.1f%% 90th %5.1f%%", sorted.get(sorted.size() / 2) * 100,
				sorted.stream().mapToDouble(d -> Math.min(d, 2)).average().orElse(0) * 100, sorted.get(sorted.size() * 9 / 10) * 100);
	}
}
