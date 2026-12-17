package com.sbflipper.client.qol;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.util.List;

/** The rows this package adds to the QoL section of the menu. */
public final class QolOptions {
	static final double MIN_SWING = 0.25;
	static final double MAX_SWING = 4.0;
	private static final int MIN_FOV = 30;
	private static final int MAX_FOV = 110;

	private QolOptions() {}

	public static List<QolOption> options() {
		QolConfig c = QolConfig.get();
		return List.of(
				new QolOption.Choice("Item physics",
						"How dropped items look. Normal: Minecraft's bobbing and spinning. Still: items sit still on the ground. "
								+ "Physics: items tumble while falling and lie flat once they land.",
						List.of("Normal", "Still", "Physics"),
						() -> c.itemPhysics.ordinal(),
						i -> c.itemPhysics = QolConfig.ItemPhysics.values()[Math.max(0, Math.min(2, i))]),
				new QolOption.Slider("Swing speed",
						"How fast your arm swings when you hit or mine. Only changes the animation, never how fast you actually attack or mine.",
						() -> swingToPos(c.swingSpeed),
						pos -> c.swingSpeed = posToSwing(pos),
						pos -> swingText(posToSwing(pos))),
				new QolOption.Toggle("Ignore Haste/Fatigue swing",
						"Keep your chosen swing speed even with Haste or Mining Fatigue (used in Hypixel's mines), instead of the slow or fast swing they cause.",
						() -> c.ignoreMiningEffects,
						v -> c.ignoreMiningEffects = v),
				new QolOption.Slider("FOV",
						"Field of view, the same setting as in Minecraft's options (30 to 110, normal is 70).",
						() -> (fov() - MIN_FOV) / (double) (MAX_FOV - MIN_FOV),
						pos -> setFov(posToFov(pos)),
						pos -> fovText(posToFov(pos))));
	}

	/** Saves everything. Called when the menu closes. */
	public static void save() {
		QolConfig.get().save();
		Options o = options0();
		if (o != null) o.save();
	}

	// Swing speed uses a doubling scale so normal (1x) sits in the middle of the slider: 0.25x .. 1x .. 4x.
	static double posToSwing(double pos) {
		pos = Math.max(0, Math.min(1, pos));
		double v = Math.pow(2, pos * 4 - 2);
		// snap to the nearest 0.05 so the label reads cleanly, and make the middle exactly 1x
		v = Math.round(v * 20) / 20.0;
		return Math.max(MIN_SWING, Math.min(MAX_SWING, v));
	}

	static double swingToPos(double speed) {
		speed = QolConfig.clampSwing(speed);
		return (Math.log(speed) / Math.log(2) + 2) / 4;
	}

	static String swingText(double speed) {
		if (speed == 1.0) return "Normal";
		String n = speed == Math.floor(speed) ? String.valueOf((int) speed) : String.valueOf(speed);
		return n + "x";
	}

	static int posToFov(double pos) {
		pos = Math.max(0, Math.min(1, pos));
		return (int) Math.round(MIN_FOV + pos * (MAX_FOV - MIN_FOV));
	}

	static String fovText(int fov) {
		if (fov == 70) return "70 (Normal)";
		if (fov == MAX_FOV) return MAX_FOV + " (Quake Pro)";
		return String.valueOf(fov);
	}

	private static Options options0() {
		Minecraft mc = Minecraft.getInstance();
		return mc == null ? null : mc.options;
	}

	private static int fov() {
		Options o = options0();
		return o == null ? 70 : o.fov().get();
	}

	private static void setFov(int v) {
		Options o = options0();
		if (o != null && o.fov().get() != v) o.fov().set(v);
	}
}
