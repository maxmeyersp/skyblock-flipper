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
		Market m = new Market(seeded != null ? Path.of(seeded) : Files.createTempDirectory("sbflip"));
		Bazaar bz = m.bazaar().join();
		Auctions ah = m.auctions().join();
		List<Recipe> recipes = m.recipes().join();
		System.out.println("bazaar products=" + bz.size() + " BIN listings=" + ah.all().size() + " recipes=" + recipes.size());
		assertTrue(bz.size() > 500);
		assertTrue(ah.all().size() > 10_000);
		assertTrue(recipes.size() > 1000);

		var crafts = CraftFinder.find(recipes, bz, ah, false, CraftFinder.Filters.DEFAULT);
		System.out.println("\nTop crafts:");
		crafts.stream().limit(15).forEach(r -> System.out.printf("  %-35s profit %8s  cost %8s  %s  inputs=%s%n",
				r.recipe().outputName(), Coins.format(r.profit()), Coins.format(r.cost()), r.soldOn(), r.recipe().inputs()));
		var forge = CraftFinder.find(recipes, bz, ah, true, CraftFinder.Filters.DEFAULT);
		System.out.println("\nTop forge:");
		forge.stream().limit(10).forEach(r -> System.out.printf("  %-35s profit %8s  /h %8s  cost %8s  %s%n",
				r.recipe().outputName(), Coins.format(r.profit()), Coins.format(r.profitPerHour()), Coins.format(r.cost()), r.soldOn()));
		var flips = FlipFinder.find(ah, FlipFinder.Filters.DEFAULT);
		System.out.println("\nTop flips (" + flips.size() + " total):");
		flips.stream().limit(15).forEach(f -> System.out.printf("  %-35s %8s -> %8s  profit %8s  n=%d key=%s%n",
				f.listing().name(), Coins.format(f.listing().price()), Coins.format(f.resellAt()),
				Coins.format(f.profit()), f.listings(), f.listing().flipKey()));
	}
}
