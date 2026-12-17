package com.sbflipper.client.qol;

/** Starts the appearance features. The work itself happens in the mixins under qol/mixin. */
public final class QolFeatures {
	private QolFeatures() {}

	public static void init() {
		QolConfig.get(); // read the config file now rather than during the first frame
	}

	/** Swing duration for the local player after the swing speed setting. */
	public static int adjustSwing(int duration, int base) {
		QolConfig c = QolConfig.get();
		int d = c.ignoreMiningEffects ? base : duration;
		if (c.swingSpeed == 1.0) return d;
		return Math.max(1, (int) Math.round(d / c.swingSpeed));
	}
}
