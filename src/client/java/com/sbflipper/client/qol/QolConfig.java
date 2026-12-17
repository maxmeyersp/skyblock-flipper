package com.sbflipper.client.qol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Appearance settings, saved as config/sbflipper-qol.json (kept apart from the flipper's own settings). */
public final class QolConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sbflipper-qol.json");

	/** How dropped items look on the ground. */
	public ItemPhysics itemPhysics = ItemPhysics.VANILLA;
	/** Swing animation speed, 1 = normal, 0.25 = four times slower, 4 = four times faster. */
	public double swingSpeed = 1.0;
	/** Keep the normal swing speed even with Haste or Mining Fatigue (Hypixel's mining areas use both). */
	public boolean ignoreMiningEffects = false;

	private static QolConfig current;

	public static QolConfig get() {
		if (current == null) current = load();
		return current;
	}

	private static QolConfig load() {
		try {
			if (Files.exists(FILE)) {
				QolConfig c = GSON.fromJson(Files.readString(FILE), QolConfig.class);
				if (c != null) {
					if (c.itemPhysics == null) c.itemPhysics = ItemPhysics.VANILLA;
					c.swingSpeed = clampSwing(c.swingSpeed);
					return c;
				}
			}
		} catch (IOException | RuntimeException ignored) {
			// broken file: start from defaults
		}
		return new QolConfig();
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException ignored) {
			// not worth crashing over
		}
	}

	static double clampSwing(double v) {
		if (!(v > 0)) return 1.0;
		return Math.max(QolOptions.MIN_SWING, Math.min(QolOptions.MAX_SWING, v));
	}

	public enum ItemPhysics {
		/** Minecraft's normal bobbing and spinning. */
		VANILLA,
		/** No bobbing or spinning: items sit still on the ground. */
		STILL,
		/** Items tumble while falling and lie flat once they land. */
		PHYSICS
	}
}
