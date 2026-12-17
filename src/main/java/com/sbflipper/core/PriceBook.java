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
	 * What comparable copies of an item actually sold for (from the sales history service).
	 * Averages are NaN when there were no sales in that time.
	 */
	public record Sold(double weekAvg, double monthAvg, int weekCount, int monthCount) {
		/** One number for "what it sells for": mostly the last week, backed by the month. */
		public double price() {
			boolean week = weekCount >= 2 && weekAvg > 0;
			boolean month = monthCount >= 3 && monthAvg > 0;
			if (week && month) return 0.6 * weekAvg + 0.4 * monthAvg;
			if (week) return weekAvg;
			return month ? monthAvg : Double.NaN;
		}

		/** 0..1: how much to trust the average. Ten or more sales count as fully trusted. */
		public double confidence() {
			return Double.isNaN(price()) ? 0 : Math.min(1.0, monthCount / 10.0);
		}
	}

	/**
	 * The three price signals behind an auction item's value. Any of them can be NaN when unknown.
	 *
	 * @param similar    cheapest way to get a copy at least this good right now: the price of the closest
	 *                   BIN listing plus the cost of any upgrades that listing is missing
	 * @param matchPrice what that closest listing costs
	 * @param matchAdded how much was added to it for upgrades it is missing (0 = same or better upgrades)
	 * @param cap        cheapest listing with the same or better upgrades (the value never goes above this)
	 * @param networth   SkyCrypt-style estimate: cheapest BIN of the plain item plus every upgrade
	 * @param sold       sold averages of comparable copies, or null if not known (yet)
	 */
	public record Estimate(double similar, double matchPrice, double matchAdded, double cap, double networth, Sold sold) {}

	/**
	 * @param total     estimated value of the whole stack
	 * @param source    "Bazaar", "AH" or "NPC"
	 * @param base      price of the plain item (per stack) before upgrades
	 * @param bazaarBuy for Bazaar items: what it costs to buy the stack instantly, else NaN
	 * @param comparables how many other listings the price is based on (AH only)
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

	/**
	 * How an auction item's value is worked out:
	 * <ol>
	 *   <li><b>Closest listing.</b> Every BIN listing of the same item is compared upgrade by upgrade
	 *       (recombobulator, enchantments, stars, potato books, gems, scrolls, reforge, pet level ...).
	 *       For each one: its price plus the cost of the upgrades it is missing. The lowest result wins,
	 *       so a listing with the same upgrades beats a plain copy plus a pile of add-ons.</li>
	 *   <li><b>Sold prices.</b> The week and month average of what comparable copies really sold for.</li>
	 *   <li><b>Networth.</b> The SkyCrypt-style sum: cheapest plain copy plus every upgrade.</li>
	 * </ol>
	 * The value is 50% closest listing, up to 35% sold average (less if only a few sold) and 15% networth,
	 * and never above the cheapest listing that is at least as good, because that one sells first.
	 *
	 * @param excludeUuid an auction to ignore (so a listing isn't compared with itself)
	 * @param sold        sold averages if known, else null
	 * @param selfPrice   price this very item is listed at, to skip its own listing when its auction id
	 *                    isn't known (NaN if it isn't listed)
	 */
	public Valuation value(ItemInfo info, String excludeUuid, Sold sold, double selfPrice) {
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
		double extras = 0;
		for (double worth : mine.values()) extras += worth;

		// Compare with every other listing of this item.
		double base = Double.NaN, similar = Double.NaN, matchPrice = Double.NaN, matchAdded = 0, cap = Double.NaN;
		int n = 0;
		boolean skippedSelf = false;
		for (Auctions.Listing l : auctions.of(info.key())) {
			if (l.uuid().equals(excludeUuid)) continue;
			// Nobody pays more for a lower level pet, so only the same level or higher counts.
			if (info.isPet() && l.info().petLevel() < info.petLevel()) continue;
			Map<String, Double> theirs = featuresOf(l);
			double missing = 0;
			for (Map.Entry<String, Double> e : mine.entrySet()) {
				double gap = e.getValue() - theirs.getOrDefault(e.getKey(), 0.0);
				if (gap > 0) missing += gap;
			}
			if (!skippedSelf && !Double.isNaN(selfPrice) && Math.abs(l.price() - selfPrice * 1.0) < 0.5
					&& missing <= 0 && theirs.size() == mine.size()) {
				skippedSelf = true; // this is the item itself
				continue;
			}
			n++;
			if (Double.isNaN(base)) base = l.unitPrice(); // list is sorted cheapest first
			double cost = l.unitPrice() + missing;
			if (Double.isNaN(similar) || cost < similar) {
				similar = cost;
				matchPrice = l.unitPrice();
				matchAdded = missing;
			}
			if (missing <= l.unitPrice() * 0.01 && (Double.isNaN(cap) || l.unitPrice() < cap)) cap = l.unitPrice();
		}
		double networth = Double.isNaN(base) ? Double.NaN : base + extras;
		double soldPrice = sold == null ? Double.NaN : sold.price();

		double unit;
		if (!Double.isNaN(similar)) {
			double weightSold = Double.isNaN(soldPrice) ? 0 : 0.35 * sold.confidence();
			unit = (0.5 * similar + 0.15 * networth + weightSold * (weightSold > 0 ? soldPrice : 0)) / (0.65 + weightSold);
			if (!Double.isNaN(cap)) unit = Math.min(unit, cap);
		} else if (!Double.isNaN(soldPrice)) {
			unit = soldPrice; // nothing listed right now: go by what it sold for
		} else if (extras > 0) {
			unit = extras;
		} else {
			return npc > 0 ? new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of(), null) : null;
		}
		double total = unit * count;
		if (npc > total) return new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of(), null);
		lines.sort((a, b) -> Double.compare(b.coins(), a.coins()));
		if (count > 1) lines.replaceAll(line -> new Line(line.label(), line.coins() * count));
		Estimate est = new Estimate(similar * count, matchPrice * count, matchAdded * count, cap * count, networth * count, sold);
		return new Valuation(total, "AH", Double.isNaN(base) ? 0 : base * count, Double.NaN, n, lines, est);
	}

	private final Map<String, Map<String, Double>> featureCache = new ConcurrentHashMap<>();

	private Map<String, Double> featuresOf(Auctions.Listing l) {
		return featureCache.computeIfAbsent(l.uuid(), id -> features(l.info(), null));
	}

	/**
	 * Every priced upgrade on one copy of the item, as "upgrade -> what it adds in coins".
	 * Two items are compared by comparing these maps.
	 */
	private Map<String, Double> features(ItemInfo info, List<Line> lines) {
		if (info.parts().isEmpty() && info.reforge().isEmpty() && info.stars() <= 0) return Map.of();
		Map<String, Double> out = new HashMap<>();
		for (ItemInfo.Part part : info.parts()) {
			double unit = partPrice(part.priceId());
			if (Double.isNaN(unit) || unit <= 0) continue;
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
		if (stars > 0) {
			out.put("stars", stars);
			if (lines != null) lines.add(new Line(info.stars() + " stars", stars));
		}
		return out;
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
