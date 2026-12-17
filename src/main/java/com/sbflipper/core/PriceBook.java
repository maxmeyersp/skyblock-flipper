package com.sbflipper.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * All current prices in one place, plus the logic that turns an item into an estimated value.
 * Immutable: a new one is built whenever fresh data arrives.
 */
public final class PriceBook {
	/** One line of the breakdown, e.g. "Recombobulator: 5.2M". */
	public record Line(String label, double coins) {}

	/**
	 * One auction that really sold (from the sales history service).
	 *
	 * @param id    the auction's id
	 * @param price what it sold for, per item
	 * @param end   when it sold (epoch milliseconds)
	 */
	public record Sale(String id, ItemInfo info, double price, long end) {}

	/**
	 * The two price signals behind an auction item's value. Prices are NaN when unknown.
	 *
	 * @param lbin        lowest BIN among the listings most similar to this item, adjusted for what still differs
	 * @param lbinListed  the price that listing is actually listed at
	 * @param lbinMatch   how similar that listing is, 0..1 (1 = same upgrades)
	 * @param lbinCount   how many listings are that similar
	 * @param sold        average sold price of the most similar copies sold in the last 30 days, adjusted the same way
	 * @param soldCount   how many sales that average is mostly made of
	 * @param soldMatch   how similar those sold copies are, 0..1
	 * @param soldTotal   how many recent sales of this item were looked at, or -1 if sales are not loaded (yet)
	 * @param cap         cheapest listing with the same or better upgrades (the value never goes above it)
	 * @param upgradeRate what share of their cost upgrades really fetch on this item (worked out from its
	 *                    sales), used only for the upgrades that differ from the copies found; NaN if unknown
	 */
	public record Estimate(double lbin, double lbinListed, double lbinMatch, int lbinCount, double sold, int soldCount,
			double soldMatch, int soldTotal, double cap, double upgradeRate) {}

	/**
	 * @param total     estimated value of the whole stack
	 * @param source    "Bazaar", "AH" or "NPC"
	 * @param base      cheapest listing of the item in any condition (per stack), 0 if none
	 * @param bazaarBuy for Bazaar items: what it costs to buy the stack instantly, else NaN
	 * @param comparables how many other listings of the item there are (AH only)
	 * @param lines     the item's priced upgrades, biggest first (used to judge similarity)
	 * @param estimate  for AH items: the signals the total was worked out from, else null
	 */
	public record Valuation(double total, String source, double base, double bazaarBuy, int comparables, List<Line> lines,
			Estimate estimate) {}

	private final Bazaar bazaar;
	private final Auctions auctions;
	private final StaticData data;

	public PriceBook(Bazaar bazaar, Auctions auctions, StaticData data) {
		this.bazaar = bazaar;
		this.auctions = auctions;
		this.data = data;
	}

	public Bazaar bazaar() {
		return bazaar;
	}

	public Auctions auctions() {
		return auctions;
	}

	public StaticData data() {
		return data;
	}

	/** Estimated value, or null if nothing is known about the item. */
	public Valuation value(ItemInfo info) {
		return value(info, null, null, Double.NaN);
	}

	public Valuation value(ItemInfo info, String excludeUuid) {
		return value(info, excludeUuid, null, Double.NaN);
	}

	private static final long DAY = 24 * 3_600_000L;
	/**
	 * How much the sold average counts against the lowest BIN when both are a perfect match. Sold prices
	 * are what buyers really paid; a BIN is only what a seller hopes for. Checked against about 1,300
	 * real sales: 2 gave the smallest errors without leaning on thin data.
	 */
	private static final double SOLD_WEIGHT = 2;

	/** A listing or sale being compared with the item. */
	private record Comparable(double price, double distance, double adjusted, long end) {}

	/**
	 * What the market pays on one particular item, learned from its recent sales.
	 *
	 * @param basis   what it was learned from (to know when to learn again)
	 * @param rate    share of their cost that upgrades fetch (0.6: 10M of upgrades adds about 6M); NaN if unknown
	 * @param premium upgrades and traits the market prices very differently from their cost on this item,
	 *                with the coins they add (or take off) on top
	 */
	private record Market(Object basis, double rate, Map<String, Double> premium) {
		double k() {
			return Double.isNaN(rate) ? 1 : rate;
		}

		/** What one upgrade adds to the price of this item. */
		double worth(String feature, double cost) {
			return k() * cost + premium.getOrDefault(feature, 0.0);
		}

		double total(Map<String, Double> features) {
			double sum = 0;
			for (Map.Entry<String, Double> e : features.entrySet()) sum += worth(e.getKey(), e.getValue());
			return sum;
		}

		/**
		 * How different two copies are: for every upgrade or trait that one has and the other lacks (or has
		 * less of), what it is worth on this item. A difference always counts for a little, even if it is
		 * cheap, so "the same" really means the same; a trait whose worth is unknown counts for a lot.
		 */
		double distance(Map<String, Double> a, Map<String, Double> b, double ref) {
			double d = 0;
			for (Map.Entry<String, Double> e : a.entrySet()) {
				Double other = b.get(e.getKey());
				if (other == null) d += Math.max(Math.abs(worth(e.getKey(), e.getValue())), floor(e.getKey(), ref));
				else d += Math.abs(k() * (e.getValue() - other));
			}
			for (Map.Entry<String, Double> e : b.entrySet()) {
				if (!a.containsKey(e.getKey())) d += Math.max(Math.abs(worth(e.getKey(), e.getValue())), floor(e.getKey(), ref));
			}
			return d;
		}

		private double floor(String feature, double ref) {
			return feature.startsWith("trait:") && !premium.containsKey(feature) ? 0.25 * ref : 0.002 * ref;
		}
	}

	/**
	 * How an auction item's value is worked out. It is the market price of copies like it, not the cost
	 * of crafting it:
	 * <ol>
	 *   <li>Every current BIN listing and every recent sale of the same item is compared with it, upgrade
	 *       by upgrade: recombobulator, each enchantment and its level, stars, potato books, gems, scrolls,
	 *       reforge, dye, skin, pet level, pet item, and traits such as shiny or a candied pet. How much a
	 *       difference matters is learned from the item's own sales (an Etherwarp on an Aspect of the Void
	 *       adds about 20M whatever its parts cost), so an expensive scroll counts for much more than a
	 *       cheap enchantment.</li>
	 *   <li><b>Sold:</b> the average sold price of the most similar copies, newer sales counting more and
	 *       odd prices left out.</li>
	 *   <li><b>Lowest BIN:</b> the cheapest of the most similar listings.</li>
	 *   <li>If the closest copies still differ a little, their price is corrected for just that difference.</li>
	 * </ol>
	 * The value is the two averaged, each weighted by how close its copies are (sold prices count a bit
	 * more than asking prices), and never above the cheapest listing that is at least as good, because
	 * that one sells first.
	 *
	 * @param excludeUuid an auction to ignore (so a listing isn't compared with itself)
	 * @param sales       recent sales of this item if known, else null
	 * @param selfPrice   price this very item is listed at, to skip its own listing when its auction id
	 *                    isn't known (NaN if it isn't listed)
	 */
	public Valuation value(ItemInfo info, String excludeUuid, List<Sale> sales, double selfPrice) {
		int count = info.count();
		double npc = data.npcSell(info.key()) * count;

		Bazaar.Product p = bazaar.get(info.key());
		if (p != null) {
			double sell = !Double.isNaN(p.instaSell()) ? p.instaSell() : p.instaBuy();
			if (!Double.isNaN(sell)) {
				if (npc > sell * count) return new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of(), null);
				double buy = Double.isNaN(p.instaBuy()) ? Double.NaN : p.instaBuy() * count;
				return new Valuation(sell * count, "Bazaar", sell * count, buy, 0, List.of(), null);
			}
		}

		List<Line> lines = new ArrayList<>();
		Map<String, Double> mine = features(info, lines);

		// The other listings of this item.
		List<Auctions.Listing> listings = new ArrayList<>();
		boolean skippedSelf = false;
		for (Auctions.Listing l : auctions.of(info.key())) {
			if (l.uuid().equals(excludeUuid)) continue;
			if (!skippedSelf && !Double.isNaN(selfPrice) && Math.abs(l.price() - selfPrice) < 0.5 && mine.equals(featuresOf(l))) {
				skippedSelf = true; // this is the item itself
				continue;
			}
			listings.add(l);
		}
		double base = listings.isEmpty() ? Double.NaN : listings.get(0).unitPrice(); // sorted cheapest first

		// Recent sales with sensible prices (gifts for 1 coin and the like are left out).
		long now = System.currentTimeMillis();
		List<Sale> sold = new ArrayList<>();
		if (sales != null) {
			double median = medianPrice(sales);
			for (Sale s : sales) {
				if (s.end() < now - 30 * DAY || s.price() <= 0) continue;
				if (s.price() < median * 0.1 || s.price() > median * 10) continue;
				sold.add(s);
			}
		}

		Market market = market(info.key(), sales, sold, listings);
		double mineTotal = market.total(mine);
		// "Typical price of a copy like this", the yardstick for how big a difference is.
		double ref = Math.max(1, (!Double.isNaN(base) ? base : sold.isEmpty() ? 0 : medianPrice(sold)) + Math.max(0, mineTotal));

		// Lowest BIN among the most similar listings.
		double lbin = Double.NaN, lbinListed = Double.NaN, lbinMatch = 0, cap = Double.NaN;
		int lbinCount = 0;
		if (!listings.isEmpty()) {
			List<Comparable> found = new ArrayList<>(listings.size());
			double nearest = Double.MAX_VALUE;
			for (Auctions.Listing l : listings) {
				Map<String, Double> theirs = featuresOf(l);
				double d = market.distance(mine, theirs, ref);
				found.add(new Comparable(l.unitPrice(), d, adjust(l.unitPrice(), mineTotal - market.total(theirs)), 0));
				nearest = Math.min(nearest, d);
				if ((Double.isNaN(cap) || l.unitPrice() < cap) && atLeastAsGood(theirs, mine)) cap = l.unitPrice();
			}
			// "Most similar": copies with the same upgrades if there are any, otherwise the closest ones
			// and anything nearly as close.
			double limit = nearest <= 0.005 * ref ? 0.005 * ref : nearest + 0.03 * ref;
			for (Comparable c : found) {
				if (c.distance() > limit) continue;
				lbinCount++;
				if (Double.isNaN(lbin) || c.adjusted() < lbin) {
					lbin = c.adjusted();
					lbinListed = c.price();
				}
			}
			lbinMatch = 1 - Math.min(1, nearest / ref);
		}

		// Average sold price of the most similar sold copies.
		double soldPrice = Double.NaN, soldMatch = 0;
		int soldCount = 0;
		if (!sold.isEmpty()) {
			List<Comparable> found = new ArrayList<>(sold.size());
			for (Sale s : sold) {
				Map<String, Double> theirs = featuresOf(s);
				double d = market.distance(mine, theirs, ref);
				found.add(new Comparable(s.price(), d, adjust(s.price(), mineTotal - market.total(theirs)), s.end()));
			}
			// The width of "similar": the three closest sales always count fully. If those have the same
			// upgrades as this item, less similar sales count for next to nothing.
			double[] distances = found.stream().mapToDouble(Comparable::distance).sorted().toArray();
			double width = Math.max(0.005 * ref, distances[Math.min(2, distances.length - 1)]);
			double[] weights = new double[found.size()];
			for (int i = 0; i < weights.length; i++) {
				Comparable c = found.get(i);
				double near = c.distance() / width;
				weights[i] = Math.exp(-(now - c.end()) / (10.0 * DAY)) / (1 + near * near * near * near);
			}
			double middle = weightedMedian(found, weights);
			double sum = 0, weight = 0, gap = 0;
			for (int i = 0; i < weights.length; i++) {
				Comparable c = found.get(i);
				if (Math.abs(c.adjusted() - middle) > 0.35 * middle) continue; // an odd price: leave it out
				sum += c.adjusted() * weights[i];
				gap += c.distance() * weights[i];
				weight += weights[i];
				if (c.distance() <= width) soldCount++;
			}
			if (weight > 0) {
				soldPrice = sum / weight;
				soldMatch = 1 - Math.min(1, gap / weight / ref);
			}
		}

		double unit;
		boolean haveSold = !Double.isNaN(soldPrice), haveBin = !Double.isNaN(lbin);
		if (haveSold && haveBin) {
			double ws = Math.max(0.05, SOLD_WEIGHT * soldMatch * Math.min(1, soldCount / 4.0)), wb = Math.max(0.05, lbinMatch);
			unit = (ws * soldPrice + wb * lbin) / (ws + wb);
		} else if (haveBin) {
			unit = lbin;
		} else if (haveSold) {
			unit = soldPrice; // nothing listed right now: go by what it sold for
		} else if (mineTotal > 0) {
			unit = mineTotal;
		} else {
			return npc > 0 ? new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of(), null) : null;
		}
		if (!Double.isNaN(cap)) unit = Math.min(unit, cap);
		double total = unit * count;
		if (npc > total) return new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of(), null);
		lines.sort((a, b) -> Double.compare(b.coins(), a.coins()));
		if (count > 1) lines.replaceAll(line -> new Line(line.label(), line.coins() * count));
		Estimate est = new Estimate(lbin * count, lbinListed * count, lbinMatch, lbinCount, soldPrice * count, soldCount, soldMatch,
				sales == null ? -1 : sold.size(), cap * count, market.rate());
		return new Valuation(total, "AH", Double.isNaN(base) ? 0 : base * count, Double.NaN, listings.size(), lines, est);
	}

	/** A comparable's price corrected for the upgrades that differ, never below 30% of what it really cost. */
	private static double adjust(double price, double difference) {
		return Math.max(price * 0.3, price + difference);
	}

	/**
	 * True if a listing has everything this item has: every upgrade (at least as much of it) and exactly
	 * the same traits. Then nobody would pay more for this item than for that listing.
	 */
	private static boolean atLeastAsGood(Map<String, Double> theirs, Map<String, Double> mine) {
		for (Map.Entry<String, Double> e : mine.entrySet()) {
			Double other = theirs.get(e.getKey());
			if (other == null || other < e.getValue() - 1e-6) return false;
		}
		for (String f : theirs.keySet()) if (f.startsWith("trait:") && !mine.containsKey(f)) return false;
		return true;
	}

	private static double medianPrice(List<Sale> sales) {
		if (sales.isEmpty()) return 0;
		double[] prices = sales.stream().mapToDouble(Sale::price).sorted().toArray();
		return prices[prices.length / 2];
	}

	private static double median(double[] values, int n) {
		if (n == 0) return 0;
		double[] copy = java.util.Arrays.copyOf(values, n);
		java.util.Arrays.sort(copy);
		return copy[n / 2];
	}

	private static double weightedMedian(List<Comparable> items, double[] weights) {
		Integer[] order = new Integer[items.size()];
		double totalWeight = 0;
		for (int i = 0; i < order.length; i++) {
			order[i] = i;
			totalWeight += weights[i];
		}
		java.util.Arrays.sort(order, (x, y) -> Double.compare(items.get(x).adjusted(), items.get(y).adjusted()));
		double seen = 0;
		for (int i : order) {
			seen += weights[i];
			if (seen >= totalWeight / 2) return items.get(i).adjusted();
		}
		return items.get(order[order.length - 1]).adjusted();
	}

	private final Map<String, Market> marketCache = new ConcurrentHashMap<>();

	/**
	 * Learns what the market pays on this item from its recent sales (or, without enough sales, the
	 * upgrade rate alone from its listings).
	 */
	private Market market(String key, List<Sale> salesBasis, List<Sale> sold, List<Auctions.Listing> listings) {
		boolean fromSales = salesBasis != null && sold.size() >= 8;
		Object basis = fromSales ? salesBasis : this;
		Market cached = marketCache.get(key);
		if (cached != null && cached.basis() == basis) return cached;
		Market market;
		if (fromSales) {
			market = learn(basis, sold.stream().map(this::featuresOf).toList(), sold.stream().mapToDouble(Sale::price).toArray());
		} else {
			List<double[]> points = new ArrayList<>();
			for (Auctions.Listing l : listings) points.add(new double[]{rawTotal(featuresOf(l)), l.unitPrice()});
			market = new Market(basis, slope(points), Map.of());
		}
		marketCache.put(key, market);
		return market;
	}

	private static double rawTotal(Map<String, Double> features) {
		double sum = 0;
		for (double v : features.values()) sum += v;
		return sum;
	}

	/**
	 * From sold copies (their upgrades and prices): first the overall rate upgrades sell at, then, one at
	 * a time, the upgrades or traits whose presence still shifts the price a lot beyond that. Each needs
	 * at least four sales with it and four without, and to move the price by 4% or more.
	 */
	static Market learn(Object basis, List<Map<String, Double>> features, double[] prices) {
		int n = prices.length;
		List<double[]> points = new ArrayList<>();
		for (int i = 0; i < n; i++) points.add(new double[]{rawTotal(features.get(i)), prices[i]});
		double rate = slope(points);
		double k = Double.isNaN(rate) ? 1 : rate;
		double[] rest = new double[n];
		for (int i = 0; i < n; i++) rest[i] = prices[i] - k * points.get(i)[0];
		double middle = median(prices, n);
		Map<String, Double> premium = new HashMap<>();
		if (n >= 12) {
			Map<String, Integer> seen = new HashMap<>();
			for (Map<String, Double> f : features) for (String id : f.keySet()) seen.merge(id, 1, Integer::sum);
			List<String> candidates = new ArrayList<>();
			for (Map.Entry<String, Integer> e : seen.entrySet()) if (e.getValue() >= 4 && n - e.getValue() >= 4) candidates.add(e.getKey());
			double[] with = new double[n], without = new double[n];
			for (int round = 0; round < 6 && !candidates.isEmpty(); round++) {
				String best = null;
				double bestEffect = 0;
				for (String id : candidates) {
					int a = 0, b = 0;
					for (int i = 0; i < n; i++) {
						if (features.get(i).containsKey(id)) with[a++] = rest[i];
						else without[b++] = rest[i];
					}
					double effect = median(with, a) - median(without, b);
					if (Math.abs(effect) > Math.abs(bestEffect)) {
						bestEffect = effect;
						best = id;
					}
				}
				if (best == null || Math.abs(bestEffect) < 0.04 * middle) break;
				premium.put(best, bestEffect);
				for (int i = 0; i < n; i++) if (features.get(i).containsKey(best)) rest[i] -= bestEffect;
				candidates.remove(best);
			}
		}
		return new Market(basis, rate, Map.copyOf(premium));
	}

	/** Least-squares slope of price against upgrade worth, kept between 0 and 1.3. */
	static double slope(List<double[]> points) {
		int n = points.size();
		if (n < 8) return Double.NaN;
		double[] prices = points.stream().mapToDouble(pt -> pt[1]).sorted().toArray();
		double median = prices[n / 2];
		double sx = 0, sy = 0;
		int used = 0;
		for (double[] pt : points) {
			if (pt[1] < median * 0.2 || pt[1] > median * 5) continue;
			sx += pt[0];
			sy += pt[1];
			used++;
		}
		if (used < 8) return Double.NaN;
		double mx = sx / used, my = sy / used, sxx = 0, sxy = 0;
		for (double[] pt : points) {
			if (pt[1] < median * 0.2 || pt[1] > median * 5) continue;
			sxx += (pt[0] - mx) * (pt[0] - mx);
			sxy += (pt[0] - mx) * (pt[1] - my);
		}
		// All copies have about the same upgrades: nothing to learn.
		if (Math.sqrt(sxx / used) < 0.03 * median) return Double.NaN;
		return Math.max(0, Math.min(1.3, sxy / sxx));
	}

	private final Map<String, Map<String, Double>> featureCache = new ConcurrentHashMap<>();
	private final Map<String, Double> petLevelCache = new ConcurrentHashMap<>();

	private Map<String, Double> featuresOf(Auctions.Listing l) {
		return featureCache.computeIfAbsent(l.uuid(), id -> features(l.info(), null));
	}

	private Map<String, Double> featuresOf(Sale s) {
		return featureCache.computeIfAbsent("sale:" + s.id(), id -> features(s.info(), null));
	}

	/**
	 * Everything on one copy of the item that can change its price, as "upgrade -> what it costs in coins".
	 * Upgrades with no known price and traits (shiny, candied ...) are in the map with 0, so that two copies
	 * still count as different when one has them and the other doesn't.
	 */
	private Map<String, Double> features(ItemInfo info, List<Line> lines) {
		if (info.parts().isEmpty() && info.reforge().isEmpty() && info.stars() <= 0 && !info.isPet() && info.traits().isEmpty()) {
			return Map.of();
		}
		Map<String, Double> out = new HashMap<>();
		for (ItemInfo.Part part : info.parts()) {
			double unit = partPrice(part.priceId());
			if (Double.isNaN(unit) || unit <= 0) {
				out.putIfAbsent(part.priceId(), 0.0);
				continue;
			}
			double worth = unit * part.qty() * part.factor();
			out.merge(part.priceId(), worth, Double::sum);
			if (lines != null) lines.add(new Line(part.qty() > 1 ? part.label() + " x" + (int) part.qty() : part.label(), worth));
		}
		if (!info.reforge().isEmpty()) {
			String stone = data.reforgeStone(info.reforge());
			double unit = stone == null ? Double.NaN : partPrice(stone);
			if (!Double.isNaN(unit) && unit > 0) {
				out.merge("reforge:" + info.reforge(), unit, Double::sum);
				if (lines != null) lines.add(new Line("Reforge: " + ItemInfo.pretty(info.reforge()), unit));
			}
		}
		double stars = starValue(info);
		if (info.stars() > 0) {
			out.put("stars", stars);
			if (stars > 0 && lines != null) lines.add(new Line(info.stars() + " stars", stars));
		}
		if (info.isPet()) out.put("pet level", petLevelWorth(info.key(), info.petLevel()));
		for (String trait : info.traits()) out.put("trait:" + trait, 0.0);
		return out;
	}

	/**
	 * What a pet's level is worth: the cheapest listing of that pet at this level or higher
	 * (nobody pays more for a lower level). 0 if no such pet is listed.
	 */
	private double petLevelWorth(String key, int level) {
		return petLevelCache.computeIfAbsent(key + ":" + level, id -> {
			double best = 0;
			for (Auctions.Listing l : auctions.of(key)) {
				if (l.info().petLevel() >= level) return l.unitPrice(); // sorted cheapest first
				best = Math.max(best, l.unitPrice());
			}
			return best;
		});
	}

	/**
	 * What an upgrade item costs to get: Bazaar buy price, else the lowest BIN.
	 * AH-only upgrades (skins, dyes, drill parts) need at least three listings, because one or two
	 * listings are often priced at fantasy numbers.
	 */
	public double partPrice(String id) {
		Bazaar.Product p = bazaar.get(id);
		if (p != null) {
			if (!Double.isNaN(p.instaBuy())) return p.instaBuy();
			if (!Double.isNaN(p.instaSell())) return p.instaSell();
		}
		return auctions.listingCount(id) >= 3 ? auctions.lowestBin(id) : Double.NaN;
	}

	private double starValue(ItemInfo info) {
		if (info.stars() <= 0) return 0;
		List<List<StaticData.Cost>> tiers = data.starCosts(info.key());
		double total = 0;
		for (int i = 0; i < Math.min(info.stars(), tiers.size()); i++) {
			for (StaticData.Cost c : tiers.get(i)) {
				double unit = partPrice(c.priceId());
				if (!Double.isNaN(unit)) total += unit * c.amount() * 0.75; // essence is cheap to farm
			}
		}
		// Stars beyond the normal five on dungeon gear are master stars.
		if (tiers.size() == 5) {
			for (int i = 0; i < info.stars() - 5; i++) {
				String star = ItemInfo.masterStar(i);
				double unit = star == null ? Double.NaN : partPrice(star);
				if (!Double.isNaN(unit)) total += unit;
			}
		}
		return total;
	}
}
