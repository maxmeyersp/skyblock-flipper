package com.sbflipper.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything about one item that affects its price, read from its SkyBlock data.
 * The same reader is used for auctions from the API and for items you hover in-game.
 *
 * @param key      price key of the base item (e.g. HYPERION, PET_TIGER_LEGENDARY, ENCHANTMENT_SHARPNESS_7)
 * @param petLevel pet level, or 0 for non-pets
 * @param stars    dungeon / crimson stars
 * @param reforge  reforge name in lower case, or "" if none
 * @param parts    upgrades with a market price (enchants, potato books, gems, scrolls ...)
 * @param traits   differences that change the price but have no price tag of their own, such as
 *                 "shiny", a New Year Cake's year or what was paid for a Midas weapon
 */
public record ItemInfo(String key, int count, int petLevel, boolean recomb, int stars, String reforge, List<Part> parts,
		List<String> traits) {

	public ItemInfo(String key, int count, int petLevel, boolean recomb, int stars, String reforge, List<Part> parts) {
		this(key, count, petLevel, recomb, stars, reforge, parts, List.of());
	}

	/**
	 * One priced upgrade.
	 *
	 * @param priceId item whose price is used
	 * @param qty     how many of it
	 * @param factor  share of that price buyers usually pay for it once applied (1.0 = full price)
	 */
	public record Part(String label, String priceId, double qty, double factor) {}

	private static final Pattern PET_LEVEL = Pattern.compile("\\[Lvl (\\d+)]");
	private static final List<String> GEM_TYPES = List.of("JADE", "AMBER", "TOPAZ", "SAPPHIRE", "AMETHYST", "JASPER",
			"RUBY", "OPAL", "ONYX", "AQUAMARINE", "CITRINE", "PERIDOT");
	private static final String[] MASTER_STARS = {"FIRST_MASTER_STAR", "SECOND_MASTER_STAR", "THIRD_MASTER_STAR",
			"FOURTH_MASTER_STAR", "FIFTH_MASTER_STAR"};

	static String masterStar(int index) {
		return index >= 0 && index < MASTER_STARS.length ? MASTER_STARS[index] : null;
	}

	/** Groups copies that should cost about the same when hunting for flips. */
	public String flipKey() {
		StringBuilder b = new StringBuilder(key);
		if (recomb) b.append("+RECOMB");
		if (stars > 0) b.append('+').append(stars).append("STAR");
		return b.toString();
	}

	public boolean isPet() {
		return key.startsWith("PET_") && petLevel > 0;
	}

	/**
	 * @param extra       the item's SkyBlock data (ExtraAttributes in the API, custom data in-game)
	 * @param count       stack size
	 * @param displayName item name as shown, used for the pet level
	 * @return null if this is not a SkyBlock item
	 */
	public static ItemInfo parse(Map<String, Object> extra, int count, String displayName) {
		if (extra == null || !(extra.get("id") instanceof String id) || id.isEmpty()) return null;
		List<Part> parts = new ArrayList<>();
		List<String> traits = new ArrayList<>();
		String key = id;
		int petLevel = 0;

		Map<String, Object> enchants = Nbt.compound(extra.get("enchantments"));
		if (id.equals("PET")) {
			key = null;
			if (extra.get("petInfo") instanceof String petJson) {
				try {
					JsonObject pet = JsonParser.parseString(petJson).getAsJsonObject();
					key = "PET_" + pet.get("type").getAsString() + "_" + pet.get("tier").getAsString();
					if (pet.has("heldItem") && pet.get("heldItem").isJsonPrimitive()) {
						String held = pet.get("heldItem").getAsString();
						parts.add(new Part("Pet item: " + pretty(held), held, 1, 1.0));
					}
					if (pet.has("skin") && pet.get("skin").isJsonPrimitive()) {
						String skin = pet.get("skin").getAsString();
						parts.add(new Part("Skin: " + pretty(skin), "PET_SKIN_" + skin, 1, 0.8));
					}
					if (pet.has("candyUsed") && pet.get("candyUsed").isJsonPrimitive() && pet.get("candyUsed").getAsInt() > 0) {
						traits.add("candied");
					}
				} catch (RuntimeException e) {
					key = null;
				}
			}
			if (key == null) return null;
			Matcher m = PET_LEVEL.matcher(displayName == null ? "" : displayName);
			petLevel = m.find() ? Integer.parseInt(m.group(1)) : 1;
		} else if (id.equals("ENCHANTED_BOOK")) {
			if (enchants != null && enchants.size() == 1) {
				var e = enchants.entrySet().iterator().next();
				key = enchantId(e.getKey(), Nbt.intValue(e.getValue(), 0));
			} else if (enchants != null) {
				for (var e : enchants.entrySet()) {
					int lvl = Nbt.intValue(e.getValue(), 0);
					parts.add(new Part(pretty(e.getKey()) + " " + lvl, enchantId(e.getKey(), lvl), 1, 0.9));
				}
			}
		} else if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
			Map<String, Object> runes = Nbt.compound(extra.get("runes"));
			if (runes != null && runes.size() == 1) {
				var e = runes.entrySet().iterator().next();
				key = e.getKey().toUpperCase(Locale.ROOT) + "_RUNE_" + Nbt.intValue(e.getValue(), 0);
			}
		} else {
			if (enchants != null) {
				for (var e : enchants.entrySet()) {
					int lvl = Nbt.intValue(e.getValue(), 0);
					parts.add(new Part(pretty(e.getKey()) + " " + lvl, enchantId(e.getKey(), lvl), 1, 0.85));
				}
			}
			Map<String, Object> runes = Nbt.compound(extra.get("runes"));
			if (runes != null) {
				for (var e : runes.entrySet()) {
					int lvl = Nbt.intValue(e.getValue(), 0);
					parts.add(new Part(pretty(e.getKey()) + " Rune " + lvl,
							e.getKey().toUpperCase(Locale.ROOT) + "_RUNE_" + lvl, 1, 0.6));
				}
			}
		}

		boolean recomb = Nbt.intValue(extra.get("rarity_upgrades"), 0) > 0;
		if (recomb) parts.add(new Part("Recombobulator", "RECOMBOBULATOR_3000", 1, 0.8));

		int potato = Nbt.intValue(extra.get("hot_potato_count"), 0);
		if (potato > 0) {
			parts.add(new Part("Hot Potato Books", "HOT_POTATO_BOOK", Math.min(potato, 10), 1.0));
			if (potato > 10) parts.add(new Part("Fuming Potato Books", "FUMING_POTATO_BOOK", potato - 10, 0.6));
		}

		counted(parts, extra, "art_of_war_count", "Art of War", "THE_ART_OF_WAR", 0.6);
		counted(parts, extra, "artOfPeaceApplied", "Art of Peace", "THE_ART_OF_PEACE", 0.8);
		counted(parts, extra, "wood_singularity_count", "Wood Singularity", "WOOD_SINGULARITY", 0.5);
		counted(parts, extra, "farming_for_dummies_count", "Farming for Dummies", "FARMING_FOR_DUMMIES", 0.5);
		counted(parts, extra, "tuned_transmission", "Transmission Tuners", "TRANSMISSION_TUNER", 0.7);
		counted(parts, extra, "mana_disintegrator_count", "Mana Disintegrators", "MANA_DISINTEGRATOR", 0.8);
		counted(parts, extra, "polarvoid", "Polarvoid Books", "POLARVOID_BOOK", 1.0);
		counted(parts, extra, "jalapeno_count", "Jalapeno Book", "JALAPENO_BOOK", 0.8);
		if (Nbt.intValue(extra.get("ethermerge"), 0) > 0) {
			parts.add(new Part("Etherwarp Conduit", "ETHERWARP_CONDUIT", 1, 1.0));
			parts.add(new Part("Etherwarp Merger", "ETHERWARP_MERGER", 1, 1.0));
		}

		if (extra.get("ability_scroll") instanceof List<?> scrolls) {
			for (Object s : scrolls) {
				if (s instanceof String scroll) parts.add(new Part(pretty(scroll), scroll, 1, 1.0));
			}
		}
		itemRef(parts, extra, "power_ability_scroll", "Power scroll: ", 0.5);
		itemRef(parts, extra, "drill_part_upgrade_module", "Drill module: ", 1.0);
		itemRef(parts, extra, "drill_part_engine", "Drill engine: ", 1.0);
		itemRef(parts, extra, "drill_part_fuel_tank", "Drill tank: ", 1.0);
		itemRef(parts, extra, "dye_item", "Dye: ", 0.8);
		itemRef(parts, extra, "skin", "Skin: ", 0.8);
		if (extra.get("talisman_enrichment") instanceof String enrich) {
			parts.add(new Part("Enrichment", "TALISMAN_ENRICHMENT_" + enrich.toUpperCase(Locale.ROOT), 1, 0.5));
		}

		Map<String, Object> gems = Nbt.compound(extra.get("gems"));
		if (gems != null) {
			for (var e : gems.entrySet()) {
				String slot = e.getKey();
				if (slot.equals("unlocked_slots") || slot.endsWith("_gem")) continue;
				String quality = e.getValue() instanceof String q ? q
						: Nbt.compound(e.getValue()) != null && Nbt.compound(e.getValue()).get("quality") instanceof String q2 ? q2 : null;
				if (quality == null) continue;
				String type = slot.contains("_") ? slot.substring(0, slot.lastIndexOf('_')) : slot;
				if (!GEM_TYPES.contains(type)) {
					type = gems.get(slot + "_gem") instanceof String t ? t : null;
				}
				if (type == null) continue;
				String gemId = quality + "_" + type + "_GEM";
				parts.add(new Part(pretty(gemId), gemId, 1, 1.0));
			}
		}

		if (Nbt.intValue(extra.get("is_shiny"), 0) > 0) traits.add("shiny");
		if (extra.get("winning_bid") instanceof Number bid && bid.doubleValue() > 0) traits.add("paid " + paidBand(bid.doubleValue()));
		int cake = Nbt.intValue(extra.get("new_years_cake"), 0);
		if (cake > 0) traits.add("year " + cake);
		// A Crown of Avarice sells for more the more coins it has swallowed: a full one (1B) for about
		// twice an empty one.
		if (extra.get("collected_coins") instanceof Number coins && coins.doubleValue() >= 250e6) {
			traits.add(coins.doubleValue() >= 1e9 ? "1B coins collected" : "250M+ coins collected");
		}
		// Kill counters (Final Destination armor's eman_kills, Tarantula's spider_kills ...): the item gets
		// stronger with kills and sells for far more. A Final Destination chestplate goes for about 1.5M new,
		// 5M at 1k kills, 14M at 10k, 30M at 25k and 50M+ at 50k. Few bands, so each has enough sales.
		for (var e : extra.entrySet()) {
			if (!e.getKey().endsWith("_kills") || !(e.getValue() instanceof Number n)) continue;
			String band = killBand(n.doubleValue());
			if (band != null) traits.add(e.getKey().substring(0, e.getKey().length() - 6).replace('_', ' ') + " kills " + band);
		}
		// Unlocked gemstone slots (in the game a list inside "gems", from Coflnet a comma list at the top).
		int unlocked = unlockedSlots(gems != null ? gems.get("unlocked_slots") : null);
		if (unlocked == 0) unlocked = unlockedSlots(extra.get("unlocked_slots"));
		if (unlocked > 0) traits.add(unlocked + (unlocked == 1 ? " gem slot unlocked" : " gem slots unlocked"));
		if (extra.get("party_hat_color") instanceof String color) traits.add("hat " + color);
		if (extra.get("party_hat_emoji") instanceof String emoji) traits.add("emoji " + emoji);

		int stars = Math.max(Nbt.intValue(extra.get("upgrade_level"), 0), Nbt.intValue(extra.get("dungeon_item_level"), 0));
		String reforge = extra.get("modifier") instanceof String m ? m.toLowerCase(Locale.ROOT) : "";
		return new ItemInfo(key, Math.max(1, count), petLevel, recomb, stars, reforge, List.copyOf(parts), List.copyOf(traits));
	}

	private static String killBand(double kills) {
		if (kills >= 50_000) return "50k+";
		if (kills >= 25_000) return "25k+";
		if (kills >= 10_000) return "10k+";
		if (kills >= 1_000) return "1k+";
		return null;
	}

	private static int unlockedSlots(Object o) {
		if (o instanceof List<?> list) return list.size();
		if (o instanceof String text && !text.isBlank()) return text.split(",").length;
		return 0;
	}

	/** Midas weapons are worth more the more was paid for them at the Dark Auction: group by rough amount. */
	private static String paidBand(double coins) {
		double[] steps = {10e6, 25e6, 50e6, 100e6, 250e6, 500e6, 1e9};
		for (double step : steps) if (coins < step) return "under " + Coins.format(step);
		return "1B or more";
	}

	private static void counted(List<Part> parts, Map<String, Object> extra, String field, String label, String id, double factor) {
		int n = Nbt.intValue(extra.get(field), 0);
		if (n > 0) parts.add(new Part(label, id, n, factor));
	}

	private static void itemRef(List<Part> parts, Map<String, Object> extra, String field, String label, double factor) {
		if (extra.get(field) instanceof String id && !id.isEmpty()) {
			String upper = id.toUpperCase(Locale.ROOT);
			parts.add(new Part(label + pretty(upper), upper, 1, factor));
		}
	}

	static String enchantId(String name, int level) {
		return "ENCHANTMENT_" + name.toUpperCase(Locale.ROOT) + "_" + level;
	}

	/** HOT_POTATO_BOOK -> Hot Potato Book */
	public static String pretty(String id) {
		StringBuilder b = new StringBuilder();
		for (String w : id.replace('_', ' ').toLowerCase(Locale.ROOT).split(" ")) {
			if (w.isEmpty()) continue;
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
		}
		return b.toString().trim();
	}
}
