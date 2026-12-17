package com.sbflipper.core;

import java.util.Locale;

/** Formats and parses coin amounts the way SkyBlock players write them: 1.2k, 3.45M, 1B. */
public final class Coins {
	private Coins() {}

	public static String format(double coins) {
		double abs = Math.abs(coins);
		String sign = coins < 0 ? "-" : "";
		// thresholds sit just below the round number so 999,999 shows as 1M, not 1000k
		if (abs >= 999.5e9) return sign + trim(abs / 1e12) + "T";
		if (abs >= 999.5e6) return sign + trim(abs / 1e9) + "B";
		if (abs >= 999.5e3) return sign + trim(abs / 1e6) + "M";
		if (abs >= 999.5) return sign + trim(abs / 1e3) + "k";
		return sign + String.format(Locale.ROOT, "%.0f", abs);
	}

	private static String trim(double v) {
		String s = String.format(Locale.ROOT, v >= 100 ? "%.0f" : v >= 10 ? "%.1f" : "%.2f", v);
		if (s.contains(".")) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
		return s;
	}

	/** Parses "250k", "1.5m", "2b" or a plain number. Throws NumberFormatException on bad input. */
	public static double parse(String text) {
		String t = text.trim().toLowerCase(Locale.ROOT).replace(",", "").replace("_", "");
		double mult = 1;
		if (t.endsWith("k")) mult = 1e3;
		else if (t.endsWith("m")) mult = 1e6;
		else if (t.endsWith("b")) mult = 1e9;
		if (mult != 1) t = t.substring(0, t.length() - 1);
		double v = Double.parseDouble(t) * mult;
		if (v < 0 || Double.isNaN(v) || Double.isInfinite(v)) throw new NumberFormatException(text);
		return v;
	}
}
