package com.sbflipper.core;

/** Converts IDs from the NotEnoughUpdates item repo to our price keys. */
public final class ItemKeys {
	private ItemKeys() {}

	static final String[] PET_TIERS = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC"};

	/** NEU writes pets as {@code TYPE;tierIndex} and books as {@code ENCHANT;level}. */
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
