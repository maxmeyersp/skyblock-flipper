package com.sbflipper.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds BIN auctions priced below what the item is worth (see {@link PriceBook#value}).
 * Buying is always done by the player: this only lists candidates.
 *
 * <p>The profit is not simply "value minus price". Replayed on a week of real sales (FlipBacktestTest),
 * items bought below their value were resold for only part of the gap, and the bigger the gap the
 * smaller the part: about all of it at a 20% gap, 80% at 45%, two thirds at 100% and more. When the
 * value came from listings alone (the item's sales not loaded yet) the share was a bit smaller and more
 * of those flips lost money. So the value is first turned into a realistic resale price.
 *
 * <p>The risk of a flip comes from how far the price is below the value compared with how much the
 * sold prices of similar copies spread (their middle half). In the backtest 3% of low-risk flips lost
 * money, 11% of medium and 19% of high.
 */
public final class FlipFinder {
	/**
	 * @param value   estimated value of the item
	 * @param resale  what it will realistically resell for (see the class comment), at most {@code value}
	 * @param profit  coins kept after reselling at {@code resale} and paying AH fees, minus the purchase price
	 * @param margin  profit divided by purchase price (0.25 = 25%)
	 * @param checked true if the value was checked against what similar copies really sold for
	 */
	public record Flip(Auctions.Listing listing, double value, double profit, double margin, PriceBook.Valuation valuation,
			double resale, boolean checked, Risk risk) {}

	/** How likely a flip is to lose money. UNKNOWN: no sold prices of similar copies to judge by. */
	public enum Risk { LOW, MEDIUM, HIGH, UNKNOWN }

	/**
	 * @param minProfit   smallest profit in coins
	 * @param budget      highest purchase price
	 * @param minValue    smallest item value
	 * @param minMargin   smallest profit as a share of the price (0.2 = 20%)
	 * @param minListings how many other copies must be listed for the price to be trusted
	 * @param safeOnly    only low-risk flips
	 */
	public record Filters(double minProfit, double budget, double minValue, double minMargin, int minListings, boolean safeOnly) {
		public static final Filters DEFAULT = new Filters(100_000, Double.MAX_VALUE, 0, 0, 3);

		public Filters(double minProfit, double budget, double minValue, double minMargin, int minListings) {
			this(minProfit, budget, minValue, minMargin, minListings, false);
		}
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
	 * @param sales recent sales of the item, or null if not known (then the resale price is cautious)
	 */
	public static Flip evaluateWith(Auctions.Listing l, PriceBook book, Filters f, List<PriceBook.Sale> sales) {
		return evaluateWith(l, book, f, sales, System.currentTimeMillis());
	}

	/** As of a past moment {@code now} (for backtests). */
	public static Flip evaluateWith(Auctions.Listing l, PriceBook book, Filters f, List<PriceBook.Sale> sales, long now) {
		return check(l, book.value(l.info(), l.uuid(), sales, Double.NaN, now), l.price(), f, true);
	}

	/**
	 * The quick first look of the live flipper, before the item's sales are fetched: judged on the plain
	 * value, so that nothing is dropped only because its sales aren't loaded yet. Confirm with
	 * {@link #evaluateWith} once they are.
	 */
	public static Flip candidate(Auctions.Listing l, PriceBook book, Filters f, List<PriceBook.Sale> sales) {
		return candidate(l, book, f, sales, System.currentTimeMillis());
	}

	public static Flip candidate(Auctions.Listing l, PriceBook book, Filters f, List<PriceBook.Sale> sales, long now) {
		return check(l, book.value(l.info(), l.uuid(), sales, Double.NaN, now), l.price(), f, false);
	}

	/**
	 * Checks an item listed at {@code price} against an already worked-out value (the auction page
	 * highlights use this). Returns null if it is not a flip.
	 */
	public static Flip check(Auctions.Listing l, PriceBook.Valuation v, double price, Filters f) {
		return check(l, v, price, f, true);
	}

	private static Flip check(Auctions.Listing l, PriceBook.Valuation v, double price, Filters f, boolean realistic) {
		if (price <= 0 || price > f.budget()) return null;
		if (v == null || !v.source().equals("AH") || v.base() <= 0) return null;
		if (v.comparables() < f.minListings()) return null;
		if (v.total() < f.minValue()) return null;
		boolean checked = isChecked(v);
		double resale = realistic ? resale(v.total(), price, checked) : v.total();
		double profit = Fees.netFromBin(resale) - price;
		if (profit < f.minProfit()) return null;
		double margin = profit / price;
		if (margin < f.minMargin()) return null;
		Risk risk = risk(v, price);
		if (realistic && f.safeOnly() && risk != Risk.LOW) return null;
		return new Flip(l, v.total(), profit, margin, v, resale, checked, risk);
	}

	/** True if the value is backed by real sales of similar copies, not only by what is listed. */
	public static boolean isChecked(PriceBook.Valuation v) {
		PriceBook.Estimate e = v.estimate();
		return e != null && e.soldTotal() >= 0 && !Double.isNaN(e.sold());
	}

	/**
	 * What an item worth {@code value} and bought for {@code price} realistically resells for: the price
	 * plus the share of the gap that buyers really paid in the backtest.
	 */
	public static double resale(double value, double price, boolean checked) {
		if (!(value > price) || price <= 0) return value;
		double gap = (value - price) / price;
		double share = checked ? 0.62 + 0.55 * Math.exp(-gap / 0.35) : 0.62 + 0.38 * Math.exp(-gap / 0.4);
		return price + Math.min(1, share) * (value - price);
	}

	/** Low if the item is cheaper than its value by at least the spread of similar sold prices. */
	public static Risk risk(PriceBook.Valuation v, double price) {
		PriceBook.Estimate e = v.estimate();
		if (e == null || Double.isNaN(e.soldLow()) || Double.isNaN(e.soldHigh()) || !isChecked(v)) return Risk.UNKNOWN;
		double gap = v.total() - price, spread = Math.max(0, e.soldHigh() - e.soldLow());
		if (gap >= spread) return Risk.LOW;
		return gap >= spread / 2 ? Risk.MEDIUM : Risk.HIGH;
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
