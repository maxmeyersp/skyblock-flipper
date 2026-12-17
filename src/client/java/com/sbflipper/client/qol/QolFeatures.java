package com.sbflipper.client.qol;

/** Starts the appearance features. The work itself happens in the mixins under qol/mixin. */
public final class QolFeatures {
	private QolFeatures() {}

	public static void init() {
		QolConfig.get(); // read the config file now rather than during the first frame
	}
}
