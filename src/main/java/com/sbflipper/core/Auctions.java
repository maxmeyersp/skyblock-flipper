package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Active Buy It Now auctions from https://api.hypixel.net/v2/skyblock/auctions (no API key needed). */
public final class Auctions {
	/** One BIN listing. {@code unitPrice} is the price divided by stack size. */
	public record Listing(String uuid, String name, String tier, ItemInfo info, double price, double unitPrice, long start) {
		public String priceKey() {
			return info.key();
		}

		public String flipKey() {
			return info.flipKey();
		}

		public int count() {
			return info.count();
		}
	}

	/** One page of results. {@code nonBin} are the ids of normal (bidding) auctions on the page. */
	public record Page(int totalPages, long lastUpdated, List<Listing> listings, List<String> nonBin) {}

	public static final Auctions EMPTY = new Auctions(List.of());

	private final Map<String, Listing> byUuid = new HashMap<>();
	private final Map<String, List<Listing>> byPriceKey = new HashMap<>();

	public Auctions(Collection<Listing> listings) {
		for (Listing l : listings) {
			if (byUuid.put(l.uuid(), l) == null) byPriceKey.computeIfAbsent(l.priceKey(), k -> new ArrayList<>()).add(l);
		}
		for (List<Listing> group : byPriceKey.values()) group.sort(Comparator.comparingDouble(Listing::unitPrice));
	}

	public Collection<Listing> all() {
		return byUuid.values();
	}

	public int size() {
		return byUuid.size();
	}

	public Listing get(String uuid) {
		return byUuid.get(uuid);
	}

	/** Listings of one item, cheapest first. */
	public List<Listing> of(String priceKey) {
		return byPriceKey.getOrDefault(priceKey, List.of());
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

	/** A copy with some listings added and some removed (sold or expired). */
	public Auctions with(Collection<Listing> added, Set<String> removedUuids) {
		List<Listing> next = new ArrayList<>(byUuid.size() + added.size());
		for (Listing l : byUuid.values()) if (!removedUuids.contains(l.uuid())) next.add(l);
		next.addAll(added);
		return new Auctions(next);
	}

	public static Page parsePage(String json) {
		return parsePage(json, EMPTY);
	}

	/**
	 * Parses one API page. Listings already in {@code known} are reused instead of being decoded again,
	 * which makes repeat scans much cheaper.
	 */
	public static Page parsePage(String json, Auctions known) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		if (!root.has("success") || !root.get("success").getAsBoolean()) {
			throw new IllegalStateException("Auctions API returned an error");
		}
		int totalPages = root.get("totalPages").getAsInt();
		long lastUpdated = root.has("lastUpdated") ? root.get("lastUpdated").getAsLong() : 0;
		List<Listing> out = new ArrayList<>();
		List<String> nonBin = new ArrayList<>();
		for (JsonElement el : root.getAsJsonArray("auctions")) {
			JsonObject a = el.getAsJsonObject();
			String uuid = a.get("uuid").getAsString();
			if (!a.has("bin") || !a.get("bin").getAsBoolean()) {
				nonBin.add(uuid);
				continue;
			}
			if (a.has("claimed") && a.get("claimed").getAsBoolean()) continue;
			Listing old = known.get(uuid);
			if (old != null) {
				out.add(old);
				continue;
			}
			String name = a.get("item_name").getAsString();
			ItemInfo info;
			try {
				info = fromApiNbt(Nbt.readBase64Gzip(a.get("item_bytes").getAsString()), name);
			} catch (IOException | RuntimeException e) {
				continue; // unreadable item, skip it
			}
			if (info == null) continue;
			double price = a.get("starting_bid").getAsDouble();
			out.add(new Listing(uuid, name, a.has("tier") ? a.get("tier").getAsString() : "", info, price,
					price / info.count(), a.has("start") ? a.get("start").getAsLong() : 0));
		}
		return new Page(totalPages, lastUpdated, out, nonBin);
	}

	/** Reads the item from an auction's decoded {@code item_bytes}. */
	public static ItemInfo fromApiNbt(Map<String, Object> root, String displayName) {
		Object list = root.get("i");
		if (!(list instanceof List<?> items) || items.isEmpty()) return null;
		Map<String, Object> item = Nbt.compound(items.get(0));
		if (item == null) return null;
		int count = Math.max(1, Nbt.intValue(item.get("Count"), 1));
		return ItemInfo.parse(Nbt.compound(Nbt.path(item, "tag", "ExtraAttributes")), count, displayName);
	}
}
