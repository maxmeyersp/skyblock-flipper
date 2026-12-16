package com.sbflipper.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds BIN auctions listed well below the next cheapest copy of the same item.
 * Buying is always done by the player: this only lists candidates.
 */
public final class FlipFinder {
	/**
	 * @param listing    the cheap auction
	 * @param resellAt   the next cheapest BIN for the same item (what you could relist at)
	 * @param profit     coins kept after relisting at {@code resellAt}, minus the purchase price
	 * @param listings   how many copies are listed (more means it sells more easily)
	 */
	public record Flip(Auctions.Listing listing, double resellAt, double profit, double margin, int listings) {}

	public record Filters(double minProfit, double budget, int minListings) {
		public static final Filters DEFAULT = new Filters(100_000, Double.MAX_VALUE, 5);
	}

	private FlipFinder() {}

	public static List<Flip> find(Auctions auctions, Filters f) {
		Map<String, List<Auctions.Listing>> groups = new HashMap<>();
		for (Auctions.Listing l : auctions.all()) {
			if (l.count() != 1) continue; // stacks are priced differently, skip them
			groups.computeIfAbsent(l.flipKey(), k -> new ArrayList<>()).add(l);
		}
		List<Flip> flips = new ArrayList<>();
		for (List<Auctions.Listing> group : groups.values()) {
			if (group.size() < f.minListings()) continue;
			group.sort(Comparator.comparingDouble(Auctions.Listing::price));
			Auctions.Listing cheapest = group.get(0);
			if (cheapest.price() > f.budget()) continue;
			double resell = group.get(1).price();
			double profit = Fees.netFromBin(resell) - cheapest.price();
			if (profit < f.minProfit()) continue;
			flips.add(new Flip(cheapest, resell, profit, profit / cheapest.price(), group.size()));
		}
		flips.sort(Comparator.comparingDouble(Flip::profit).reversed());
		return flips;
	}
}
