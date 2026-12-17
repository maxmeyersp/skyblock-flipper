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
		ah.all().stream().filter(l -> l.info().parts().size() >= 4).limit(8).forEach(l -> {
			PriceBook.Valuation v = book.value(l.info(), l.uuid());
			if (v == null) return;
			System.out.printf("  %-40s listed %8s  value %8s  base %8s (%d comps) %s%n", l.name(), Coins.format(l.price()),
					Coins.format(v.total()), Coins.format(v.base()), v.comparables(),
					v.lines().stream().limit(5).map(x -> x.label() + "=" + Coins.format(x.coins())).toList());
		});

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
}
