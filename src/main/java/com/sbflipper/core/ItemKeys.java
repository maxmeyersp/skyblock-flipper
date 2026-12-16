package com.sbflipper.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns items into the IDs used for prices.
 *
 * Bazaar products already have IDs (e.g. ENCHANTED_COAL, ENCHANTMENT_SHARPNESS_5).
 * Auction items carry their SkyBlock ID inside NBT; pets and books need a bit more
 * so that a Legendary pet is not compared with a Common one.
 */
public final class ItemKeys {
	private ItemKeys() {}

	static final String[] PET_TIERS = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

	/** Info read from one auctioned item. */
	public record AuctionItem(String priceKey, String flipKey, int count) {}

	/**
	 * Reads the item from an auction's decoded {@code item_bytes}.
	 * {@code priceKey} identifies the base item (used for craft pricing);
	 * {@code flipKey} also separates recombobulated and starred copies so flips compare like with like.
	 */
	public static AuctionItem fromAuctionNbt(Map<String, Object> root) {
		Object list = root.get("i");
		if (!(list instanceof List<?> items) || items.isEmpty()) return null;
		Map<String, Object> item = Nbt.compound(items.get(0));
		if (item == null) return null;
		int count = Math.max(1, Nbt.intValue(item.get("Count"), 1));
		Map<String, Object> extra = Nbt.compound(Nbt.path(item, "tag", "ExtraAttributes"));
		if (extra == null || !(extra.get("id") instanceof String id)) return null;

		String key = id;
		if (id.equals("PET") && extra.get("petInfo") instanceof String petJson) {
			key = petKey(petJson);
		} else if (id.equals("ENCHANTED_BOOK")) {
			Map<String, Object> enchants = Nbt.compound(extra.get("enchantments"));
			if (enchants != null && enchants.size() == 1) {
				var e = enchants.entrySet().iterator().next();
				key = "ENCHANTMENT_" + e.getKey().toUpperCase(Locale.ROOT) + "_" + Nbt.intValue(e.getValue(), 0);
			}
		} else if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
			Map<String, Object> runes = Nbt.compound(extra.get("runes"));
			if (runes != null && runes.size() == 1) {
				var e = runes.entrySet().iterator().next();
				key = e.getKey().toUpperCase(Locale.ROOT) + "_RUNE_" + Nbt.intValue(e.getValue(), 0);
			}
		}
		if (key == null) return null;

		StringBuilder flip = new StringBuilder(key);
		if (Nbt.intValue(extra.get("rarity_upgrades"), 0) > 0) flip.append("+RECOMB");
		int stars = Math.max(Nbt.intValue(extra.get("upgrade_level"), 0), Nbt.intValue(extra.get("dungeon_item_level"), 0));
		if (stars > 0) flip.append("+").append(stars).append("STAR");
		return new AuctionItem(key, flip.toString(), count);
	}

	static String petKey(String petJson) {
		try {
			JsonObject pet = JsonParser.parseString(petJson).getAsJsonObject();
			String type = pet.get("type").getAsString();
			String tier = pet.get("tier").getAsString();
			return "PET_" + type + "_" + tier;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/**
	 * Converts an ID from the NotEnoughUpdates item repo to our price key.
	 * NEU writes pets as {@code TYPE;tierIndex} and books as {@code ENCHANT;level}.
	 */
	public static String fromNeuId(String neuId, boolean isPet, boolean isBook) {
		int semi = neuId.indexOf(';');
		if (semi < 0) return neuId;
		String name = neuId.substring(0, semi);
		String suffix = neuId.substring(semi + 1);
		if (isPet) {
			try {
				int tier = Integer.parseInt(suffix);
				if (tier >= 0 && tier < PET_TIERS.length) return "PET_" + name + "_" + PET_TIERS[tier];
			} catch (NumberFormatException ignored) {
			}
		}
		if (isBook) return "ENCHANTMENT_" + name + "_" + suffix;
		return name + "_" + suffix; // e.g. runes: MUSIC_RUNE;3 -> MUSIC_RUNE_3

	}
}
