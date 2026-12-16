package com.sbflipper.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.HashMap;
import java.util.Map;

/** Bazaar prices from https://api.hypixel.net/v2/skyblock/bazaar (no API key needed). */
public final class Bazaar {
	/**
	 * @param instaBuy price per unit to buy right now (cheapest sell offer)
	 * @param instaSell price per unit to sell right now (best buy order)
	 * @param instaSoldWeek units insta-sold in the last 7 days (how easily you can sell)
	 */
	public record Product(String id, double instaBuy, double instaSell, long instaSoldWeek, long instaBoughtWeek) {}

	private final Map<String, Product> products;

	public Bazaar(Map<String, Product> products) {
		this.products = products;
	}

	public Product get(String id) {
		return products.get(id);
	}

	public int size() {
		return products.size();
	}

	public static Bazaar parse(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (!root.has("success") || !root.get("success").getAsBoolean()) {
			throw new IllegalStateException("Bazaar API returned an error");
		}
		Map<String, Product> map = new HashMap<>();
		for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("products").entrySet()) {
			JsonObject p = e.getValue().getAsJsonObject();
			JsonObject quick = p.getAsJsonObject("quick_status");
			double instaBuy = topPrice(p.getAsJsonArray("buy_summary"));
			double instaSell = topPrice(p.getAsJsonArray("sell_summary"));
			long soldWeek = quick == null ? 0 : quick.get("sellMovingWeek").getAsLong();
			long boughtWeek = quick == null ? 0 : quick.get("buyMovingWeek").getAsLong();
			map.put(e.getKey(), new Product(e.getKey(), instaBuy, instaSell, soldWeek, boughtWeek));
		}
		return new Bazaar(map);
	}

	private static double topPrice(JsonArray summary) {
		if (summary == null || summary.isEmpty()) return Double.NaN;
		return summary.get(0).getAsJsonObject().get("pricePerUnit").getAsDouble();
	}
}
