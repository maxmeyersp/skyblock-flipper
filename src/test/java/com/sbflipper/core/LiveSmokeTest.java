package com.sbflipper.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.*;

/** Hits the real Hypixel API and NEU repo. Run with: SBFLIP_LIVE=1 ./gradlew test */
class LiveSmokeTest {
	@Test
	void endToEnd() throws Exception {
		assumeTrue("1".equals(System.getenv("SBFLIP_LIVE")), "set SBFLIP_LIVE=1 to run");
		String seeded = System.getenv("SBFLIP_CACHE");
		Settings settings = new Settings();
		settings.liveFlips = true;
		settings.flipMinProfit = 1;
		settings.flipMinPercent = 0;
		java.util.List<FlipFinder.Flip> live = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
		MarketService m = new MarketService(seeded != null ? Path.of(seeded) : Files.createTempDirectory("sbflip"), settings, live::add);
		long t0 = System.currentTimeMillis();
		PriceBook book = m.fresh().join();
		System.out.println("first load took " + (System.currentTimeMillis() - t0) + " ms; " + m.status());
		Bazaar bz = book.bazaar();
		Auctions ah = book.auctions();
		List<Recipe> recipes = book.data().recipes();
		System.out.println("bazaar products=" + bz.size() + " BIN listings=" + ah.all().size() + " recipes=" + recipes.size()
				+ " npc prices=" + book.data().itemCount());
		assertTrue(bz.size() > 500);
		assertTrue(ah.all().size() > 10_000);
		assertTrue(recipes.size() > 1000);
		assertTrue(book.data().itemCount() > 1000);
		assertNotNull(book.data().reforgeStone("fabled"));

		System.out.println("\nSample valuations:");
		SalesHistory history = new SalesHistory();
		ah.all().stream().filter(l -> l.info().parts().size() >= 4).limit(8).forEach(l -> {
			List<PriceBook.Sale> sales = history.salesAsync(l.info()).join();
			PriceBook.Valuation v = book.value(l.info(), l.uuid(), sales, Double.NaN);
			if (v == null) return;
			PriceBook.Estimate e = v.estimate();
			System.out.printf("  %-40s listed %8s  value %8s | similar BIN %8s (%.0f%% match, %d listed) | sold %8s (%d sales, %.0f%% match, of %d) | cap %s rate %.2f%n",
					l.name(), Coins.format(l.price()), Coins.format(v.total()), Coins.format(e.lbin()), e.lbinMatch() * 100, e.lbinCount(),
					Coins.format(e.sold()), e.soldCount(), e.soldMatch() * 100, e.soldTotal(), Coins.format(e.cap()), e.upgradeRate());
		});

		// Accuracy check: price every recent sale of a few items as if it were unsold (from the other sales
		// and the current listings) and compare with what it really sold for.
		System.out.println("\nBacktest (median error against the real sold price):");
		for (String key : List.of("HYPERION", "JUJU_SHORTBOW", "TERMINATOR", "PET_TIGER_LEGENDARY", "SHADOW_ASSASSIN_CHESTPLATE",
				"ASPECT_OF_THE_VOID", "PET_GOLDEN_DRAGON_LEGENDARY", "WITHER_GOGGLES", "LIVID_DAGGER", "NECRON_CHESTPLATE")) {
			List<PriceBook.Sale> sales = history.salesAsync(new ItemInfo(key, 1, key.startsWith("PET_") ? 1 : 0, false, 0, "", List.of())).join();
			if (sales == null || sales.size() < 10) {
				System.out.println("  " + key + ": too few sales (" + (sales == null ? "none" : sales.size()) + ")");
				continue;
			}
			java.util.List<Double> errNew = new java.util.ArrayList<>(), errBin = new java.util.ArrayList<>(), errCraft = new java.util.ArrayList<>();
			for (PriceBook.Sale s : sales.subList(0, Math.min(150, sales.size()))) {
				java.util.List<PriceBook.Sale> others = new java.util.ArrayList<>(sales);
				others.remove(s);
				PriceBook.Valuation v = book.value(s.info(), null, others, Double.NaN);
				PriceBook.Valuation onlyBin = book.value(s.info(), null, null, Double.NaN);
				if (v == null || onlyBin == null || !v.source().equals("AH")) continue;
				if (System.getenv("SBFLIP_DEBUG") != null && System.getenv("SBFLIP_DEBUG").contains(key) && errNew.size() < 25) {
					PriceBook.Estimate e = v.estimate();
					System.out.printf("    DBG real %8s value %8s | bin %8s (%.0f%%, %d) | sold %8s (%d, %.0f%%) | cap %8s rate %.2f | L%d %s %s%n",
							Coins.format(s.price()), Coins.format(v.total()), Coins.format(e.lbin()), e.lbinMatch() * 100, e.lbinCount(),
							Coins.format(e.sold()), e.soldCount(), e.soldMatch() * 100, Coins.format(e.cap()), e.upgradeRate(), s.info().petLevel(),
							s.info().traits(), v.lines().stream().limit(4).map(x -> x.label() + "=" + Coins.format(x.coins())).toList());
				}
				errNew.add(Math.abs(v.total() - s.price()) / s.price());
				errBin.add(Math.abs(onlyBin.total() - s.price()) / s.price());
				double craft = v.base() + v.lines().stream().mapToDouble(PriceBook.Line::coins).sum();
				errCraft.add(Math.abs(craft - s.price()) / s.price());
			}
			System.out.printf("  %-28s %3d sales | sold+BIN %4.1f%% | BIN only %4.1f%% | old plain+upgrades %4.1f%%%n", key, errNew.size(),
					median(errNew) * 100, median(errBin) * 100, median(errCraft) * 100);
		}

		if ("1".equals(System.getenv("SBFLIP_WAIT"))) {
			m.setActive(true);
			m.start();
			long end = System.currentTimeMillis() + 150_000;
			while (System.currentTimeMillis() < end) {
				Thread.sleep(5000);
				System.out.println("  [" + (System.currentTimeMillis() - t0) / 1000 + "s] live flips so far: " + live.size() + "; " + m.status());
			}
			synchronized (live) {
				live.stream().limit(10).forEach(f -> System.out.printf("  LIVE %-35s %8s -> %8s profit %8s age %ds%n", f.listing().name(),
						Coins.format(f.listing().price()), Coins.format(f.value()), Coins.format(f.profit()),
						(System.currentTimeMillis() - f.listing().start()) / 1000));
			}
		}

		var crafts = CraftFinder.find(recipes, bz, ah, false, CraftFinder.Filters.DEFAULT);
		System.out.println("\nTop crafts:");
		crafts.stream().limit(15).forEach(r -> System.out.printf("  %-35s profit %8s  cost %8s  %s  inputs=%s%n",
				r.recipe().outputName(), Coins.format(r.profit()), Coins.format(r.cost()), r.soldOn(), r.recipe().inputs()));
		var forge = CraftFinder.find(recipes, bz, ah, true, CraftFinder.Filters.DEFAULT);
		System.out.println("\nTop forge:");
		forge.stream().limit(10).forEach(r -> System.out.printf("  %-35s profit %8s  /h %8s  cost %8s  %s%n",
				r.recipe().outputName(), Coins.format(r.profit()), Coins.format(r.profitPerHour()), Coins.format(r.cost()), r.soldOn()));
		var flips = FlipFinder.find(book, FlipFinder.Filters.DEFAULT);
		System.out.println("\nTop flips (" + flips.size() + " total):");
		flips.stream().limit(15).forEach(f -> System.out.printf("  %-35s %8s -> %8s  profit %8s  n=%d key=%s%n",
				f.listing().name(), Coins.format(f.listing().price()), Coins.format(f.value()),
				Coins.format(f.profit()), f.valuation().comparables(), f.listing().flipKey()));
	}

	private static double median(java.util.List<Double> values) {
		if (values.isEmpty()) return Double.NaN;
		java.util.List<Double> sorted = new java.util.ArrayList<>(values);
		java.util.Collections.sort(sorted);
		return sorted.get(sorted.size() / 2);
	}
}
