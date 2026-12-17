package com.sbflipper.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
	// Real item_bytes captured from the Hypixel auctions API.
	static final String PET_BYTES = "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";
	static final String PLAIN_BYTES = "H4sIAAAAAAAA/01Uy46jRhStnplkunszUZQoys6RJivLMRiDYaRZYAw2NrZpY2zDplVA8TCPsqEwj10+ID+RTW+yzBf0h0VhokjJqm6dc+uee1VV5xGAB3AXPQIA7h7Bo4vTC85QRop78EMaZcjNoU8+EYwTEl2eC9IkCHwfNpeoRslzETdOgt34Uw5zBN6AN5F399sd+ErCZUa6cm8JDN6Ch0XkISWBQdGJ/NWJGHGZJNsqQ/k9eKN64OPYE1hacITBxGPoASNAfsALDDvgGddh6JGDOEe4A9/8K6vjS5lAgrwvDes5vqCcRKh4APcE1aTMUfHPNPfgwYiCDH5B3vwRN5dgZShrFFAJqaQC6t7STSJ1HB8Oi4BTY4JGFxyd1/HtKcbs6jBkMzGtKbJvZ1m8dK4rpW5llirwaa6TJj/ubzeW36XjZnUe07SzPOXxUJuNzqYjjVasU0+rXbI5TDczgs8TUiopH2V9mRk+Mfyqsc3ZnGaVurC0ubV2zIku2NN4nplRURvYhdHJmNmY351nsm/bhVjl/SZAUqi0UsP3z7nrrUOZmV8vZalXYc1FY7rF2+XNmugBdxgLuS/5phZQ8MaZ8nVqbg0n5yXKaCmjdMkMz7lNeJidbIoMvZuOzMJx1hU9N9hoaG4z3tvXqZ5oluppflUo5RYbjCatZirbP7smYqPwjI/SobiYtfrkMjgPTrLOqAtVqdQDs3ZQSMkePxTsEb02bx5E5UHWNyP0dB2N96PgsI6dwBJ1vpw33gaub6myG07qp/GQuW6NXCDq0my8M0ZeHJlYVkOR0sc6XEq7iXtiXYu7JZzV8ggeU6Y6zhfK7mCox1pLFjV/vfWJs+XT0iYjNK+luSLqYXdvon4s4FE+pssRDphxVTRw0e4zQ6I3Codol5ttluIxJwuLrXe5asWyu9iKmnPGBaXY5ZWv+JO+m9X2dczrE5j6w1Zk2dZoYyjFcHwLp3654Ry0aIwynmYXah9v24V2Y5o+4gwqpJ5ubbZC5JIfaajNfYVyFP5kr/Its8FNem7Zi89WvHtU+c/34KsDTEoE/kTNkrJPIeWdlonbqFy33xtUslXPl4maHRpHUjk17fiFyGmN8L9clsAjm1jMMrSzp9JJD5TG7BK02NFuat6sfRhtzuvaOq+pzVwdWW2SrI9qbbVKsmld1p65XWyy9tyiO76198vEatXK3lutNZKpLmbXo6eRPTPZ7V6k7bNIbaSl4J+oz93fewTvvai4JLB5AO80nKP7DnwPfnx9mYiui4oC501PxxXKP/VeX7g+39H9jlSizOsZIcy9oufnOO35URFGWdAlQZqifu7WSdqVAw9dgH2Csl+6kx3KH3EeF70qjBLUi7LefypTGPwEvnt9EV5fkp24k3uiJMmGsd1Z9+DdBqYIfNuRGswD1FM6td4UV0k3wAe5JjkUCckjpySos8PO3MAHTdzN5WdFNRbP0+1R62qUZYd/dLiJwLGCM/Bpjh+MBaFzMIaBg7HPdc/fd7mJQ70DDyRKUUFgeun86fdfB1sVdK759QymMEDgLQB/A7DqmpqOBQAA";

	@Test
	void readsPetFromAuctionNbt() throws Exception {
		ItemInfo item = Auctions.fromApiNbt(Nbt.readBase64Gzip(PET_BYTES), "[Lvl 42] Some Pet");
		assertNotNull(item);
		assertTrue(item.key().matches("PET_[A-Z_]+_(COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC)"), item.key());
		assertEquals(42, item.petLevel());
		assertTrue(item.isPet());
	}

	@Test
	void readsPlainItemFromAuctionNbt() throws Exception {
		ItemInfo item = Auctions.fromApiNbt(Nbt.readBase64Gzip(PLAIN_BYTES), "Thing");
		assertNotNull(item);
		assertEquals(1, item.count());
		assertTrue(item.key().matches("[A-Z0-9_]+"), item.key());
	}

	@Test
	void neuIdsMapToPriceKeys() {
		assertEquals("PET_AMMONITE_LEGENDARY", ItemKeys.fromNeuId("AMMONITE;4", true, false));
		assertEquals("ENCHANTMENT_AIMING_2", ItemKeys.fromNeuId("AIMING;2", false, true));
		assertEquals("MUSIC_RUNE_3", ItemKeys.fromNeuId("MUSIC_RUNE;3", false, false));
		assertEquals("ENCHANTED_COAL", ItemKeys.fromNeuId("ENCHANTED_COAL", false, false));
	}

	@Test
	void coinsFormatAndParse() {
		assertEquals("1.5M", Coins.format(1_500_000));
		assertEquals("250k", Coins.format(250_000));
		assertEquals("12.3k", Coins.format(12_345));
		assertEquals(2_000_000, Coins.parse("2m"));
		assertEquals(1_500_000_000, Coins.parse("1.5B"));
		assertEquals(500_000, Coins.parse("500k"));
		assertThrows(NumberFormatException.class, () -> Coins.parse("lots"));
	}

	@Test
	void fees() {
		assertEquals(5_000_000 - 50_000 - 50_000, Fees.netFromBin(5_000_000), 0.001);
		assertEquals(500_000 - 5_000, Fees.netFromBin(500_000), 0.001);
		// claim tax never takes you below 1M
		assertEquals(1_005_000 - 10_050 - 5_000, Fees.netFromBin(1_005_000), 0.001);
		assertEquals(200_000_000 - 5_000_000 - 2_000_000, Fees.netFromBin(200_000_000), 0.001);
	}

	@Test
	void parsesNeuRecipesAndPricesACraft() {
		JsonObject coal = JsonParser.parseString("""
				{"internalname":"ENCHANTED_COAL","itemid":"minecraft:coal","displayname":"§aEnchanted Coal","nbttag":"{}",
				 "crafttext":"Requires: Coal IV",
				 "recipes":[{"type":"crafting","A1":"","A2":"COAL:32","A3":"","B1":"COAL:32","B2":"COAL:32","B3":"COAL:32",
				             "C1":"","C2":"COAL:32","C3":"","count":1}]}""").getAsJsonObject();
		JsonObject plate = JsonParser.parseString("""
				{"internalname":"FORGED_THING","itemid":"minecraft:stone","displayname":"§9Forged Thing","nbttag":"{}",
				 "recipes":[{"type":"forge","inputs":["ENCHANTED_COAL:2","SKYBLOCK_COIN:1000.0"],"count":1,"duration":3600}]}""")
				.getAsJsonObject();
		List<Recipe> recipes = NeuRepo.fromItems(Map.of("ENCHANTED_COAL", coal, "FORGED_THING", plate));
		assertEquals(2, recipes.size());
		Recipe craft = recipes.stream().filter(r -> !r.forge()).findFirst().orElseThrow();
		assertEquals(160.0, craft.inputs().get("COAL"));
		assertEquals("Enchanted Coal", craft.outputName());

		Bazaar bz = new Bazaar(Map.of(
				"COAL", new Bazaar.Product("COAL", 2, 1.8, 1_000_000, 1_000_000),
				"ENCHANTED_COAL", new Bazaar.Product("ENCHANTED_COAL", 400, 380, 1_000_000, 1_000_000),
				"FORGED_THING", new Bazaar.Product("FORGED_THING", 5000, 4000, 100_000, 100_000)));
		CraftFinder.Filters f = new CraftFinder.Filters(0, Double.MAX_VALUE, 0, 1);

		CraftFinder.Result r = CraftFinder.evaluate(craft, bz, null, f);
		assertNotNull(r);
		assertEquals(320, r.cost(), 0.001);
		assertEquals(380 * 0.9875 - 320, r.profit(), 0.001);

		Recipe forge = recipes.stream().filter(Recipe::forge).findFirst().orElseThrow();
		CraftFinder.Result fr = CraftFinder.evaluate(forge, bz, null, f);
		assertEquals(2 * 400 + 1000, fr.cost(), 0.001);
		assertEquals(fr.profit(), fr.profitPerHour(), 0.001); // 1 hour forge
	}

	// ---- valuation ----

	private static ItemInfo plain(String key) {
		return new ItemInfo(key, 1, 0, false, 0, "", List.of());
	}

	private static Auctions.Listing listing(String uuid, ItemInfo info, double price) {
		return new Auctions.Listing(uuid, info.key(), "LEGENDARY", info, price, price / info.count(), 0);
	}

	private static Bazaar.Product bz(String id, double buy, double sell) {
		return new Bazaar.Product(id, buy, sell, 1_000_000, 1_000_000);
	}

	private static PriceBook book(List<Auctions.Listing> listings) {
		Bazaar bazaar = new Bazaar(Map.of(
				"ENCHANTED_COAL", bz("ENCHANTED_COAL", 400, 380),
				"RECOMBOBULATOR_3000", bz("RECOMBOBULATOR_3000", 6_000_000, 5_900_000),
				"HOT_POTATO_BOOK", bz("HOT_POTATO_BOOK", 80_000, 75_000),
				"FUMING_POTATO_BOOK", bz("FUMING_POTATO_BOOK", 1_000_000, 900_000),
				"ENCHANTMENT_SHARPNESS_7", bz("ENCHANTMENT_SHARPNESS_7", 20_000_000, 19_000_000),
				"ESSENCE_WITHER", bz("ESSENCE_WITHER", 2_000, 1_900),
				"FIRST_MASTER_STAR", bz("FIRST_MASTER_STAR", 10_000_000, 9_000_000),
				"DRAGON_CLAW", bz("DRAGON_CLAW", 3_000_000, 2_900_000),
				"PERFECT_SAPPHIRE_GEM", bz("PERFECT_SAPPHIRE_GEM", 15_000_000, 14_000_000)));
		List<StaticData.Cost> c = List.of(new StaticData.Cost("ESSENCE_WITHER", 100));
		StaticData data = new StaticData(
				Map.of("COBBLESTONE", 1.0, "ENCHANTED_COAL", 2000.0, "ROTTEN_FLESH", 2.0),
				Map.of("HYPERION", List.of(c, c, c, c, c)),
				Map.of("fabled", "DRAGON_CLAW"), List.of());
		return new PriceBook(bazaar, new Auctions(listings), data);
	}

	@Test
	void bazaarItemUsesBazaarSellPrice() {
		PriceBook.Valuation v = book(List.of()).value(new ItemInfo("RECOMBOBULATOR_3000", 2, 0, false, 0, "", List.of()));
		assertEquals("Bazaar", v.source());
		assertEquals(2 * 5_900_000, v.total(), 0.001);
		assertEquals(2 * 6_000_000, v.bazaarBuy(), 0.001);
	}

	@Test
	void npcOnlyItemUsesNpcPrice() {
		PriceBook b = book(List.of());
		PriceBook.Valuation v = b.value(new ItemInfo("COBBLESTONE", 64, 0, false, 0, "", List.of()));
		assertEquals("NPC", v.source());
		assertEquals(64, v.total(), 0.001);
		// NPC pays more than the Bazaar for this one, so NPC wins
		assertEquals("NPC", b.value(plain("ENCHANTED_COAL")).source());
		assertNull(b.value(plain("UNKNOWN_THING")));
	}

	@Test
	void auctionItemAddsUpgradesToLowestBin() {
		Map<String, Object> extra = new java.util.HashMap<>();
		extra.put("id", "HYPERION");
		extra.put("rarity_upgrades", 1);
		extra.put("hot_potato_count", 15);
		extra.put("upgrade_level", 6);
		extra.put("modifier", "fabled");
		extra.put("enchantments", Map.of("sharpness", 7, "telekinesis", 1));
		extra.put("gems", Map.of("SAPPHIRE_0", "PERFECT", "COMBAT_0", Map.of("quality", "PERFECT"), "COMBAT_0_gem", "SAPPHIRE",
				"unlocked_slots", List.of("SAPPHIRE_0")));
		ItemInfo info = ItemInfo.parse(extra, 1, "Fabled Hyperion");
		assertEquals("HYPERION", info.key());
		assertEquals("HYPERION+RECOMB+6STAR", info.flipKey());

		PriceBook b = book(List.of(listing("a", plain("HYPERION"), 800_000_000), listing("b", plain("HYPERION"), 820_000_000)));
		PriceBook.Valuation v = b.value(info);
		// With nothing learned yet, each upgrade counts at the built-in starting weight of its kind.
		double expected = 800_000_000
				+ 6_000_000 * 0.8                      // recomb
				+ (10 * 80_000 + 5 * 1_000_000) * 0.8  // potato books
				+ 20_000_000 * 0.85                    // sharpness 7 (telekinesis has no price)
				+ 2 * 15_000_000 * 0.9                 // two perfect sapphires
				+ 3_000_000 * 0.7                      // fabled reforge stone
				+ 5 * 100 * 2_000 * 0.75               // five essence stars
				+ 10_000_000 * 0.9;                    // first master star
		assertEquals("AH", v.source());
		assertEquals(expected, v.total(), 0.001);
		assertEquals(2, v.comparables());
		// a listing is never compared with itself
		assertEquals(820_000_000, b.value(plain("HYPERION"), "a").total(), 0.001);
	}

	@Test
	void petValueUsesSameOrHigherLevelOnly() {
		ItemInfo lvl1 = new ItemInfo("PET_TIGER_LEGENDARY", 1, 1, false, 0, "", List.of());
		ItemInfo lvl80 = new ItemInfo("PET_TIGER_LEGENDARY", 1, 80, false, 0, "", List.of());
		ItemInfo lvl100 = new ItemInfo("PET_TIGER_LEGENDARY", 1, 100, false, 0, "", List.of());
		PriceBook b = book(List.of(listing("a", lvl1, 5_000_000), listing("b", lvl100, 30_000_000)));
		assertEquals(5_000_000, b.value(lvl1, "x").total(), 0.001);
		assertEquals(30_000_000, b.value(lvl80).total(), 0.001);
		assertEquals(30_000_000, b.value(lvl100, "x").total(), 0.001);
	}

	@Test
	void flipNeedsProfitValueAndPercent() {
		List<Auctions.Listing> ls = List.of(
				listing("cheap", plain("HYPERION"), 600_000_000),
				listing("b", plain("HYPERION"), 700_000_000),
				listing("c", plain("HYPERION"), 710_000_000),
				listing("d", plain("HYPERION"), 720_000_000),
				listing("lonely", plain("DIRT"), 10), listing("g", plain("DIRT"), 1_000_000));
		PriceBook b = book(ls);
		List<FlipFinder.Flip> flips = FlipFinder.find(b, new FlipFinder.Filters(1_000_000, Double.MAX_VALUE, 0, 0, 3));
		assertEquals(1, flips.size());
		assertEquals("cheap", flips.get(0).listing().uuid());
		assertEquals(700_000_000, flips.get(0).value(), 0.001);
		// No sales known: the cautious resale price, well under the full value.
		assertFalse(flips.get(0).checked());
		double resale = FlipFinder.resale(700_000_000, 600_000_000, false);
		assertTrue(resale > 640_000_000 && resale < 695_000_000, "resale " + resale);
		assertEquals(resale, flips.get(0).resale(), 0.001);
		assertEquals(Fees.netFromBin(resale) - 600_000_000, flips.get(0).profit(), 0.001);

		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, 100_000_000, 0, 0, 3)).isEmpty(), "budget");
		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 800_000_000, 0, 3)).isEmpty(), "min value");
		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 0, 0.5, 3)).isEmpty(), "min percent");
		assertEquals(1, FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 0, 0.05, 3)).size());
	}

	@Test
	void resaleShrinksBigGaps() {
		// Small gaps resell at about the full value, big ones for a shrinking share of the gap.
		assertEquals(110, FlipFinder.resale(110, 100, true), 0.001);
		double share45 = (FlipFinder.resale(145, 100, true) - 100) / 45;
		double share200 = (FlipFinder.resale(300, 100, true) - 100) / 200;
		assertTrue(share45 > 0.7 && share45 < 0.85, "45% gap share " + share45);
		assertTrue(share200 > 0.6 && share200 < 0.65, "200% gap share " + share200);
		// Unchecked values (listings only) are trusted much less.
		assertTrue(FlipFinder.resale(145, 100, false) < FlipFinder.resale(145, 100, true));
		// Not below the price: never a gain.
		assertEquals(90, FlipFinder.resale(90, 100, true), 0.001);
	}

	@Test
	void flipRiskComparesGapWithSoldSpread() {
		// Similar copies sold between 90 and 110 (middle half), value 100.
		PriceBook.Estimate e = new PriceBook.Estimate(100, 100, 1, 3, 100, 5, 1, 50, Double.NaN, Double.NaN, 0, 90, 110, 2, 100);
		PriceBook.Valuation v = new PriceBook.Valuation(100, "AH", 95, Double.NaN, 5, List.of(), e);
		assertEquals(FlipFinder.Risk.LOW, FlipFinder.risk(v, 78));
		assertEquals(FlipFinder.Risk.MEDIUM, FlipFinder.risk(v, 85));
		assertEquals(FlipFinder.Risk.HIGH, FlipFinder.risk(v, 95));
		PriceBook.Estimate unloaded = new PriceBook.Estimate(100, 100, 1, 3, Double.NaN, 0, 0, -1, Double.NaN, Double.NaN, 0,
				Double.NaN, Double.NaN, Double.NaN, 100);
		assertEquals(FlipFinder.Risk.UNKNOWN, FlipFinder.risk(new PriceBook.Valuation(100, "AH", 95, Double.NaN, 5, List.of(), unloaded), 50));
		// Safe-only filters keep the low-risk one only.
		FlipFinder.Filters safe = new FlipFinder.Filters(1, Double.MAX_VALUE, 0, 0, 3, true);
		assertNotNull(FlipFinder.check(null, v, 78, safe));
		assertNull(FlipFinder.check(null, v, 85, safe));
	}

	@Test
	void killCountersAndUnlockedSlotsAreTraits() {
		ItemInfo fd = ItemInfo.parse(Map.of("id", "FINAL_DESTINATION_CHESTPLATE", "eman_kills", 12_345), 1, "Final Destination Chestplate");
		assertEquals(List.of("eman kills 10k+"), fd.traits());
		ItemInfo fresh = ItemInfo.parse(Map.of("id", "FINAL_DESTINATION_CHESTPLATE", "eman_kills", 120), 1, "Final Destination Chestplate");
		assertEquals(List.of(), fresh.traits());
		// In the game the unlocked slots are a list inside "gems"; Coflnet sends a comma list.
		ItemInfo game = ItemInfo.parse(Map.of("id", "SPEED_WITHER_BOOTS", "gems", Map.of("unlocked_slots", List.of("COMBAT_0", "COMBAT_1"))), 1, "Speed Wither Boots");
		ItemInfo cofl = ItemInfo.parse(Map.of("id", "SPEED_WITHER_BOOTS", "unlocked_slots", "COMBAT_0,COMBAT_1"), 1, "Speed Wither Boots");
		assertEquals(List.of("2 gem slots unlocked"), game.traits());
		assertEquals(game.traits(), cofl.traits());
	}

	@Test
	void calculator() {
		assertEquals(15_000_000, Calc.eval("5m*3"), 0.001);
		assertEquals(62_500_000, Calc.eval("(1.2b - 950m) / 4"), 0.001);
		assertEquals(3_000_000, Calc.eval("15% * 20m"), 0.001);
		assertEquals(160_000, Calc.eval("64x 2.5k"), 0.001);
		assertEquals(-8, Calc.eval("-2^3"), 0.001);
		assertEquals(7, Calc.eval("1 + 2 * 3"), 0.001);
		assertEquals(1_234_567, Calc.eval("1,234,567"), 0.001);
		assertThrows(IllegalArgumentException.class, () -> Calc.eval("5m*"));
		assertThrows(IllegalArgumentException.class, () -> Calc.eval("hello"));
		assertThrows(IllegalArgumentException.class, () -> Calc.eval("1/0"));
		assertEquals("15M (15,000,000)", Calc.describe(15_000_000));
		assertEquals("42", Calc.describe(42));
	}

	private static List<PriceBook.Sale> sales(ItemInfo info, double price, int n, int daysAgo) {
		List<PriceBook.Sale> out = new java.util.ArrayList<>();
		long end = System.currentTimeMillis() - daysAgo * 86_400_000L;
		for (int i = 0; i < n; i++) out.add(new PriceBook.Sale("s" + info.hashCode() + "-" + price + "-" + i, info, price, end));
		return out;
	}

	@Test
	void valueComesFromTheMostSimilarListingsAndSales() {
		Map<String, Object> extra = new java.util.HashMap<>();
		extra.put("id", "HYPERION");
		extra.put("rarity_upgrades", 1);
		extra.put("enchantments", Map.of("sharpness", 7));
		ItemInfo upgraded = ItemInfo.parse(extra, 1, "Hyperion");
		ItemInfo plain = plain("HYPERION");
		double upgrades = 6_000_000 * 0.8 + 20_000_000 * 0.85; // recomb + sharpness 7 = 21.8M

		// Only plain copies listed: the closest one, corrected for the upgrades it lacks.
		PriceBook plainOnly = book(List.of(listing("a", plain, 800_000_000), listing("b", plain, 820_000_000)));
		PriceBook.Valuation v = plainOnly.value(upgraded);
		assertEquals(800_000_000 + upgrades, v.total(), 0.001);
		assertEquals(800_000_000, v.estimate().lbinListed(), 0.001);
		assertEquals(1 - upgrades / (800_000_000 + upgrades), v.estimate().lbinMatch(), 1e-9);
		assertTrue(Double.isNaN(v.estimate().cap()));
		assertEquals(-1, v.estimate().soldTotal());

		// A copy with the same upgrades is listed: it alone sets the lowest BIN. But it asks more than a
		// plain copy plus what the upgrades are worth here (the yardstick), and one seller's asking
		// price counts for little against that.
		PriceBook withTwin = book(List.of(listing("a", plain, 800_000_000), listing("twin", upgraded, 905_000_000),
				listing("b", plain, 820_000_000)));
		v = withTwin.value(upgraded);
		assertEquals(905_000_000, v.estimate().lbin(), 0.001);
		assertEquals(800_000_000 + upgrades, v.estimate().anchor(), 0.001);
		assertEquals((0.3 * (800_000_000 + upgrades) + 905_000_000 / 6.0) / (0.3 + 1 / 6.0), v.total(), 1);
		assertEquals(1.0, v.estimate().lbinMatch(), 1e-9);
		assertEquals(1, v.estimate().lbinCount());
		// The plain copy is priced from the plain copies, not from the upgraded one.
		assertEquals(800_000_000, withTwin.value(plain).total(), 0.001);
		assertEquals(2, withTwin.value(plain).estimate().lbinCount());

		// Sold copies with the same upgrades: "sold" counts twice as much as "lowest BIN", and a single
		// listing asking more than copies sell for counts for only a sixth of that, and for at most a
		// quarter above the sold price.
		v = withTwin.value(upgraded, null, sales(upgraded, 700_000_000, 5, 1), Double.NaN);
		assertEquals(700_000_000, v.estimate().sold(), 0.001);
		assertEquals(5, v.estimate().soldCount());
		assertEquals(1.0, v.estimate().soldMatch(), 1e-9);
		assertEquals((2 * 700_000_000.0 + 875_000_000 / 6.0) / (2 + 1 / 6.0), v.total(), 1);
		// Only two sales count for half as much, and the yardstick fills in for the missing ones. The lone
		// asking price can pull at most a quarter above what the sold side says.
		v = withTwin.value(upgraded, null, sales(upgraded, 700_000_000, 2, 1), Double.NaN);
		double steady = (700_000_000 + 0.15 * (800_000_000 + upgrades)) / 1.15;
		assertEquals((1.15 * steady + 1.25 * steady / 6.0) / (1.15 + 1 / 6.0), v.total(), 1);
		// A listing below the sold price counts in full: the next buyer takes it.
		v = withTwin.value(upgraded, null, sales(upgraded, 950_000_000, 5, 1), Double.NaN);
		assertEquals(905_000_000, v.total(), 1);
		PriceBook cheapTwin = book(List.of(listing("a", plain, 800_000_000), listing("twin", upgraded, 905_000_000), listing("twin2", upgraded, 930_000_000)));
		v = cheapTwin.value(upgraded, null, sales(upgraded, 990_000_000, 5, 1), Double.NaN);
		assertEquals(905_000_000, v.total(), 1);
		// Sold above the cheapest equal listing: that listing is the ceiling.
		v = withTwin.value(upgraded, null, sales(upgraded, 990_000_000, 5, 1), Double.NaN);
		assertEquals(905_000_000, v.total(), 0.001);
		// Gifts for a few coins, wild overpays and sales older than 30 days don't move the average.
		List<PriceBook.Sale> messy = new java.util.ArrayList<>(sales(upgraded, 700_000_000, 6, 2));
		messy.addAll(sales(upgraded, 1_000, 3, 1));
		messy.addAll(sales(upgraded, 1_300_000_000, 1, 1));
		messy.addAll(sales(upgraded, 400_000_000, 5, 45));
		v = withTwin.value(upgraded, null, messy, Double.NaN);
		assertEquals(700_000_000, v.estimate().sold(), 0.001);
		// When copies with the same upgrades sold, sales of plain copies hardly count.
		List<PriceBook.Sale> mixed = new java.util.ArrayList<>(sales(upgraded, 700_000_000, 5, 1));
		mixed.addAll(sales(plain, 500_000_000, 5, 1));
		v = withTwin.value(upgraded, null, mixed, Double.NaN);
		assertEquals(700_000_000, v.estimate().sold(), 700_000_000 * 0.02);
		assertEquals(5, v.estimate().soldCount());
		// Only plain copies sold: their price, corrected for the upgrades, at a lower match.
		v = plainOnly.value(upgraded, null, sales(plain, 650_000_000, 10, 1), Double.NaN);
		assertEquals(650_000_000 + upgrades, v.estimate().sold(), 1);
		assertTrue(v.estimate().soldMatch() < 1 && v.estimate().soldMatch() > 0.95);

		// Nothing listed at all: go by what it sold for.
		PriceBook empty = book(List.of());
		assertEquals(700_000_000, empty.value(plain, null, sales(plain, 700_000_000, 5, 1), Double.NaN).total(), 0.001);
		assertEquals(0, empty.value(plain, null, sales(plain, 700_000_000, 5, 1), Double.NaN).estimate().lbinCount());

		// Looking at a listing in the auction house: its own entry (same price, same upgrades) is skipped.
		assertEquals(820_000_000, plainOnly.value(plain, null, null, 800_000_000).total(), 0.001);
		assertEquals(800_000_000, plainOnly.value(plain, null, null, 123).total(), 0.001);
	}

	@Test
	void differencesWithoutAPriceTagStillSeparateCopies() {
		ItemInfo normal = plain("WITHER_CHESTPLATE");
		ItemInfo shiny = ItemInfo.parse(Map.of("id", "WITHER_CHESTPLATE", "is_shiny", 1), 1, "Wither Chestplate");
		assertEquals(List.of("shiny"), shiny.traits());
		PriceBook b = book(List.of(listing("a", normal, 100_000_000), listing("b", normal, 105_000_000), listing("c", shiny, 300_000_000)));
		assertEquals(300_000_000, b.value(shiny, "x").total(), 0.001);
		assertEquals(100_000_000, b.value(normal, "x").total(), 0.001);
		assertEquals(List.of("paid under 100M"), ItemInfo.parse(Map.of("id", "MIDAS_SWORD", "winning_bid", 50_000_000), 1, "").traits());
		assertEquals(List.of("year 12"), ItemInfo.parse(Map.of("id", "NEW_YEAR_CAKE", "new_years_cake", 12), 1, "").traits());
		assertEquals(List.of("1B coins collected"), ItemInfo.parse(Map.of("id", "CROWN_OF_AVARICE", "collected_coins", 1_000_000_000L), 1, "").traits());
		assertEquals(List.of("250M+ coins collected"), ItemInfo.parse(Map.of("id", "CROWN_OF_AVARICE", "collected_coins", 300_000_000L), 1, "").traits());
		assertEquals(List.of(), ItemInfo.parse(Map.of("id", "CROWN_OF_AVARICE", "collected_coins", 10_000_000L), 1, "").traits());
	}

	@Test
	void upgradeWeightsAreLearnedFromSales() {
		// On this item upgrades sell for half of what they cost.
		Map<String, Object> extra = new java.util.HashMap<>();
		extra.put("id", "HYPERION");
		extra.put("rarity_upgrades", 1);
		extra.put("enchantments", Map.of("sharpness", 7));
		ItemInfo upgraded = ItemInfo.parse(extra, 1, "Hyperion");
		double upgrades = 6_000_000 * 0.8 + 20_000_000 * 0.85;
		List<PriceBook.Sale> history = new java.util.ArrayList<>(sales(plain("HYPERION"), 200_000_000, 300, 3));
		history.addAll(sales(upgraded, 200_000_000 + upgrades / 2, 300, 3));
		PriceBook b = book(List.of(listing("a", plain("HYPERION"), 200_000_000), listing("b", plain("HYPERION"), 220_000_000)));
		PriceBook.Valuation v = b.value(upgraded, null, history, Double.NaN);
		// (the Recombobulator costs 6M and the book 20M, 26M together)
		assertEquals(upgrades / 2 / 26_000_000, v.estimate().upgradeRate(), 0.02);
		assertEquals(600, v.estimate().weightSales());
		assertEquals(200_000_000 + upgrades / 2, v.estimate().lbin(), upgrades * 0.02);
		// The breakdown shows each upgrade's cost and what it is worth here.
		PriceBook.Line recomb = v.lines().stream().filter(l -> l.feature().equals("RECOMBOBULATOR_3000")).findFirst().orElseThrow();
		assertEquals(6_000_000, recomb.coins(), 0.001);
		assertEquals(upgrades / 2, v.lines().stream().mapToDouble(PriceBook.Line::worth).sum(), upgrades * 0.02);
		// Without any sales the upgrades count at the built-in starting weights (0.8 and 0.85).
		assertEquals(upgrades / 26_000_000, b.value(upgraded).estimate().upgradeRate(), 1e-9);
		assertEquals(0, b.value(upgraded).estimate().weightSales());
	}

	@Test
	void anExpensiveUpgradeCanBeWorthNothingOnACheapItem() {
		// A 100k sword: the copies with a Recombobulator (a 6M upgrade) sold for 30k more, the ones
		// with Sharpness 7 (a 20M upgrade) for 800k more.
		ItemInfo plain = plain("UNDEAD_SWORD");
		ItemInfo recomb = ItemInfo.parse(Map.of("id", "UNDEAD_SWORD", "rarity_upgrades", 1), 1, "Undead Sword");
		ItemInfo sharp = ItemInfo.parse(Map.of("id", "UNDEAD_SWORD", "enchantments", Map.of("sharpness", 7)), 1, "Undead Sword");
		List<PriceBook.Sale> history = new java.util.ArrayList<>(sales(plain, 100_000, 200, 2));
		history.addAll(sales(recomb, 130_000, 200, 2));
		history.addAll(sales(sharp, 900_000, 200, 2));
		PriceBook b = book(List.of(listing("a", plain, 100_000), listing("b", plain, 110_000)));

		List<Map<String, Double>> features = new java.util.ArrayList<>();
		double[] prices = new double[history.size()];
		long[] ends = new long[history.size()];
		for (int i = 0; i < prices.length; i++) {
			features.add(b.upgrades(history.get(i).info()));
			prices[i] = history.get(i).price();
			ends[i] = history.get(i).end();
		}
		Weights.Fit fit = Weights.fit(features, prices, ends, System.currentTimeMillis(), kind -> 1.0);
		assertEquals(30_000 / 6_000_000.0, fit.item().classes().get("recomb"), 0.02);
		assertEquals(800_000 / 20_000_000.0, fit.item().classes().get("enchant"), 0.01);
		assertEquals(200, fit.support().get("recomb"));

		// From the weights file: the recombobulated copy is worth about the plain one, not plain + 4.8M
		// (the built-in 0.8 of a 6M Recombobulator).
		Weights file = Weights.parse(new Weights(1, 600, Map.of("recomb", new double[]{0.4, 0.7, 0.9, 1.0}), Map.of("UNDEAD_SWORD", fit.item())).toJson());
		assertEquals(600, file.sales());
		assertEquals(fit.item().classes(), file.item("UNDEAD_SWORD").classes());
		PriceBook withFile = new PriceBook(b.bazaar(), b.auctions(), b.data(), file);
		PriceBook.Valuation v = withFile.value(recomb);
		assertEquals(130_000, v.total(), 110_000);
		assertEquals(600, v.estimate().weightSales());
		// With nothing known at all, an upgrade is still never assumed to add more than the item's own price.
		assertEquals(200_000, b.value(recomb).total(), 1);
		// An item the file doesn't cover gets what that kind of upgrade fetches on items of its price.
		ItemInfo other = ItemInfo.parse(Map.of("id", "ROGUE_SWORD", "rarity_upgrades", 1), 1, "Rogue Sword");
		PriceBook cheap = new PriceBook(b.bazaar(), new Auctions(List.of(listing("r", plain("ROGUE_SWORD"), 50_000))), b.data(), file);
		PriceBook dear = new PriceBook(b.bazaar(), new Auctions(List.of(listing("r", plain("ROGUE_SWORD"), 8_000_000))), b.data(), file);
		assertEquals(8_000_000 + 0.7 * 6_000_000, dear.value(other).total(), 1);
		assertEquals(50_000 + 50_000, cheap.value(other).total(), 1);
		assertEquals(0.4, file.prior("recomb", 50_000), 1e-9);
		assertEquals(1.0, file.prior("recomb", 5e9), 1e-9);
		assertEquals(0.9, file.prior("gem", 50_000), 1e-9);
		assertEquals("ultimate enchant", Weights.kindOf("ENCHANTMENT_ULTIMATE_WISE_5"));
		assertEquals("enchant", Weights.kindOf("ENCHANTMENT_SHARPNESS_7"));
		assertEquals("gem", Weights.kindOf("PERFECT_SAPPHIRE_GEM"));
		assertEquals("trait", Weights.kindOf("trait:shiny"));
	}

	@Test
	void marketLearnsWhatAnUpgradeIsWorthOnAnItem() {
		// Aspect of the Void: the Etherwarp parts have no price here, but copies with it sell for 20M more.
		ItemInfo plain = plain("ASPECT_OF_THE_VOID");
		ItemInfo warp = ItemInfo.parse(Map.of("id", "ASPECT_OF_THE_VOID", "ethermerge", 1), 1, "Aspect of the Void");
		List<PriceBook.Sale> history = new java.util.ArrayList<>(sales(plain, 6_000_000, 150, 2));
		history.addAll(sales(warp, 26_000_000, 150, 2));
		PriceBook b = book(List.of(listing("a", plain, 6_300_000), listing("b", plain, 6_400_000), listing("c", warp, 27_000_000)));
		// Each kind is priced from its own kind.
		assertEquals((2 * 26_000_000.0 + 27_000_000 / 6.0) / (2 + 1 / 6.0), b.value(warp, null, history, Double.NaN).total(), 1);
		assertEquals((2 * 6_000_000.0 + 6_300_000 / 3.0) / (2 + 1 / 3.0), b.value(plain, null, history, Double.NaN).total(), 1);
		// With no Etherwarp copy listed, a plain listing is corrected by the learned 20M, not by the parts' cost.
		PriceBook onlyPlain = book(List.of(listing("a", plain, 6_300_000), listing("b", plain, 6_400_000)));
		PriceBook.Valuation v = onlyPlain.value(warp, null, history, Double.NaN);
		assertEquals(26_300_000, v.estimate().lbin(), 1_000_000);
		assertTrue(v.estimate().lbinMatch() < 0.5, "a plain copy is a poor match for an Etherwarp one");
		// A plain listing does not cap the Etherwarp copy: it is not "at least as good".
		assertTrue(Double.isNaN(v.estimate().cap()));
		// The breakdown lists what the unpriced upgrade adds.
		assertTrue(v.lines().stream().anyMatch(l -> l.coins() == 0 && l.worth() > 5_000_000));
	}

	private static List<PriceBook.Sale> salesAt(ItemInfo info, double price, int n, double hoursAgo) {
		List<PriceBook.Sale> out = new java.util.ArrayList<>();
		long end = System.currentTimeMillis() - (long) (hoursAgo * 3_600_000L);
		for (int i = 0; i < n; i++) out.add(new PriceBook.Sale("t" + info.hashCode() + "-" + price + "-" + hoursAgo + "-" + i, info, price, end));
		return out;
	}

	@Test
	void recentSalesOutweighOlderOnesWhenThereAreEnough() {
		ItemInfo plain = plain("WITHER_CHESTPLATE");
		PriceBook b = book(List.of());
		// The price fell from 1.5M to 200k: six sales in the last hours are enough to go by.
		List<PriceBook.Sale> history = new java.util.ArrayList<>(salesAt(plain, 1_500_000, 40, 5 * 24));
		history.addAll(salesAt(plain, 200_000, 6, 2));
		PriceBook.Valuation v = b.value(plain, null, history, Double.NaN);
		assertEquals(200_000, v.total(), 10_000);
		assertEquals(200_000, v.estimate().soldLow(), 10_000);
		assertEquals(46 / 5.0, v.estimate().soldPerDay(), 0.1);
		// Only two fresh sales are not enough: the older ones still count.
		history = new java.util.ArrayList<>(salesAt(plain, 1_500_000, 40, 5 * 24));
		history.addAll(salesAt(plain, 1_400_000, 2, 2));
		v = b.value(plain, null, history, Double.NaN);
		assertTrue(v.total() > 1_400_000 && v.total() < 1_500_000);
		// The range: a quarter sold below 1M, a quarter above 1.2M.
		history = new java.util.ArrayList<>(salesAt(plain, 1_000_000, 11, 1));
		history.addAll(salesAt(plain, 1_100_000, 18, 1));
		history.addAll(salesAt(plain, 1_200_000, 11, 1));
		v = b.value(plain, null, history, Double.NaN);
		assertEquals(1_000_000, v.estimate().soldLow(), 1);
		assertEquals(1_200_000, v.estimate().soldHigh(), 1);
		// As seen a week ago, none of these sales had happened yet.
		assertNull(b.value(plain, null, history, Double.NaN, System.currentTimeMillis() - 40L * 24 * 3_600_000L));
	}

	@Test
	void petLevelsArePricedFromWhatEachLevelSoldFor() {
		// Level 1 sells around 300k, level 100 around 10M, and one odd level 50 sold under the level 1 price.
		int[] levels = new int[26];
		double[] prices = new double[26];
		for (int i = 0; i < 12; i++) {
			levels[i] = 1;
			prices[i] = 300_000;
		}
		levels[12] = 50;
		prices[12] = 250_000;
		levels[13] = 80;
		prices[13] = 4_000_000;
		for (int i = 14; i < 26; i++) {
			levels[i] = 100;
			prices[i] = 10_000_000;
		}
		double[][] curve = Weights.levelCurve(levels, prices);
		assertEquals(10_000_000, Weights.interpolate(curve, 100), 1);
		assertEquals(10_000_000, Weights.interpolate(curve, 200), 1);
		assertEquals(4_000_000, Weights.interpolate(curve, 80), 1);
		assertEquals(7_000_000, Weights.interpolate(curve, 90), 1);
		assertTrue(Weights.interpolate(curve, 1) <= 300_000 && Weights.interpolate(curve, 1) > 290_000);
		assertTrue(Weights.interpolate(curve, 50) >= Weights.interpolate(curve, 1), "a higher level never counts for less");
		assertNull(Weights.levelCurve(new int[]{1, 2}, new double[]{1, 2}));

		// With the curve in the weights file, a level 1 pet is compared with level 1 sales, not with level 100 ones,
		// even when nothing is listed.
		ItemInfo lvl1 = new ItemInfo("PET_DOLPHIN_LEGENDARY", 1, 1, false, 0, "", List.of());
		ItemInfo lvl100 = new ItemInfo("PET_DOLPHIN_LEGENDARY", 1, 100, false, 0, "", List.of());
		ItemInfo lvl95 = new ItemInfo("PET_DOLPHIN_LEGENDARY", 1, 95, false, 0, "", List.of());
		Weights file = Weights.parse(new Weights(1, 26, Map.of(), Map.of("PET_DOLPHIN_LEGENDARY", Weights.Item.NONE.withLevels(curve))).toJson());
		assertEquals(4_000_000, file.levelPrice("PET_DOLPHIN_LEGENDARY", 80), 1);
		assertTrue(Double.isNaN(file.levelPrice("PET_TIGER_LEGENDARY", 80)));
		PriceBook b = new PriceBook(book(List.of()).bazaar(), new Auctions(List.of()), book(List.of()).data(), file);
		List<PriceBook.Sale> history = new java.util.ArrayList<>(sales(lvl1, 310_000, 10, 1));
		history.addAll(sales(lvl100, 10_500_000, 10, 1));
		assertEquals(310_000, b.value(lvl1, null, history, Double.NaN).total(), 10_000);
		assertEquals(10_500_000, b.value(lvl100, null, history, Double.NaN).total(), 100_000);
		// Level 95: the level 100 sales, less what five levels are worth on the curve (1.5M).
		assertEquals(10_500_000 - 1_500_000, b.value(lvl95, null, history, Double.NaN).total(), 300_000);
	}

	@Test
	void aJokeListingDoesNotMakeAFlip() {
		// A helmet that goes for about 10M, one copy with a Recombobulator listed for 3.7B as a joke.
		ItemInfo plain = plain("SUPERIOR_DRAGON_HELMET");
		ItemInfo recomb = ItemInfo.parse(Map.of("id", "SUPERIOR_DRAGON_HELMET", "rarity_upgrades", 1), 1, "Superior Dragon Helmet");
		List<Auctions.Listing> listed = List.of(listing("a", plain, 10_000_000), listing("b", plain, 10_500_000),
				listing("joke", recomb, 3_700_000_000.0));
		// From listings alone: a plain copy plus the Recombobulator (6M, 80% of it) is the yardstick, and
		// the joke can pull the value a little above it at most.
		PriceBook.Valuation v = book(listed).value(recomb, "x");
		assertEquals(14_800_000, v.estimate().anchor(), 1);
		assertTrue(v.total() < 14_800_000 * 1.15, "was " + v.total());
		// The weights file knows what a plain copy sold for (8M) before any sales are loaded, and counts
		// for more than a guess from the listings.
		Weights file = Weights.parse(new Weights(1, 100, Map.of(), Map.of("SUPERIOR_DRAGON_HELMET",
				new Weights.Item(100, 9_000_000, Map.of("recomb", 0.5), Map.of(), Map.of()).withBase(8_000_000))).toJson());
		PriceBook b = new PriceBook(book(listed).bazaar(), new Auctions(listed), book(listed).data(), file);
		v = b.value(recomb, "x");
		assertEquals(11_000_000, v.estimate().anchor(), 1);
		assertTrue(v.total() < 11_000_000 * 1.05, "was " + v.total());
		// A plain copy listed at 10M is no flip when plain copies sell for 8M ...
		assertEquals((8_000_000 + 10_000_000 * 2 / 6.0) / (1 + 2 / 6.0), b.value(plain, "x").total(), 1);
		// ... and the yardstick steps aside for a trait nobody has priced: only copies like it can tell.
		ItemInfo shiny = ItemInfo.parse(Map.of("id", "SUPERIOR_DRAGON_HELMET", "is_shiny", 1), 1, "Superior Dragon Helmet");
		PriceBook withShiny = new PriceBook(b.bazaar(), new Auctions(List.of(listing("a", plain, 10_000_000), listing("s", shiny, 40_000_000))), b.data(), file);
		assertEquals(40_000_000, withShiny.value(shiny, "x").total(), 1);
	}

	@Test
	void salesHistoryStats() {
		long hour = 3_600_000L, day = 24 * hour;
		long now = java.time.LocalDateTime.of(2026, 12, 17, 12, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
		long midnight = now - 12 * hour;
		// Daily points: 100M a month ago, 10 sales a day.
		StringBuilder month = new StringBuilder("[");
		for (int i = 30; i >= 0; i--) {
			month.append("{\"min\":1,\"max\":9e9,\"avg\":").append(i >= 28 ? 100e6 : 115e6).append(",\"volume\":10,\"time\":\"")
					.append(java.time.Instant.ofEpochMilli(midnight - i * day).toString().replace("Z", "")).append("\"},");
		}
		month.setLength(month.length() - 1);
		month.append("]");
		// Hourly points: 80M a week ago, 110M yesterday, 121M in the last 24 hours.
		StringBuilder week = new StringBuilder("[");
		for (int h = 160; h >= 0; h--) {
			double avg = h < 24 ? 121e6 : h < 48 ? 110e6 : h >= 144 ? 80e6 : 95e6;
			week.append("{\"min\":1,\"max\":9e9,\"avg\":").append(avg).append(",\"volume\":2,\"time\":\"")
					.append(java.time.Instant.ofEpochMilli(now - h * hour).toString().replace("Z", "")).append("\"},");
		}
		week.setLength(week.length() - 1);
		week.append("]");
		List<SalesHistory.Point> monthPoints = SalesHistory.parse(month.toString());
		SalesHistory.Stats s = SalesHistory.compute(monthPoints, SalesHistory.parse(week.toString()), now);
		assertTrue(s.found());
		assertEquals(310, s.soldMonth());
		assertEquals(0.10, s.dayChange(), 1e-6);          // 110M -> 121M
		assertEquals(121.0 / 80 - 1, s.weekChange(), 1e-6);
		assertEquals(0.21, s.monthChange(), 1e-6);        // 100M -> 121M

		// Without the hourly data the day change is unknown and the rest comes from the daily points.
		s = SalesHistory.compute(monthPoints, List.of(), now);
		assertTrue(Double.isNaN(s.dayChange()));
		assertEquals(0.0, s.weekChange(), 1e-6);
		assertEquals(0.15, s.monthChange(), 1e-6);
		assertFalse(SalesHistory.compute(SalesHistory.parse("{\"slug\":\"item_not_found\"}"), List.of(), now).found());

		String api = "https://sky.coflnet.com/api/item/price/";
		assertEquals(api + "PET_TIGER/history/month?Rarity=LEGENDARY", SalesHistory.url("PET_TIGER_LEGENDARY", "month", ""));
		assertEquals(api + "HYPERION/history/week", SalesHistory.url("HYPERION", "week", ""));
		assertEquals("https://sky.coflnet.com/api/auctions/tag/PET_TIGER/sold?page=0&pageSize=400", SalesHistory.salesUrl("PET_TIGER_LEGENDARY"));
	}

	@Test
	void soldAuctionsAreReadBackIntoItems() {
		String json = "[{\"id\":1,\"uuid\":\"abc\",\"tag\":\"HYPERION\",\"itemName\":\"Fabled Hyperion ✪✪✪✪✪\",\"startingBid\":605000000,"
				+ "\"highestBidAmount\":605000000,\"start\":\"2026-12-16T22:32:45\",\"end\":\"2026-12-17T04:20:53\",\"bin\":true,\"count\":1,"
				+ "\"enchantments\":[{\"type\":\"ultimate_wise\",\"level\":5},{\"type\":\"sharpness\",\"level\":7}],\"shortItemBytes\":null,"
				+ "\"flattenedNbt\":{\"rarity_upgrades\":\"1\",\"hpc\":\"10\",\"COMBAT_0\":\"PERFECT\",\"unlocked_slots\":\"COMBAT_0,SAPPHIRE_0\","
				+ "\"COMBAT_0_gem\":\"SAPPHIRE\",\"SAPPHIRE_0\":\"PERFECT\",\"upgrade_level\":\"5\",\"uid\":\"6daf1ccb3203\","
				+ "\"ability_scroll\":\"IMPLOSION_SCROLL WITHER_SHIELD_SCROLL\",\"RUNE_MUSIC\":\"3\",\"is_shiny\":\"1\"},\"tier\":\"MYTHIC\"},"
				+ "{\"id\":2,\"uuid\":\"def\",\"tag\":\"PET_TIGER\",\"itemName\":\"[Lvl 87] Tiger\",\"startingBid\":500000,\"highestBidAmount\":9000000,"
				+ "\"start\":\"2026-12-17T01:45:58\",\"end\":\"2026-12-17T04:24:47\",\"bin\":false,\"count\":1,\"enchantments\":[],"
				+ "\"flattenedNbt\":{\"type\":\"TIGER\",\"exp\":\"0\",\"tier\":\"LEGENDARY\",\"candyUsed\":\"3\",\"heldItem\":\"PET_ITEM_TIER_BOOST\"},\"tier\":\"LEGENDARY\"},"
				+ "{\"broken\":true}]";
		Map<String, List<PriceBook.Sale>> sales = SalesHistory.parseSales(json);
		PriceBook.Sale hyp = sales.get("HYPERION").get(0);
		assertEquals(605_000_000, hyp.price(), 0.001);
		assertEquals(java.time.LocalDateTime.of(2026, 12, 17, 4, 20, 53).toInstant(java.time.ZoneOffset.UTC).toEpochMilli(), hyp.end());
		assertTrue(hyp.info().recomb());
		assertEquals(5, hyp.info().stars());
		assertEquals("fabled", hyp.info().reforge());
		assertEquals(List.of("shiny", "2 gem slots unlocked"), hyp.info().traits());
		List<String> parts = hyp.info().parts().stream().map(ItemInfo.Part::priceId).sorted().toList();
		assertEquals(List.of("ENCHANTMENT_SHARPNESS_7", "ENCHANTMENT_ULTIMATE_WISE_5", "HOT_POTATO_BOOK", "IMPLOSION_SCROLL", "MUSIC_RUNE_3",
				"PERFECT_SAPPHIRE_GEM", "PERFECT_SAPPHIRE_GEM", "RECOMBOBULATOR_3000", "WITHER_SHIELD_SCROLL"), parts);

		PriceBook.Sale pet = sales.get("PET_TIGER_LEGENDARY").get(0);
		assertEquals(87, pet.info().petLevel());
		assertEquals(9_000_000, pet.price(), 0.001);
		assertEquals(List.of("candied"), pet.info().traits());
		assertEquals("PET_ITEM_TIER_BOOST", pet.info().parts().get(0).priceId());

		// "Sells well" count: a short list is everything on record, a full list is scaled up to 30 days.
		long now = System.currentTimeMillis();
		assertEquals(5, SalesHistory.soldPerMonth(sales(plain("HYPERION"), 1, 5, 3), now));
		assertEquals(4000, SalesHistory.soldPerMonth(sales(plain("HYPERION"), 1, 400, 3), now), 5);
	}
}
