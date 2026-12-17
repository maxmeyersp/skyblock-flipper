package com.sbflipper.core;

/**
 * A small calculator: + - * / ^ %, brackets, and coin suffixes (k, m, b, t).
 * "x" also means multiply, so "64x 2.5k" works. Examples: "5m*3", "(1.2b - 950m) / 4", "15% * 20m".
 */
public final class Calc {
	private final String s;
	private int pos;

	private Calc(String s) {
		this.s = s;
	}

	/** @throws IllegalArgumentException if the text is not a valid sum */
	public static double eval(String text) {
		Calc c = new Calc(text.replace(",", "").replace("_", "").replace(" ", "").toLowerCase(java.util.Locale.ROOT));
		if (c.s.isEmpty()) throw new IllegalArgumentException("empty");
		double v = c.expr();
		if (c.pos != c.s.length()) throw new IllegalArgumentException("Unexpected '" + c.s.charAt(c.pos) + "'");
		if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("Not a number");
		return v;
	}

	private double expr() {
		double v = term();
		while (pos < s.length()) {
			char ch = s.charAt(pos);
			if (ch == '+') { pos++; v += term(); }
			else if (ch == '-') { pos++; v -= term(); }
			else break;
		}
		return v;
	}

	private double term() {
		double v = power();
		while (pos < s.length()) {
			char ch = s.charAt(pos);
			if (ch == '*' || ch == 'x') { pos++; v *= power(); }
			else if (ch == '/') { pos++; v /= power(); }
			else break;
		}
		return v;
	}

	private double power() {
		double base = unary();
		if (pos < s.length() && s.charAt(pos) == '^') {
			pos++;
			return Math.pow(base, power());
		}
		return base;
	}

	private double unary() {
		if (pos < s.length() && s.charAt(pos) == '-') { pos++; return -unary(); }
		if (pos < s.length() && s.charAt(pos) == '+') { pos++; return unary(); }
		return atom();
	}

	private double atom() {
		if (pos >= s.length()) throw new IllegalArgumentException("Unfinished sum");
		double v;
		if (s.charAt(pos) == '(') {
			pos++;
			v = expr();
			if (pos >= s.length() || s.charAt(pos) != ')') throw new IllegalArgumentException("Missing )");
			pos++;
		} else {
			int start = pos;
			while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
			if (start == pos) throw new IllegalArgumentException("Unexpected '" + s.charAt(pos) + "'");
			try {
				v = Double.parseDouble(s.substring(start, pos));
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("Bad number");
			}
		}
		// suffixes can follow numbers or brackets: 2.5k, (3+4)m, 15%
		while (pos < s.length()) {
			char ch = s.charAt(pos);
			if (ch == 'k') v *= 1e3;
			else if (ch == 'm') v *= 1e6;
			else if (ch == 'b') v *= 1e9;
			else if (ch == 't') v *= 1e12;
			else if (ch == '%') v /= 100;
			else break;
			pos++;
		}
		return v;
	}

	/** "15M (15,000,000)" style result. */
	public static String describe(double v) {
		String full = Math.abs(v) < 1e15 && v == Math.rint(v)
				? String.format(java.util.Locale.US, "%,d", (long) v)
				: String.format(java.util.Locale.US, "%,.2f", v);
		return Math.abs(v) >= 1000 ? Coins.format(v) + " (" + full + ")" : full;
	}
}
