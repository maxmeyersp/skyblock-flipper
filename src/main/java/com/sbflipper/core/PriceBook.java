package com.sbflipper.core;

import java.util.ArrayList;
import java.util.List;

/**
 * All current prices in one place, plus the logic that turns an item into an estimated value.
 * Immutable: a new one is built whenever fresh data arrives.
 */
public final class PriceBook {
	/** One line of the breakdown, e.g. "Recombobulator: 5.2M". */
	public record Line(String label, double coins) {}

	/**
	 * @param total     estimated value of the whole stack
	 * @param source    "Bazaar", "AH" or "NPC"
	 * @param base      price of the plain item (per stack) before upgrades
	 * @param bazaarBuy for Bazaar items: what it costs to buy the stack instantly, else NaN
	 * @param comparables how many other listings the base price is based on (AH only)
	 */
	public record Valuation(double total, String source, double base, double bazaarBuy, int comparables, List<Line> lines) {}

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
		return value(info, null);
	}

	/**
	 * @param excludeUuid an auction to ignore when looking up prices (so a listing isn't compared with itself)
	 */
	public Valuation value(ItemInfo info, String excludeUuid) {
		int count = info.count();
		double npc = data.npcSell(info.key()) * count;

		Bazaar.Product p = bazaar.get(info.key());
		if (p != null) {
			double sell = !Double.isNaN(p.instaSell()) ? p.instaSell() : p.instaBuy();
			if (!Double.isNaN(sell)) {
				if (npc > sell * count) return new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of());
				double buy = Double.isNaN(p.instaBuy()) ? Double.NaN : p.instaBuy() * count;
				return new Valuation(sell * count, "Bazaar", sell * count, buy, 0, List.of());
			}
		}

		int[] comparables = new int[1];
		double base = basePrice(info, excludeUuid, comparables) * count;
		List<Line> lines = new ArrayList<>();
		double extras = 0;
		for (ItemInfo.Part part : info.parts()) {
			double unit = partPrice(part.priceId());
			if (Double.isNaN(unit) || unit <= 0) continue;
			double worth = unit * part.qty() * part.factor();
			lines.add(new Line(part.qty() > 1 ? part.label() + " x" + (int) part.qty() : part.label(), worth));
			extras += worth;
		}
		if (!info.reforge().isEmpty()) {
			String stone = data.reforgeStone(info.reforge());
			double unit = stone == null ? Double.NaN : partPrice(stone);
			if (!Double.isNaN(unit) && unit > 0) {
				lines.add(new Line("Reforge: " + ItemInfo.pretty(info.reforge()), unit));
				extras += unit;
			}
		}
		double stars = starValue(info);
		if (stars > 0) {
			lines.add(new Line(info.stars() + " stars", stars));
			extras += stars;
		}
		extras *= count;

		if (Double.isNaN(base) && extras <= 0) {
			return npc > 0 ? new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of()) : null;
		}
		double total = (Double.isNaN(base) ? 0 : base) + extras;
		if (npc > total) return new Valuation(npc, "NPC", npc, Double.NaN, 0, List.of());
		lines.sort((a, b) -> Double.compare(b.coins(), a.coins()));
		return new Valuation(total, "AH", Double.isNaN(base) ? 0 : base, Double.NaN, comparables[0], lines);
	}

	/**
	 * Price of the plain item: the cheapest other BIN. For pets, the cheapest BIN of the same pet
	 * at this level or higher, since nobody pays more for a lower level.
	 */
	private double basePrice(ItemInfo info, String excludeUuid, int[] comparables) {
		double best = Double.NaN;
		int n = 0;
		for (Auctions.Listing l : auctions.of(info.key())) {
			if (l.uuid().equals(excludeUuid)) continue;
			if (info.isPet() && l.info().petLevel() < info.petLevel()) continue;
			if (n == 0) best = l.unitPrice(); // list is sorted cheapest first
			n++;
		}
		comparables[0] = n;
		return best;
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
