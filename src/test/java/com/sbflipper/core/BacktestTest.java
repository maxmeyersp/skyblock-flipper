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
 * (TAG_page.json) or the weights job's sales.tsv.gz, and SBFLIP_CACHE at the item data cache. For each
 * item the weights are fitted on the older three quarters of its sales; each sale of the newest quarter
 * is then valued as of the moment it sold, from all sales before it, and compared with what it sold for.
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
				if (f.toString().endsWith(".json")) {
					SalesHistory.parseSales(Files.readString(f)).forEach((k, v) -> all.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
				} else if (f.getFileName().toString().equals("sales.tsv.gz")) {
					readStore(f, all); // the weights job's rolling sales file
				}
			}
		}
		Map<String, List<Double>> groups = new TreeMap<>();
		long[] over = new long[6];
		List<Double> every = new ArrayList<>(), everySold = new ArrayList<>(), everyHard = new ArrayList<>(), everySales = new ArrayList<>(), everyList = new ArrayList<>(), everyFile = new ArrayList<>();
		System.out.println("\nBACKTEST median / mean error of the value against the real sold price");
		for (Map.Entry<String, List<PriceBook.Sale>> e : all.entrySet()) {
			List<PriceBook.Sale> sales = new ArrayList<>(e.getValue());
			if (sales.size() < 60) continue;
			if (System.getenv("SBFLIP_ONLY") != null && !e.getKey().matches(System.getenv("SBFLIP_ONLY"))) continue;
			sales.sort(Comparator.comparingLong(PriceBook.Sale::end));
			int cut = sales.size() * 3 / 4;
			List<PriceBook.Sale> train = List.copyOf(sales.subList(0, cut));
			List<PriceBook.Sale> test = sales.subList(cut, sales.size());
			PriceBook book = Variant.book(live, e.getKey(), train);
			PriceBook unlisted = new PriceBook(book.bazaar(), Auctions.EMPTY, book.data(), book.weights());
			double[] prices = train.stream().mapToDouble(PriceBook.Sale::price).sorted().toArray();
			double median = prices[prices.length / 2];
			List<Double> errors = new ArrayList<>(), soldErrors = new ArrayList<>(), hard = new ArrayList<>(), salesErrors = new ArrayList<>(), listErrors = new ArrayList<>();
			java.util.Set<String> known = new java.util.HashSet<>();
			for (PriceBook.Sale s : train) known.add(signature(s.info()));
			int step = Math.max(1, test.size() / 120);
			for (int i = 0; i < test.size(); i += step) {
				PriceBook.Sale s = test.get(i);
				if (s.price() < median * 0.1 || s.price() > median * 10) continue;
				// Valued as of the moment it sold, from every sale before it (the weights are older: they
				// come from the daily file, here fitted on the oldest three quarters).
				PriceBook.Valuation v = book.value(s.info(), null, sales.subList(0, cut + i), Double.NaN, s.end());
				if (v == null || !v.source().equals("AH")) continue;
				errors.add(Math.abs(v.total() - s.price()) / s.price());
				// The "similar sold" number alone: today's listings can't be blamed for last week's prices.
				double sold = v.estimate().sold() / s.info().count();
				soldErrors.add(Double.isNaN(sold) ? 1 : Math.abs(sold - s.price()) / s.price());
				// The value from sales alone (no listings at all), and from today's listings alone.
				PriceBook.Valuation fromSales = unlisted.value(s.info(), null, sales.subList(0, cut + i), Double.NaN, s.end());
				salesErrors.add(fromSales == null ? 1 : Math.abs(fromSales.total() - s.price()) / s.price());
				PriceBook.Valuation fromListings = book.value(s.info(), null, null, Double.NaN, s.end());
				if (fromListings != null) listErrors.add(Math.abs(fromListings.total() - s.price()) / s.price());
				PriceBook.Valuation fromFile = unlisted.value(s.info(), null, null, Double.NaN, s.end());
				if (fromFile != null) everyFile.add(Math.abs(fromFile.total() - s.price()) / s.price());
				if (fromListings != null) {
					over[0]++;
					if (fromListings.total() > 1.5 * s.price()) over[1]++;
					if (fromListings.total() > 3 * s.price()) over[2]++;
				}
				over[3]++;
				if (v.total() > 1.5 * s.price()) over[4]++;
				if (v.total() > 3 * s.price()) over[5]++;
				// "New mix": no copy with exactly these upgrades sold before, so the weights have to bridge the gap.
				if (!known.contains(signature(s.info()))) hard.add(soldErrors.get(soldErrors.size() - 1));
				if (e.getKey().equals(System.getenv("SBFLIP_ROWS")) && i % (step * 8) == 0) {
					PriceBook.Estimate est = v.estimate();
					System.out.printf("BACKTEST   real %8s value %8s | bin %8s listed %8s (%.0f%%, %d) | sold %8s (%d, %.0f%%) | cap %8s | %s %s%n",
							Coins.format(s.price()), Coins.format(v.total()), Coins.format(est.lbin()), Coins.format(est.lbinListed()), est.lbinMatch() * 100,
							est.lbinCount(), Coins.format(est.sold()), est.soldCount(), est.soldMatch() * 100, Coins.format(est.cap()), "L" + s.info().petLevel() + " " + s.info().traits(),
							v.lines().stream().limit(5).map(x -> x.label() + "=" + Coins.format(x.coins())).toList());
				}
			}
			if (errors.isEmpty()) continue;
			String group = e.getKey().startsWith("PET_") ? "pets" : median < 2e6 ? "items under 2M" : median < 20e6 ? "items 2M-20M"
					: median < 200e6 ? "items 20M-200M" : "items above 200M";
			groups.computeIfAbsent(group, g -> new ArrayList<>()).addAll(errors);
			groups.computeIfAbsent(group + ", new mixes", g -> new ArrayList<>()).addAll(hard);
			every.addAll(errors);
			everySold.addAll(soldErrors);
			everyHard.addAll(hard);
			everySales.addAll(salesErrors);
			everyList.addAll(listErrors);
			System.out.printf("BACKTEST %-30s train %5d test %4d | sold only: %s | new mixes (%4d): %s | with listings: %s%n", e.getKey(), train.size(), errors.size(),
					stats(soldErrors), hard.size(), stats(hard), stats(errors));
		}
		groups.forEach((g, errs) -> System.out.printf("BACKTEST GROUP %-28s %6d | %s%n", g, errs.size(), stats(errs)));
		System.out.printf("BACKTEST TOO HIGH listings alone: %.2f%% over 1.5x, %.2f%% over 3x | with sales: %.2f%% over 1.5x, %.2f%% over 3x%n",
				100.0 * over[1] / over[0], 100.0 * over[2] / over[0], 100.0 * over[4] / over[3], 100.0 * over[5] / over[3]);
		System.out.printf("BACKTEST SALES ALONE %s | LISTINGS ALONE %s | FILE ALONE (%d) %s%n", stats(everySales), stats(everyList), everyFile.size(), stats(everyFile));
		System.out.printf("BACKTEST %-30s %21d | sold only: %s | new mixes (%4d): %s | with listings: %s%n", "ALL (" + Variant.NAME + ")", every.size(),
				stats(everySold), everyHard.size(), stats(everyHard), stats(every));
	}

	private static void readStore(Path file, Map<String, List<PriceBook.Sale>> all) throws java.io.IOException {
		try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(Files.newInputStream(file)),
				java.nio.charset.StandardCharsets.UTF_8))) {
			for (String line; (line = in.readLine()) != null; ) {
				if (line.startsWith("#") || line.isEmpty()) continue;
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
				if (!f[8].isEmpty()) for (String t : f[8].split(",")) traits.add(java.net.URLDecoder.decode(t, java.nio.charset.StandardCharsets.UTF_8));
				ItemInfo info = new ItemInfo(f[3], 1, Integer.parseInt(f[4]), recomb, Integer.parseInt(f[5]), f[6], List.copyOf(parts), List.copyOf(traits));
				all.computeIfAbsent(f[3], k -> new ArrayList<>()).add(new PriceBook.Sale(f[0], info, Double.parseDouble(f[2]), Long.parseLong(f[1])));
			}
		}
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
