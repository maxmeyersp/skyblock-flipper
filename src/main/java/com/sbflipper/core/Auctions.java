package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Active Buy It Now auctions from https://api.hypixel.net/v2/skyblock/auctions (no API key needed). */
public final class Auctions {
	/** One BIN listing. {@code unitPrice} is the price divided by stack size. */
	public record Listing(String uuid, String name, String tier, String priceKey, String flipKey,
						  double price, int count, double unitPrice) {}

	/** One page of results plus how many pages there are. */
	public record Page(int totalPages, List<Listing> listings) {}

	private final List<Listing> listings;
	private final Map<String, List<Listing>> byPriceKey = new HashMap<>();

	public Auctions(List<Listing> listings) {
		this.listings = listings;
		for (Listing l : listings) byPriceKey.computeIfAbsent(l.priceKey(), k -> new ArrayList<>()).add(l);
		for (List<Listing> group : byPriceKey.values()) group.sort(Comparator.comparingDouble(Listing::unitPrice));
	}

	public List<Listing> all() {
		return listings;
	}

	/** Cheapest BIN price per unit for an item, or NaN if none listed. */
	public double lowestBin(String priceKey) {
		List<Listing> group = byPriceKey.get(priceKey);
		return group == null || group.isEmpty() ? Double.NaN : group.get(0).unitPrice();
	}

	public int listingCount(String priceKey) {
		List<Listing> group = byPriceKey.get(priceKey);
		return group == null ? 0 : group.size();
	}

	public static Page parsePage(String json) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (!root.has("success") || !root.get("success").getAsBoolean()) {
			throw new IllegalStateException("Auctions API returned an error");
		}
		int totalPages = root.get("totalPages").getAsInt();
		List<Listing> out = new ArrayList<>();
		for (JsonElement el : root.getAsJsonArray("auctions")) {
			JsonObject a = el.getAsJsonObject();
			if (!a.has("bin") || !a.get("bin").getAsBoolean()) continue;
			if (a.has("claimed") && a.get("claimed").getAsBoolean()) continue;
			ItemKeys.AuctionItem item;
			try {
				item = ItemKeys.fromAuctionNbt(Nbt.readBase64Gzip(a.get("item_bytes").getAsString()));
			} catch (IOException | IllegalArgumentException e) {
				continue; // unreadable item, skip it
			}
			if (item == null) continue;
			double price = a.get("starting_bid").getAsDouble();
			out.add(new Listing(
					a.get("uuid").getAsString(),
					a.get("item_name").getAsString(),
					a.has("tier") ? a.get("tier").getAsString() : "",
					item.priceKey(), item.flipKey(), price, item.count(), price / item.count()));
		}
		return new Page(totalPages, out);
	}
}
