package com.sbflipper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads crafting and forge recipes from the community NotEnoughUpdates item repo
 * (github.com/NotEnoughUpdates/NotEnoughUpdates-REPO). Hypixel's own API has no recipes.
 */
public final class NeuRepo {
	public static final String ZIP_URL =
			"https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO/archive/refs/heads/master.zip";

	private NeuRepo() {}

	/** What we take from the repo. */
	public record Data(List<Recipe> recipes, Map<String, String> reforgeStones) {}

	/** Reads every items/*.json file (recipes) and the reforge stone list from the repo zip. */
	public static Data parseZip(InputStream zip) throws IOException {
		Map<String, JsonObject> items = new HashMap<>();
		Map<String, String> reforgeStones = new HashMap<>();
		try (ZipInputStream in = new ZipInputStream(zip)) {
			ZipEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				String name = entry.getName();
				if (!entry.isDirectory() && name.endsWith("/constants/reforgestones.json")) {
					try {
						JsonElement el = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
						if (el.isJsonObject()) reforgeStones = StaticData.parseReforgeStones(el.getAsJsonObject());
					} catch (RuntimeException ignored) {
					}
					continue;
				}
				if (entry.isDirectory() || !name.endsWith(".json") || !name.contains("/items/")) continue;
				try {
					JsonElement el = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
					if (el.isJsonObject()) {
						JsonObject o = el.getAsJsonObject();
						if (o.has("internalname")) items.put(o.get("internalname").getAsString(), o);
					}
				} catch (RuntimeException ignored) {
					// one broken file should not stop the rest
				}
			}
		}
		return new Data(fromItems(items), reforgeStones);
	}

	/** Builds recipes from NEU item JSON objects keyed by NEU internal name. */
	public static List<Recipe> fromItems(Map<String, JsonObject> items) {
		Map<String, String> keyOf = new HashMap<>();
		Map<String, String> nameOf = new HashMap<>();
		for (var e : items.entrySet()) {
			JsonObject o = e.getValue();
			String nbt = str(o, "nbttag");
			boolean pet = nbt.contains("petInfo");
			boolean book = str(o, "itemid").equals("minecraft:enchanted_book");
			keyOf.put(e.getKey(), ItemKeys.fromNeuId(e.getKey(), pet, book));
			nameOf.put(e.getKey(), stripColor(str(o, "displayname")).replace("[Lvl {LVL}] ", "").trim());
		}

		List<Recipe> out = new ArrayList<>();
		for (var e : items.entrySet()) {
			JsonObject o = e.getValue();
			String requirement = stripColor(str(o, "crafttext"));
			List<JsonObject> raw = new ArrayList<>();
			if (o.has("recipe") && o.get("recipe").isJsonObject()) {
				JsonObject r = o.getAsJsonObject("recipe").deepCopy();
				r.addProperty("type", "crafting");
				raw.add(r);
			}
			if (o.has("recipes") && o.get("recipes").isJsonArray()) {
				for (JsonElement r : o.getAsJsonArray("recipes")) if (r.isJsonObject()) raw.add(r.getAsJsonObject());
			}
			for (JsonObject r : raw) {
				String type = r.has("type") ? r.get("type").getAsString() : "crafting";
				String outNeu = r.has("overrideOutputId") ? r.get("overrideOutputId").getAsString() : e.getKey();
				int count = r.has("count") ? Math.max(1, r.get("count").getAsInt()) : 1;
				Map<String, Double> inputs = new LinkedHashMap<>();
				if (type.equals("crafting")) {
					for (String slot : new String[]{"A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3"}) {
						if (r.has(slot)) addInput(inputs, r.get(slot).getAsString(), keyOf);
					}
				} else if (type.equals("forge")) {
					JsonArray arr = r.getAsJsonArray("inputs");
					if (arr == null) continue;
					for (JsonElement in : arr) addInput(inputs, in.getAsString(), keyOf);
				} else {
					continue;
				}
				if (inputs.isEmpty()) continue;
				long duration = r.has("duration") ? r.get("duration").getAsLong() : 0;
				String outKey = keyOf.getOrDefault(outNeu, outNeu);
				String outName = nameOf.getOrDefault(outNeu, outNeu);
				out.add(new Recipe(outKey, outName, count, inputs, type.equals("forge"), duration, requirement));
			}
		}
		return out;
	}

	private static void addInput(Map<String, Double> inputs, String spec, Map<String, String> keyOf) {
		if (spec == null || spec.isBlank()) return;
		int colon = spec.lastIndexOf(':');
		String id = colon < 0 ? spec : spec.substring(0, colon);
		double amount = 1;
		if (colon >= 0) {
			try {
				amount = Double.parseDouble(spec.substring(colon + 1));
			} catch (NumberFormatException ignored) {
			}
		}
		String key = keyOf.getOrDefault(id, id);
		inputs.merge(key, amount, Double::sum);
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
	}

	static String stripColor(String s) {
		return s.replaceAll("§.", "");
	}
}
