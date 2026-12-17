package com.sbflipper.client.qol;

/** Real-time swing animation for your own arm, so any swing speed looks smooth. */
public final class SwingClock {
	private static final double TICK_MS = 50.0;
	private static long start = -1;
	private static double lengthMs;

	private SwingClock() {}

	/** Vanilla started or restarted a swing. Durations are in game ticks. */
	public static void swing(int durationWithEffects, int plainDuration) {
		QolConfig c = QolConfig.get();
		if (!active(c)) {
			start = -1;
			return;
		}
		// like vanilla: a click during the first half of a swing doesn't restart it
		if (start >= 0 && progress() > 0 && progress() < 0.5) return;
		int ticks = Math.max(1, c.ignoreMiningEffects ? plainDuration : durationWithEffects);
		lengthMs = ticks * TICK_MS / c.swingSpeed;
		start = System.nanoTime();
	}

	/** How far through the swing the arm is (0 to 1, 0 when not swinging), or -1 to let vanilla decide. */
	public static float progress() {
		if (!active(QolConfig.get())) return -1;
		if (start < 0) return 0;
		double t = (System.nanoTime() - start) / 1e6 / lengthMs;
		if (t >= 1) {
			start = -1;
			return 0;
		}
		return (float) t;
	}

	private static boolean active(QolConfig c) {
		return c.swingSpeed != 1.0 || c.ignoreMiningEffects;
	}
}
