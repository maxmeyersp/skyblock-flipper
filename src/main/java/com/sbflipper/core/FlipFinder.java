package com.sbflipper.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds BIN auctions priced below what the item is worth (see {@link PriceBook#value}).
 * Buying is always done by the player: this only lists candidates.
 */
public final class FlipFinder {
	/**
	 * @param value   estimated value of the item
	 * @param profit  coins kept after relisting at {@code value} and paying AH fees, minus the purchase price
	 * @param margin  profit divided by purchase price (0.25 = 25%)
	 */
	public record Flip(Auctions.Listing listing, double value, double profit, double margin, PriceBook.Valuation valuation) {}

	/**
	 * @param minProfit   smallest profit in coins
	 * @param budget      highest purchase price
	 * @param minValue    smallest item value
	 * @param minMargin   smallest profit as a share of the price (0.2 = 20%)
	 * @param minListings how many other copies must be listed for the price to be trusted
	 */
	public record Filters(double minProfit, double budget, double minValue, double minMargin, int minListings) {
		public static final Filters DEFAULT = new Filters(100_000, Double.MAX_VALUE, 0, 0, 3);
	}

	private FlipFinder() {}

	/** Checks one listing. Returns null if it is not a flip under these filters. */
	public static Flip evaluate(Auctions.Listing l, PriceBook book, Filters f) {
		return evaluate(l, book, f, null);
	}

	/**
	 * @param history sales already in memory are used to sharpen the value (may be null)
	 */
	public static Flip evaluate(Auctions.Listing l, PriceBook book, Filters f, SalesHistory history) {
		return evaluateWith(l, book, f, history == null ? null : history.peekSales(l.info()));
	}

	/**
	 * @param sales recent sales of the item, or null if not known
	 */
	public static Flip evaluateWith(Auctions.Listing l, PriceBook book, Filters f, List<PriceBook.Sale> sales) {
		if (l.price() > f.budget()) return null;
		PriceBook.Valuation v = book.value(l.info(), l.uuid(), sales, Double.NaN);
		if (v == null || !v.source().equals("AH") || v.base() <= 0) return null;
		if (v.comparables() < f.minListings()) return null;
		if (v.total() < f.minValue()) return null;
		double profit = Fees.netFromBin(v.total()) - l.price();
		if (profit < f.minProfit()) return null;
		double margin = profit / l.price();
		if (margin < f.minMargin()) return null;
		return new Flip(l, v.total(), profit, margin, v);
	}

	public static List<Flip> find(PriceBook book, Filters f) {
		return find(book, f, null);
	}

	public static List<Flip> find(PriceBook book, Filters f, SalesHistory history) {
		List<Flip> flips = new ArrayList<>();
		for (Auctions.Listing l : book.auctions().all()) {
			Flip flip = evaluate(l, book, f, history);
			if (flip != null) flips.add(flip);
		}
		flips.sort(Comparator.comparingDouble(Flip::profit).reversed());
		return flips;
	}
}
