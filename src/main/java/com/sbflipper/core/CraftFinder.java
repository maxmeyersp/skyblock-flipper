package com.sbflipper.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Works out which recipes make the most coins at current prices. */
public final class CraftFinder {
	public static final String COINS = "SKYBLOCK_COIN";

	/**
	 * @param costs      what each ingredient costs in total (price key -> coins)
	 * @param sellEach   coins you keep per output item, after tax
	 * @param soldOn     "Bazaar" or "AH"
	 * @param profitPerHour for forge recipes; same as profit for crafting
	 */
	public record Result(Recipe recipe, double cost, double sellEach, double profit, double margin,
						 double profitPerHour, String soldOn, Map<String, Double> costs) {}

	/** Limits that keep the list to things you can actually sell. */
	public record Filters(double minProfit, double maxCost, double minWeeklyBazaarCoins, int minAhListings) {
		public static final Filters DEFAULT = new Filters(10_000, Double.MAX_VALUE, 20_000_000, 3);
	}

	private CraftFinder() {}

	public static List<Result> find(List<Recipe> recipes, Bazaar bazaar, Auctions auctions, boolean forge, Filters f) {
		List<Result> results = new ArrayList<>();
		for (Recipe r : recipes) {
			if (r.forge() != forge) continue;
			Result res = evaluate(r, bazaar, auctions, f);
			if (res != null && res.profit() >= f.minProfit() && res.cost() <= f.maxCost()) results.add(res);
		}
		// Sorted by profit per craft. Forge times are shown but not used for sorting, because
		// many forge upgrades take 30 seconds and would swamp a per-hour ranking.
		results.sort(Comparator.comparingDouble(Result::profit).reversed());
		return dedupe(results);
	}

	/** Prices one recipe. Returns null if an ingredient or the output can't be priced or sold. */
	public static Result evaluate(Recipe r, Bazaar bazaar, Auctions auctions, Filters f) {
		Map<String, Double> costs = new LinkedHashMap<>();
		double total = 0;
		for (var in : r.inputs().entrySet()) {
			double unit = buyPrice(in.getKey(), bazaar, auctions);
			if (Double.isNaN(unit)) return null;
			double c = unit * in.getValue();
			costs.put(in.getKey(), c);
			total += c;
		}
		if (total <= 0) return null;

		double sellEach;
		String soldOn;
		Bazaar.Product p = bazaar == null ? null : bazaar.get(r.output());
		if (p != null) {
			if (Double.isNaN(p.instaSell()) || p.instaSell() * p.instaSoldWeek() < f.minWeeklyBazaarCoins()) return null;
			sellEach = Fees.netFromBazaarSell(p.instaSell());
			soldOn = "Bazaar";
		} else if (auctions != null && auctions.listingCount(r.output()) >= f.minAhListings()) {
			sellEach = Fees.netFromBin(auctions.lowestBin(r.output()));
			soldOn = "AH";
		} else {
			return null;
		}
		double revenue = sellEach * r.outputCount();
		double profit = revenue - total;
		double perHour = r.forge() && r.durationSec() > 0 ? profit * 3600.0 / r.durationSec() : profit;
		return new Result(r, total, sellEach, profit, profit / total, perHour, soldOn, costs);
	}

	/** Cheapest way to get one unit: insta-buy on the Bazaar, else the lowest BIN. */
	static double buyPrice(String key, Bazaar bazaar, Auctions auctions) {
		if (key.equals(COINS)) return 1;
		Bazaar.Product p = bazaar == null ? null : bazaar.get(key);
		if (p != null && !Double.isNaN(p.instaBuy()) && p.instaBoughtWeek() > 0) return p.instaBuy();
		if (auctions != null) return auctions.lowestBin(key);
		return Double.NaN;
	}

	/** Keeps only the best recipe for each output (some items have several recipes). */
	private static List<Result> dedupe(List<Result> sorted) {
		Map<String, Result> best = new LinkedHashMap<>();
		for (Result r : sorted) best.putIfAbsent(r.recipe().output(), r);
		return new ArrayList<>(best.values());
	}
}
