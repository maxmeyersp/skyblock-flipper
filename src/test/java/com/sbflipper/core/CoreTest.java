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
		double expected = 800_000_000
				+ 6_000_000 * 0.8            // recomb
				+ 10 * 80_000 + 5 * 1_000_000 * 0.6 // potato books
				+ 20_000_000 * 0.85          // sharpness 7 (telekinesis has no price)
				+ 2 * 15_000_000             // two perfect sapphires
				+ 3_000_000                  // fabled reforge stone
				+ 5 * 100 * 2_000 * 0.75     // five essence stars
				+ 10_000_000;                // first master star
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
		assertEquals(700_000_000 * 0.965 - 600_000_000, flips.get(0).profit(), 0.001);

		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, 100_000_000, 0, 0, 3)).isEmpty(), "budget");
		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 800_000_000, 0, 3)).isEmpty(), "min value");
		assertTrue(FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 0, 0.5, 3)).isEmpty(), "min percent");
		assertEquals(1, FlipFinder.find(b, new FlipFinder.Filters(1, Double.MAX_VALUE, 0, 0.1, 3)).size());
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

	@Test
	void salesHistoryStats() {
		java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 17);
		StringBuilder json = new StringBuilder("[");
		// 30 calm days at ~100M, with a wild last week
		for (int i = 30; i >= 1; i--) {
			double avg = i > 7 ? 100e6 * (1 + 0.01 * (i % 2)) : (i % 2 == 0 ? 100e6 : 220e6);
			json.append("{\"min\":1,\"max\":9e9,\"avg\":").append(avg).append(",\"volume\":10,\"time\":\"")
					.append(today.minusDays(i)).append("T00:00:00\"},");
		}
		json.append("{\"min\":1,\"max\":9e9,\"avg\":5e9,\"volume\":3,\"time\":\"").append(today).append("T00:00:00\"}]");
		SalesHistory.Stats s = SalesHistory.compute(json.toString(), today);
		assertTrue(s.found());
		assertEquals(303, s.soldMonth());
		assertTrue(s.weekScore() >= 8, "wild week: " + s.weekScore());
		assertTrue(s.monthScore() < s.weekScore(), "month calmer than week");
		assertTrue(s.recentSpike());

		assertEquals(1, SalesHistory.score(0.01));
		assertEquals(2, SalesHistory.score(0.056)); // Hyperion-like
		assertEquals(7, SalesHistory.score(0.4));
		assertEquals(10, SalesHistory.score(2.0));
		assertEquals(0, SalesHistory.score(SalesHistory.volatility(List.of(1.0, 2.0))));
		assertEquals(0.0, SalesHistory.volatility(List.of(5.0, 5.0, 5.0, 5.0)), 1e-9);

		assertEquals("https://sky.coflnet.com/api/item/price/PET_TIGER/history/month?Rarity=LEGENDARY", SalesHistory.url("PET_TIGER_LEGENDARY"));
		assertEquals("https://sky.coflnet.com/api/item/price/HYPERION/history/month", SalesHistory.url("HYPERION"));
		assertFalse(SalesHistory.compute("{\"slug\":\"item_not_found\"}", today).found());
	}
}
