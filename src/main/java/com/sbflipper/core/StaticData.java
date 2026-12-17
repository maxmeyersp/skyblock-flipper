package com.sbflipper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Slow-changing game data: NPC sell prices and star costs (from Hypixel's item list),
 * reforge stones and recipes (from the NEU repo).
 */
public final class StaticData {
	/** One thing a star upgrade costs. */
	public record Cost(String priceId, double amount) {}

	public static final StaticData EMPTY = new StaticData(Map.of(), Map.of(), Map.of(), List.of());

	private final Map<String, Double> npcSell;
	private final Map<String, List<List<Cost>>> starCosts;
	private final Map<String, String> reforgeStones;
	private final List<Recipe> recipes;

	public StaticData(Map<String, Double> npcSell, Map<String, List<List<Cost>>> starCosts,
					  Map<String, String> reforgeStones, List<Recipe> recipes) {
		this.npcSell = npcSell;
		this.starCosts = starCosts;
		this.reforgeStones = reforgeStones;
		this.recipes = recipes;
	}

	/** NPC sell price for one item, or NaN if NPCs don't buy it. */
	public double npcSell(String id) {
		Double v = npcSell.get(id);
		return v == null ? Double.NaN : v;
	}

	public List<List<Cost>> starCosts(String id) {
		return starCosts.getOrDefault(id, List.of());
	}

	/** Reforge stone item for a reforge name such as "fabled", or null for blacksmith reforges. */
	public String reforgeStone(String modifier) {
		return reforgeStones.get(modifier);
	}

	public List<Recipe> recipes() {
		return recipes;
	}

	public int itemCount() {
		return npcSell.size();
	}

	/** Parses https://api.hypixel.net/v2/resources/skyblock/items together with NEU data. */
	public static StaticData parse(String hypixelItemsJson, NeuRepo.Data neu) {
		JsonObject root = JsonParser.parseString(hypixelItemsJson).getAsJsonObject();
		Map<String, Double> npc = new HashMap<>();
		Map<String, List<List<Cost>>> stars = new HashMap<>();
		for (JsonElement el : root.getAsJsonArray("items")) {
			JsonObject item = el.getAsJsonObject();
			if (!item.has("id")) continue;
			String id = item.get("id").getAsString();
			if (item.has("npc_sell_price")) {
				double p = item.get("npc_sell_price").getAsDouble();
				if (p > 0) npc.put(id, p);
			}
			if (item.has("upgrade_costs") && item.get("upgrade_costs").isJsonArray()) {
				List<List<Cost>> tiers = new ArrayList<>();
				for (JsonElement tier : item.getAsJsonArray("upgrade_costs")) {
					List<Cost> costs = new ArrayList<>();
					if (tier.isJsonArray()) {
						for (JsonElement c : tier.getAsJsonArray()) {
							JsonObject cost = c.getAsJsonObject();
							double amount = cost.has("amount") ? cost.get("amount").getAsDouble() : 0;
							if (cost.has("essence_type")) {
								costs.add(new Cost("ESSENCE_" + cost.get("essence_type").getAsString().toUpperCase(Locale.ROOT), amount));
							} else if (cost.has("item_id")) {
								costs.add(new Cost(cost.get("item_id").getAsString(), amount));
							}
						}
					}
					tiers.add(costs);
				}
				stars.put(id, tiers);
			}
		}
		return new StaticData(npc, stars, neu.reforgeStones(), neu.recipes());
	}

	/** Reads NEU's constants/reforgestones.json into reforge name -> stone id. */
	static Map<String, String> parseReforgeStones(JsonObject json) {
		Map<String, String> out = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : json.entrySet()) {
			if (!e.getValue().isJsonObject()) continue;
			JsonObject stone = e.getValue().getAsJsonObject();
			String id = e.getKey();
			out.put(id.toLowerCase(Locale.ROOT), id);
			if (stone.has("reforgeName")) {
				String name = stone.get("reforgeName").getAsString().toLowerCase(Locale.ROOT);
				out.put(name.replace(' ', '_'), id);
				out.put(name.replaceAll("[^a-z]", ""), id);
				out.put(name.replaceAll("[^a-z ]", "").replace(' ', '_'), id);
			}
		}
		return out;
	}

	static JsonArray emptyArray() {
		return new JsonArray();
	}
}
