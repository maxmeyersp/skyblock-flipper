package com.sbflipper.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** User settings, saved as config/sbflipper.json. */
public final class Settings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Most you want to spend on one flip or craft (0 = no limit). */
	public double flipBudget = 0;
	/** Smallest profit worth showing for an auction flip. */
	public double flipMinProfit = 100_000;
	/** Smallest profit worth showing for a craft. */
	public double craftMinProfit = 10_000;
	/** How many lines each command prints. */
	public int resultCount = 10;
	/** Tell me in chat when a new version is out. */
	public boolean checkForUpdates = true;

	private transient Path file;

	public static Settings load(Path file) {
		Settings s = null;
		try {
			if (Files.exists(file)) s = GSON.fromJson(Files.readString(file), Settings.class);
		} catch (IOException | RuntimeException ignored) {
		}
		if (s == null) s = new Settings();
		s.file = file;
		return s;
	}

	public void save() {
		if (file == null) return;
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(this));
		} catch (IOException ignored) {
		}
	}

	public FlipFinder.Filters flipFilters() {
		return new FlipFinder.Filters(flipMinProfit, flipBudget <= 0 ? Double.MAX_VALUE : flipBudget, 5);
	}

	public CraftFinder.Filters craftFilters() {
		return new CraftFinder.Filters(craftMinProfit, flipBudget <= 0 ? Double.MAX_VALUE : flipBudget, 20_000_000, 3);
	}
}
