package com.sbflipper.core;

/**
 * Hypixel's selling fees, per the SkyBlock wiki (Auction House page, fees last changed in 2023).
 * If Hypixel changes them, this is the one place to update.
 */
public final class Fees {
	private Fees() {}

	/** Default Bazaar tax on what you sell (1.25%, lower with the Bazaar Flipper upgrade). */
	public static final double BAZAAR_TAX = 0.0125;

	/** Fee for creating a BIN listing at this price. */
	public static double binListingFee(double price) {
		if (price >= 100_000_000) return price * 0.025;
		if (price >= 10_000_000) return price * 0.02;
		return price * 0.01;
	}

	/** 1% tax when claiming coins from a sale above 1M, never taking you below 1M. */
	public static double claimTax(double price) {
		if (price <= 1_000_000) return 0;
		return Math.min(price * 0.01, price - 1_000_000);
	}

	/** Coins you actually keep after listing something as BIN at {@code price} and it sells. */
	public static double netFromBin(double price) {
		return price - binListingFee(price) - claimTax(price);
	}

	public static double netFromBazaarSell(double price) {
		return price * (1 - BAZAAR_TAX);
	}
}
