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
	/** Smallest item value for an auction flip (0 = any). */
	public double flipMinValue = 0;
	/** Smallest profit for an auction flip, as a percentage of the price. */
	public double flipMinPercent = 10;
	/** How many other copies must be on the AH before a flip's price is trusted. */
	public int flipMinListings = 5;
	/** Live alerts only for items that sold at least this many times in the last 30 days (0 = any). */
	public int flipMinSold = 0;
	/** Only low-risk flips: priced below the value by at least the spread of similar sold prices. */
	public boolean flipSafeOnly = false;
	/** Smallest profit worth showing for a craft. */
	public double craftMinProfit = 10_000;
	/** How many lines each command prints. */
	public int resultCount = 10;
	/** Tell me in chat when a new version is out. */
	public boolean checkForUpdates = true;
	/** Show "Value:" in item descriptions. */
	public boolean showValues = true;
	/** Under the value: how many sold on the AH in the last 30 days (auction items only). */
	public boolean showSold = true;
	/** Under that: price change over the last (day, week, month) in percent (auction items only). */
	public boolean showVolatility = true;
	/** FPS boost: faster video settings. The old ones are kept in fpsBackup so they can be put back. */
	public boolean fpsBoost = false;
	public java.util.Map<String, String> fpsBackup = new java.util.HashMap<>();
	/** While browsing the auction house, mark listings priced below their value. */
	public boolean scanAuctions = true;
	/** Show the calculator box on inventory and menu screens. */
	public boolean calculator = true;
	/** Watch for new underpriced auctions and alert me. */
	public boolean liveFlips = false;
	/** Play a sound with each live flip alert. */
	public boolean liveSound = true;
	/** Minutes between full re-reads of the auction house (about 55 MB each). */
	public int fullScanMinutes = 15;
	/** Only download prices while connected to Hypixel. */
	public boolean onlyOnHypixel = true;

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
		return new FlipFinder.Filters(flipMinProfit, flipBudget <= 0 ? Double.MAX_VALUE : flipBudget,
				flipMinValue, flipMinPercent / 100.0, Math.max(1, flipMinListings), flipSafeOnly);
	}

	public CraftFinder.Filters craftFilters() {
		return new CraftFinder.Filters(craftMinProfit, flipBudget <= 0 ? Double.MAX_VALUE : flipBudget, 20_000_000, 3);
	}
}
