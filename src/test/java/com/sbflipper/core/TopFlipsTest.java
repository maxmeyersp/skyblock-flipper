package com.sbflipper.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Prints the biggest flips the current listings give, first valued from listings alone and then again
 * with the item's sold auctions, with the maths behind each. The top of this list is where a wrong
 * value shows first. Run with: SBFLIP_TOPFLIPS=20 SBFLIP_CACHE=dir ./gradlew cleanTest test --tests '*TopFlips*' -i
 */
class TopFlipsTest {
	@Test
	void topFlips() throws Exception {
		String count = System.getenv("SBFLIP_TOPFLIPS");
		assumeTrue(count != null, "set SBFLIP_TOPFLIPS=<how many> to run");
		MarketService m = new MarketService(Path.of(System.getenv("SBFLIP_CACHE")), new Settings(), f -> {});
		PriceBook book = m.fresh().join();
		System.out.println(m.status() + "; weights for " + book.weights().items().size() + " items");
		SalesHistory history = new SalesHistory();
		long t0 = System.nanoTime();
		List<FlipFinder.Flip> flips = FlipFinder.find(book, FlipFinder.Filters.DEFAULT);
		long t1 = System.nanoTime();
		FlipFinder.find(book, FlipFinder.Filters.DEFAULT);
		System.out.println(flips.size() + " flips from listings alone, found in " + (t1 - t0) / 1_000_000 + " ms (again: " + (System.nanoTime() - t1) / 1_000_000 + " ms)");
		int shown = 0;
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (FlipFinder.Flip f : flips) {
			if (!seen.add(f.listing().info().key()) && System.getenv("SBFLIP_ALL") == null) continue;
			if (shown++ >= Integer.parseInt(count)) break;
			print("listings", f.listing(), f.valuation(), f);
			List<PriceBook.Sale> sales = history.salesAsync(f.listing().info()).join();
			PriceBook.Valuation v = book.value(f.listing().info(), f.listing().uuid(), sales, Double.NaN);
			print("  +sales", f.listing(), v, v == null ? null : FlipFinder.check(f.listing(), v, f.listing().price(), FlipFinder.Filters.DEFAULT));
			Thread.sleep(1100);
		}
	}

	private static void print(String label, Auctions.Listing l, PriceBook.Valuation v, FlipFinder.Flip f) {
		if (v == null) {
			System.out.println(label + " no value");
			return;
		}
		PriceBook.Estimate e = v.estimate();
		System.out.printf("%s %-34s %s listed %8s value %8s resale %8s profit %8s | base %8s | bin %8s (%.0f%%, %d, listed %s) | sold %8s (%d of %d, %.0f%%, %s..%s, %.1f/day) | cap %8s | yardstick %8s | weights from %d%n",
				label, l.name(), l.info().key(), Coins.format(l.price()), Coins.format(v.total()), f == null ? "-" : Coins.format(f.resale()),
				f == null ? "-" : Coins.format(f.profit()), Coins.format(v.base()),
				e == null ? "-" : Coins.format(e.lbin()), e == null ? 0 : e.lbinMatch() * 100, e == null ? 0 : e.lbinCount(),
				e == null ? "-" : Coins.format(e.lbinListed()),
				e == null ? "-" : Coins.format(e.sold()), e == null ? 0 : e.soldCount(), e == null ? 0 : e.soldTotal(), e == null ? 0 : e.soldMatch() * 100,
				e == null ? "-" : Coins.format(e.soldLow()), e == null ? "-" : Coins.format(e.soldHigh()), e == null ? 0 : e.soldPerDay(),
				e == null ? "-" : Coins.format(e.cap()), e == null ? "-" : Coins.format(e.anchor()), e == null ? 0 : e.weightSales());
		if (label.startsWith("listings")) {
			System.out.println("      " + v.lines().stream().map(x -> x.label() + " " + Coins.format(x.coins()) + "->" + Coins.format(x.worth())).toList());
		}
	}
}
