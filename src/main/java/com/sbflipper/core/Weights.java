package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;

/**
 * What every upgrade is really worth on every item, learned from sold auctions.
 *
 * An upgrade's cost says little about what it adds to an item's price: a Recombobulator adds almost its
 * full cost to a Hyperion and next to nothing to a cheap sword, and an enchantment that doesn't suit an
 * item adds nothing at all. So for each item a weight is fitted for each upgrade: the share of the
 * upgrade's cost that buyers actually paid for it on that item (0 = worthless there, 1 = full cost).
 * Upgrades and traits without a price tag get an amount in coins instead.
 *
 * The weights file is rebuilt every day from up to a month of sold auctions by a job in the mod's GitHub
 * repository (see tools/WeightsJob) and downloaded by the mod. For an item the file doesn't cover, the
 * same fit runs in the mod on the item's recent sales.
 */
public final class Weights {
	/** Items are grouped by price for the fallback weights: under 2M, 2M to 20M, 20M to 200M, above. */
	private static final double[] TIER_LIMITS = {2e6, 20e6, 200e6};
	public static final int TIERS = TIER_LIMITS.length + 1;
	/**
	 * A weight is never fitted above this: nobody pays much more for an upgrade than it costs to buy it
	 * and put it on a plain copy.
	 */
	private static final double MAX_WEIGHT = 1.1;
	/**
	 * Starting weights for when nothing has been learned yet (no weights file and no sales): roughly
	 * what each kind of upgrade fetches across the auction house.
	 */
	private static final Map<String, Double> DEFAULTS = Map.ofEntries(Map.entry("enchant", 0.85), Map.entry("ultimate enchant", 0.85),
			Map.entry("gem", 0.9), Map.entry("recomb", 0.8), Map.entry("potato book", 0.8), Map.entry("stars", 0.75),
			Map.entry("master stars", 0.9), Map.entry("reforge", 0.7), Map.entry("scroll", 0.95), Map.entry("rune", 0.6),
			Map.entry("cosmetic", 0.7), Map.entry("pet item", 0.8), Map.entry("other", 0.8));
	private static final long DAY = 24 * 3_600_000L;
	/**
	 * How many sales' worth of doubt each kind of unknown starts with. A weight only moves away from its
	 * starting point as the sales with that upgrade outnumber this.
	 */
	private static final double KIND_DOUBT = 8, SINGLE_DOUBT = 15, FLAT_DOUBT = 5, TRAIT_DOUBT = 3;
	/** A sale the weights explain to within 5% counts fully; beyond that it counts less and less. */
	private static final double ROBUST = 0.05;

	public static final Weights EMPTY = new Weights(0, 0, Map.of(), Map.of());

	/**
	 * The weights of one item.
	 *
	 * @param n        how many sales they were fitted from
	 * @param price    typical price of the item in those sales
	 * @param classes  weight per kind of upgrade ("enchant", "gem", "recomb" ...)
	 * @param features weight of single upgrades that differ from their kind (key: the upgrade's id)
	 * @param flat     coins added (or taken off) by upgrades and traits that have no price tag
	 * @param levels   pets only: what the pet sells for at each level, as {levels, prices} (null if unknown)
	 * @param base     what a copy without any upgrade went for in the newest sales, so that base + the
	 *                 worth of a copy's upgrades is what that copy should go for (NaN if unknown)
	 */
	public record Item(int n, double price, Map<String, Double> classes, Map<String, Double> features, Map<String, Double> flat,
			double[][] levels, double base) {
		public static final Item NONE = new Item(0, 0, Map.of(), Map.of(), Map.of());

		public Item(int n, double price, Map<String, Double> classes, Map<String, Double> features, Map<String, Double> flat) {
			this(n, price, classes, features, flat, null, Double.NaN);
		}

		public Item(int n, double price, Map<String, Double> classes, Map<String, Double> features, Map<String, Double> flat, double[][] levels) {
			this(n, price, classes, features, flat, levels, Double.NaN);
		}

		public Item withLevels(double[][] curve) {
			return new Item(n, price, classes, features, flat, curve, base);
		}

		public Item withBase(double plain) {
			return new Item(n, price, classes, features, flat, levels, plain);
		}
	}

	/**
	 * What a pet of this kind sells for at a level, from its sold auctions, or NaN if the file has no
	 * price-by-level curve for it.
	 */
	public double levelPrice(String priceKey, int level) {
		Item item = items.get(priceKey);
		return item == null || item.levels() == null ? Double.NaN : interpolate(item.levels(), level);
	}

	/**
	 * A pet's price by level, from sold copies. A higher level never sells for less, so the typical
	 * price at each level is smoothed into a curve that only rises; levels nobody sold are read off the
	 * line between their neighbours.
	 *
	 * @return {levels, prices}, or null with fewer than 8 sales
	 */
	public static double[][] levelCurve(int[] levels, double[] prices) {
		if (levels.length < 8) return null;
		TreeMap<Integer, List<Double>> byLevel = new TreeMap<>();
		for (int i = 0; i < levels.length; i++) if (prices[i] > 0) byLevel.computeIfAbsent(levels[i], k -> new ArrayList<>()).add(prices[i]);
		int n = byLevel.size();
		if (n == 0) return null;
		double[] level = new double[n], value = new double[n], weight = new double[n];
		int i = 0;
		for (Map.Entry<Integer, List<Double>> e : byLevel.entrySet()) {
			List<Double> p = e.getValue();
			p.sort(null);
			level[i] = e.getKey();
			value[i] = p.get(p.size() / 2);
			weight[i++] = p.size();
		}
		// Pool neighbours until the curve only rises.
		double[] blockValue = new double[n], blockWeight = new double[n];
		int[] blockSize = new int[n];
		int blocks = 0;
		for (i = 0; i < n; i++) {
			blockValue[blocks] = value[i];
			blockWeight[blocks] = weight[i];
			blockSize[blocks++] = 1;
			while (blocks > 1 && blockValue[blocks - 2] > blockValue[blocks - 1]) {
				double w = blockWeight[blocks - 2] + blockWeight[blocks - 1];
				blockValue[blocks - 2] = (blockValue[blocks - 2] * blockWeight[blocks - 2] + blockValue[blocks - 1] * blockWeight[blocks - 1]) / w;
				blockWeight[blocks - 2] = w;
				blockSize[blocks - 2] += blockSize[blocks - 1];
				blocks--;
			}
		}
		// One point per pooled block, at the middle of the levels it covers (weighted by sales).
		double[] outLevel = new double[blocks], outValue = new double[blocks];
		int at = 0;
		for (int b = 0; b < blocks; b++) {
			double sum = 0, w = 0;
			for (int k = 0; k < blockSize[b]; k++, at++) {
				sum += level[at] * weight[at];
				w += weight[at];
			}
			outLevel[b] = Math.round(sum / w);
			outValue[b] = Math.round(blockValue[b]);
		}
		return new double[][]{outLevel, outValue};
	}

	/** A pet's price at a level, read off its price-by-level curve. */
	public static double interpolate(double[][] curve, int level) {
		double[] x = curve[0], y = curve[1];
		if (level <= x[0]) return y[0];
		for (int i = 1; i < x.length; i++) {
			if (level <= x[i]) return y[i - 1] + (y[i] - y[i - 1]) * (level - x[i - 1]) / Math.max(1, x[i] - x[i - 1]);
		}
		return y[y.length - 1];
	}

	/** An item's weights with the fallbacks filled in: answers what any upgrade adds on that item. */
	public static final class Model {
		private final Item item;
		private final ToDoubleFunction<String> prior;
		private final double itemPrice;

		Model(Item item, ToDoubleFunction<String> prior, double itemPrice) {
			this.item = item;
			this.prior = prior;
			this.itemPrice = itemPrice;
		}

		public Item item() {
			return item;
		}

		/** Share of its cost that an upgrade adds on this item. */
		public double weight(String feature) {
			Double w = item.features().get(feature);
			if (w != null) return w;
			String kind = kindOf(feature);
			Double c = item.classes().get(kind);
			return c != null ? c : prior.applyAsDouble(kind);
		}

		/** Coins an upgrade adds on this item. {@code cost} is what the upgrade costs to buy (0 if it has no price). */
		public double worth(String feature, double cost) {
			double worth = weight(feature) * cost;
			// Nothing is known about this kind of upgrade on this item: it is not assumed to add more
			// than the item itself is worth.
			if (itemPrice > 0 && worth > itemPrice && !item.features().containsKey(feature) && !item.classes().containsKey(kindOf(feature))) {
				worth = itemPrice;
			}
			return worth + item.flat().getOrDefault(feature, 0.0);
		}

		public boolean knows(String feature) {
			return item.flat().containsKey(feature);
		}
	}

	private final long time;
	private final long sales;
	private final Map<String, double[]> tiers;
	private final Map<String, Item> items;

	public Weights(long time, long sales, Map<String, double[]> tiers, Map<String, Item> items) {
		this.time = time;
		this.sales = sales;
		this.tiers = tiers;
		this.items = items;
	}

	/** When the file was built (epoch milliseconds), 0 if there is none. */
	public long time() {
		return time;
	}

	/** How many sold auctions the file was built from. */
	public long sales() {
		return sales;
	}

	public int size() {
		return items.size();
	}

	public Item item(String priceKey) {
		return items.get(priceKey);
	}

	public Map<String, Item> items() {
		return items;
	}

	public Map<String, double[]> tiers() {
		return tiers;
	}

	/**
	 * The fallback weight for a kind of upgrade on an item of about this price: what that kind of upgrade
	 * fetches on similarly priced items across the whole auction house, or a built-in guess if the file
	 * doesn't say.
	 */
	public double prior(String kind, double itemPrice) {
		if (kind.equals("pet level")) return 1;
		double fallback = DEFAULTS.getOrDefault(kind, 0.8);
		double[] t = tiers.get(kind);
		if (t == null) return fallback;
		double w = t[tier(itemPrice)];
		return Double.isNaN(w) ? fallback : w;
	}

	public Model model(Item item, double itemPrice) {
		return new Model(item == null ? Item.NONE : item, kind -> prior(kind, itemPrice), itemPrice);
	}

	public static int tier(double price) {
		int t = 0;
		while (t < TIER_LIMITS.length && price >= TIER_LIMITS[t]) t++;
		return t;
	}

	/** Which kind of upgrade a feature is. Upgrades of one kind share a weight until the sales say otherwise. */
	public static String kindOf(String feature) {
		if (feature.startsWith("trait:")) return "trait";
		if (feature.startsWith("reforge:")) return "reforge";
		if (feature.equals("stars") || feature.equals("master stars") || feature.equals("pet level")) return feature;
		if (feature.startsWith("ENCHANTMENT_ULTIMATE_")) return "ultimate enchant";
		if (feature.startsWith("ENCHANTMENT_")) return "enchant";
		if (feature.endsWith("_GEM")) return "gem";
		if (feature.equals("RECOMBOBULATOR_3000")) return "recomb";
		if (feature.equals("HOT_POTATO_BOOK") || feature.equals("FUMING_POTATO_BOOK")) return "potato book";
		if (feature.contains("_RUNE_")) return "rune";
		if (feature.startsWith("PET_SKIN_") || feature.startsWith("DYE_") || feature.contains("SKIN")) return "cosmetic";
		if (feature.startsWith("PET_ITEM_")) return "pet item";
		if (feature.endsWith("_SCROLL")) return "scroll";
		return "other";
	}

	// ---------------------------------------------------------------------------------------------
	// Fitting

	/**
	 * A sale's price in a form that can be compared across copies when looking for junk prices: for a
	 * pet, the price as a multiple of what its level usually goes for; otherwise the price itself.
	 */
	static double relativePrice(double price, Map<String, Double> features) {
		Double level = features.get("pet level");
		return level != null && level > 0 ? price / level : price;
	}

	/**
	 * The result of a fit.
	 *
	 * @param support for each kind of upgrade, how many of the sales had it
	 */
	public record Fit(Item item, Map<String, Integer> support) {}

	/**
	 * Fits one item's weights from sold copies.
	 *
	 * Every sale says: price = the plain item + (weight of each upgrade on it x that upgrade's cost) +
	 * (coins for each trait). The weights that explain the sales best are found in two rounds: first one
	 * weight per kind of upgrade, then one per single upgrade. An upgrade seen on only a few sales stays
	 * close to the weight of its kind, and a kind seen on only a few sales stays close to {@code prior}
	 * (what it fetches on similarly priced items), so thin data never produces wild weights. Sales at odd
	 * prices are left out, and newer sales count more.
	 *
	 * @param features for each sale its upgrades as "id -> cost in coins" (0 = no price tag)
	 * @param prices   what each sold for
	 * @param ends     when each sold (epoch milliseconds)
	 * @param prior    fallback weight per kind of upgrade
	 * @return null if there are too few usable sales
	 */
	public static Fit fit(List<Map<String, Double>> features, double[] prices, long[] ends, long now, ToDoubleFunction<String> prior) {
		int total = prices.length;
		if (total < 8) return null;
		double[] sorted = prices.clone();
		Arrays.sort(sorted);
		double median = sorted[total / 2];
		// Gifts for a few coins and wild overpays are left out (for pets, judged against their level).
		double[] relative = new double[total];
		for (int i = 0; i < total; i++) relative[i] = relativePrice(prices[i], features.get(i));
		double[] sortedRelative = relative.clone();
		Arrays.sort(sortedRelative);
		double middle = sortedRelative[total / 2];
		List<Integer> rows = new ArrayList<>();
		for (int i = 0; i < total; i++) {
			if (prices[i] > 0 && relative[i] >= middle * 0.1 && relative[i] <= middle * 10) rows.add(i);
		}
		int n = rows.size();
		if (n < 8) return null;
		// How much each sale counts: newer sales more, and every sale by its error in percent, not in
		// coins, so that the many cheap copies are not drowned out by a few expensive ones.
		double[] y = new double[n], rho = new double[n];
		for (int r = 0; r < n; r++) {
			int i = rows.get(r);
			y[r] = prices[i];
			double scale = median / Math.max(prices[i], 0.25 * median);
			rho[r] = Math.max(0.2, Math.exp(-Math.max(0, now - ends[i]) / (20.0 * DAY))) * scale * scale;
		}

		// Round 1: one column per kind of upgrade (the cost of everything of that kind on the sale).
		Map<String, Column> kinds = new TreeMap<>();
		Map<String, Column> singles = new TreeMap<>();
		Map<String, Column> flats = new TreeMap<>();
		for (int r = 0; r < n; r++) {
			for (Map.Entry<String, Double> e : features.get(rows.get(r)).entrySet()) {
				double cost = e.getValue();
				if (cost > 0) {
					kinds.computeIfAbsent(kindOf(e.getKey()), k -> new Column()).add(r, cost);
					singles.computeIfAbsent(e.getKey(), k -> new Column()).add(r, cost);
				} else {
					flats.computeIfAbsent(e.getKey(), k -> new Column()).add(r, 1);
				}
			}
		}
		List<Column> round1 = new ArrayList<>();
		for (Map.Entry<String, Column> e : kinds.entrySet()) {
			Column c = e.getValue();
			// A pet's level is not an extra on top of the pet: its "cost" is what pets of that level sell
			// for, so it starts at full weight however cheap the typical (low-level) pet is.
			c.prior = e.getKey().equals("pet level") ? 1 : cap(prior.applyAsDouble(e.getKey()), c, median);
			c.max = MAX_WEIGHT;
			c.penalty = KIND_DOUBT * c.meanSquare(rho);
			c.width = 0.35;
			round1.add(c);
		}
		solveTwice(round1, y, rho, median);

		// Round 2: one column per single upgrade, starting from (and held near) the weight of its kind.
		List<Column> round2 = new ArrayList<>();
		for (Map.Entry<String, Column> e : singles.entrySet()) {
			Column c = e.getValue();
			double kind = kinds.get(kindOf(e.getKey())).weight;
			c.prior = e.getKey().equals("pet level") ? kind : cap(kind, c, median);
			c.max = MAX_WEIGHT;
			c.penalty = SINGLE_DOUBT * c.meanSquare(rho);
			c.width = 0.25;
			round2.add(c);
		}
		for (Map.Entry<String, Column> e : flats.entrySet()) {
			Column c = e.getValue();
			boolean trait = e.getKey().startsWith("trait:");
			c.prior = 0;
			// A trait can also make an item cheaper (a candied pet). An upgrade never does.
			c.min = trait ? -0.9 * median : 0;
			// A trait can multiply the price (a Crown of Avarice full of coins, Final Destination armour
			// with 50,000 kills), up to the ten times the typical price that still counts as a sensible sale.
			c.max = (trait ? 10 : 0.9) * median;
			// A trait is believed after fewer sales than an upgrade: nothing else explains its price.
			c.penalty = (trait ? TRAIT_DOUBT : FLAT_DOUBT) * c.meanSquare(rho);
			c.width = (trait ? 0.3 : 0.1) * median;
			round2.add(c);
		}
		solveTwice(round2, y, rho, median);

		Map<String, Double> classOut = new LinkedHashMap<>(), featureOut = new LinkedHashMap<>(), flatOut = new LinkedHashMap<>();
		Map<String, Integer> support = new HashMap<>();
		for (Map.Entry<String, Column> e : kinds.entrySet()) {
			classOut.put(e.getKey(), round(e.getValue().weight));
			support.put(e.getKey(), e.getValue().size);
		}
		for (Map.Entry<String, Column> e : singles.entrySet()) {
			Column c = e.getValue();
			double kind = classOut.get(kindOf(e.getKey()));
			// Only worth writing down if it differs from its kind by an amount anyone would notice.
			if (c.size >= 3 && Math.abs(c.weight - kind) >= 0.05 && Math.abs(c.weight - kind) * c.mean() >= 0.002 * median) {
				featureOut.put(e.getKey(), round(c.weight));
			}
		}
		for (Map.Entry<String, Column> e : flats.entrySet()) {
			Column c = e.getValue();
			if (c.size < 3) continue;
			boolean trait = e.getKey().startsWith("trait:");
			if (trait || Math.abs(c.weight) >= 0.01 * median) flatOut.put(e.getKey(), (double) Math.round(c.weight));
		}
		return new Fit(new Item(n, median, classOut, featureOut, flatOut), support);
	}

	/**
	 * Where a weight starts. Until the sales say otherwise, an upgrade is not assumed to add more than
	 * the item's own typical price: a 5M upgrade on a 100k sword starts near zero, not at full cost.
	 */
	private static double cap(double prior, Column c, double median) {
		double cost = c.mean();
		return cost <= 0 ? prior : Math.min(prior, median / cost);
	}

	/**
	 * Identical copies never sell for identical prices. An upgrade's weight can only be read off the
	 * sales if what it adds stands out from that scatter: a 100k enchantment on a 500M item can't, so it
	 * keeps the weight of its kind however many sales there are. So: solve once to see how much prices
	 * scatter, then again with every weight held to its starting point by that much.
	 */
	private static void solveTwice(List<Column> columns, double[] y, double[] rho, double median) {
		for (Column c : columns) c.weight = c.prior;
		double scatter = solve(columns, y, rho, median);
		for (Column c : columns) {
			c.weight = c.prior;
			c.penalty += square(scatter / c.width);
		}
		solve(columns, y, rho, median);
	}

	private static double square(double v) {
		return v * v;
	}

	private static double round(double w) {
		return Math.round(w * 100) / 100.0;
	}

	/** One unknown of the fit and the sales it appears on. */
	private static final class Column {
		int[] rows = new int[8];
		double[] values = new double[8];
		int size;
		double weight, prior, penalty, min, max, width;

		void add(int row, double value) {
			if (size > 0 && rows[size - 1] == row) { // the same upgrade twice on one item
				values[size - 1] += value;
				return;
			}
			if (size == rows.length) {
				rows = Arrays.copyOf(rows, size * 2);
				values = Arrays.copyOf(values, size * 2);
			}
			rows[size] = row;
			values[size++] = value;
		}

		double mean() {
			double s = 0;
			for (int i = 0; i < size; i++) s += values[i];
			return size == 0 ? 0 : s / size;
		}

		/** Average of (how much the sale counts x value squared) over the sales that have this column. */
		double meanSquare(double[] rho) {
			double s = 0;
			for (int i = 0; i < size; i++) s += rho[rows[i]] * values[i] * values[i];
			return size == 0 ? 0 : s / size;
		}
	}

	/**
	 * Finds the weights that explain the prices best, with a pull towards each column's prior, one
	 * column at a time. It is repeated a few times, each time counting a sale less the worse the current
	 * weights explain it, so the answer follows what most sales say (like a median) and a few junk sales,
	 * gifts or overpays don't bend it.
	 */
	private static double solve(List<Column> columns, double[] y, double[] rho, double median) {
		int n = y.length;
		double[] rest = new double[n], count = rho.clone();
		double base = 0;
		for (int pass = 0; pass < 8; pass++) {
			// what is left of each price after the current weights
			System.arraycopy(y, 0, rest, 0, n);
			for (Column c : columns) for (int i = 0; i < c.size; i++) rest[c.rows[i]] -= c.weight * c.values[i];
			for (int i = 0; i < n; i++) rest[i] -= base;
			for (int sweep = 0; sweep < 100; sweep++) {
				double moved = 0;
				double sum = 0, weight = 0;
				for (int i = 0; i < n; i++) {
					sum += count[i] * rest[i];
					weight += count[i];
				}
				double shift = weight > 0 ? sum / weight : 0;
				base += shift;
				for (int i = 0; i < n; i++) rest[i] -= shift;
				moved = Math.max(moved, Math.abs(shift) / median);
				for (Column c : columns) {
					double num = 0, den = 0, typical = 0, counted = 0, full = 0;
					for (int i = 0; i < c.size; i++) {
						int r = c.rows[i];
						double x = c.values[i];
						num += count[r] * x * (rest[r] + c.weight * x);
						den += count[r] * x * x;
						typical = Math.max(typical, x);
						counted += count[r];
						full += rho[r];
					}
					// The pull towards the prior shrinks along with the sales: otherwise sales that
					// disagree with the prior would be mistaken for odd ones and the prior would always win.
					double pull = full > 0 ? c.penalty * counted / full : c.penalty;
					num += pull * c.prior;
					den += pull;
					if (den <= 0) continue;
					double next = Math.max(c.min, Math.min(c.max, num / den));
					double change = next - c.weight;
					if (change == 0) continue;
					for (int i = 0; i < c.size; i++) rest[c.rows[i]] -= change * c.values[i];
					c.weight = next;
					moved = Math.max(moved, Math.abs(change) * typical / median);
				}
				if (moved < 1e-5) break;
			}
			// A sale that is off by more than a few percent counts less, in proportion.
			for (int i = 0; i < n; i++) {
				double off = Math.abs(rest[i]) / Math.max(y[i], 0.25 * median);
				count[i] = rho[i] * Math.min(1, ROBUST / Math.max(off, 1e-9));
			}
		}
		// The usual scatter of prices around the fit, in coins at the item's typical price.
		double[] off = new double[n];
		for (int i = 0; i < n; i++) off[i] = Math.abs(rest[i]) * median / Math.max(y[i], 0.25 * median);
		Arrays.sort(off);
		return Math.max(0.01 * median, 1.4826 * off[n / 2]);
	}

	/**
	 * What a copy without upgrades goes for, read off the newest sales with the weights in hand: what
	 * is left of each price after the worth of its upgrades, and of those the middle one, newer sales
	 * counting more. It looks back a day if enough was sold in it, otherwise 3, 10 or 30 days.
	 *
	 * @return NaN with fewer than five sales
	 */
	public static double base(Model model, List<Map<String, Double>> features, double[] prices, long[] ends, long now) {
		int n = prices.length;
		if (n < 5) return Double.NaN;
		double[] rest = new double[n];
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) {
			double worth = 0;
			for (Map.Entry<String, Double> e : features.get(i).entrySet()) worth += model.worth(e.getKey(), e.getValue());
			rest[i] = prices[i] - worth;
			order[i] = i;
		}
		double span = 30;
		for (double days : new double[]{1, 3, 10}) {
			double fresh = 0;
			for (int i = 0; i < n; i++) fresh += Math.exp(-Math.max(0, now - ends[i]) / (days * DAY));
			if (fresh >= 15) {
				span = days;
				break;
			}
		}
		double[] weight = new double[n];
		double total = 0;
		for (int i = 0; i < n; i++) total += weight[i] = Math.exp(-Math.max(0, now - ends[i]) / (span * DAY));
		Arrays.sort(order, (x, y) -> Double.compare(rest[x], rest[y]));
		double seen = 0;
		for (int i : order) {
			seen += weight[i];
			if (seen >= total / 2) return rest[i];
		}
		return rest[order[n - 1]];
	}

	// ---------------------------------------------------------------------------------------------
	// The file

	public static Weights parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		Map<String, double[]> tiers = new HashMap<>();
		if (root.has("tiers")) {
			for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("tiers").entrySet()) {
				double[] t = new double[TIERS];
				Arrays.fill(t, Double.NaN);
				var arr = e.getValue().getAsJsonArray();
				for (int i = 0; i < Math.min(TIERS, arr.size()); i++) if (!arr.get(i).isJsonNull()) t[i] = arr.get(i).getAsDouble();
				tiers.put(e.getKey(), t);
			}
		}
		Map<String, Item> items = new HashMap<>();
		if (root.has("items")) {
			for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("items").entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();
				double[][] levels = null;
				if (o.has("lv")) {
					var arr = o.getAsJsonArray("lv");
					levels = new double[2][arr.size()];
					for (int i = 0; i < arr.size(); i++) {
						levels[0][i] = arr.get(i).getAsJsonArray().get(0).getAsDouble();
						levels[1][i] = arr.get(i).getAsJsonArray().get(1).getAsDouble();
					}
					if (arr.isEmpty()) levels = null;
				}
				items.put(e.getKey(), new Item(o.get("n").getAsInt(), o.has("p") ? o.get("p").getAsDouble() : 0,
						numbers(o, "c"), numbers(o, "w"), numbers(o, "f"), levels, o.has("b") ? o.get("b").getAsDouble() : Double.NaN));
			}
		}
		return new Weights(root.has("time") ? root.get("time").getAsLong() : 0, root.has("sales") ? root.get("sales").getAsLong() : 0,
				tiers, items);
	}

	private static Map<String, Double> numbers(JsonObject o, String field) {
		if (!o.has(field)) return Map.of();
		Map<String, Double> out = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(field).entrySet()) out.put(e.getKey(), e.getValue().getAsDouble());
		return out;
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("v", 1);
		root.addProperty("time", time);
		root.addProperty("sales", sales);
		JsonObject t = new JsonObject();
		for (Map.Entry<String, double[]> e : new TreeMap<>(tiers).entrySet()) {
			var arr = new com.google.gson.JsonArray();
			for (double w : e.getValue()) {
				if (Double.isNaN(w)) arr.add(com.google.gson.JsonNull.INSTANCE);
				else arr.add(round(w));
			}
			t.add(e.getKey(), arr);
		}
		root.add("tiers", t);
		JsonObject all = new JsonObject();
		for (Map.Entry<String, Item> e : new TreeMap<>(items).entrySet()) {
			Item item = e.getValue();
			JsonObject o = new JsonObject();
			o.addProperty("n", item.n());
			o.addProperty("p", Math.round(item.price()));
			if (!Double.isNaN(item.base())) o.addProperty("b", Math.round(item.base()));
			put(o, "c", item.classes());
			put(o, "w", item.features());
			put(o, "f", item.flat());
			if (item.levels() != null) {
				var arr = new com.google.gson.JsonArray();
				for (int i = 0; i < item.levels()[0].length; i++) {
					var point = new com.google.gson.JsonArray();
					point.add((long) item.levels()[0][i]);
					point.add((long) item.levels()[1][i]);
					arr.add(point);
				}
				o.add("lv", arr);
			}
			all.add(e.getKey(), o);
		}
		root.add("items", all);
		return root.toString();
	}

	private static void put(JsonObject o, String field, Map<String, Double> values) {
		if (values.isEmpty()) return;
		JsonObject m = new JsonObject();
		for (Map.Entry<String, Double> e : new TreeMap<>(values).entrySet()) {
			double v = e.getValue();
			if (v == Math.rint(v)) m.addProperty(e.getKey(), (long) v);
			else m.addProperty(e.getKey(), v);
		}
		o.add(field, m);
	}
}
