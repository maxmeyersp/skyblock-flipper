package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Where values miss. Point SBFLIP_VALUETEST at a folder of saved Coflnet "sold" pages (TAG_page.json) and
 * SBFLIP_CACHE at the item data cache. For each item the older three quarters of its sales are known; each
 * newer sale is valued as of the moment it sold (today's listings of other items price its parts; its
 * own listings are left out, so only sold prices and the weights count) and written with its upgrades to SBFLIP_VALUETEST/value-rows.tsv for grouping by item type and
 * upgrade.
 */
class ValueErrorTest {
	@Test
	void valueErrorsByUpgrade() throws Exception {
		String dir = System.getenv("SBFLIP_VALUETEST");
		assumeTrue(dir != null, "set SBFLIP_VALUETEST to run");
		MarketService m = new MarketService(Path.of(System.getenv("SBFLIP_CACHE")), new Settings(), f -> {});
		PriceBook live = m.fresh().join();
		// SBFLIP_NOFILE=1: weights fitted from the known sales only, as for an item the daily file doesn't cover
		// (fair when comparing parsing changes the file hasn't learned yet).
		Weights weights = System.getenv("SBFLIP_NOFILE") != null ? Weights.EMPTY : live.weights();

		Map<String, List<PriceBook.Sale>> byKey = new TreeMap<>();
		Map<String, String> uuidOf = new java.util.HashMap<>();
		try (var files = Files.list(Path.of(dir))) {
			for (Path f : files.sorted().toList()) {
				if (!f.toString().endsWith("_page.json")) continue;
				JsonElement root = JsonParser.parseString(Files.readString(f));
				if (!root.isJsonArray()) continue;
				for (JsonElement el : root.getAsJsonArray()) {
					JsonObject a = el.getAsJsonObject();
					Map<String, List<PriceBook.Sale>> one = SalesHistory.parseSales("[" + a + "]");
					one.forEach((k, v) -> byKey.computeIfAbsent(k, x -> new ArrayList<>()).addAll(v));
				}
			}
		}
		try (BufferedWriter w = Files.newBufferedWriter(Path.of(dir, System.getenv().getOrDefault("SBFLIP_ROWS_FILE", "value-rows.tsv")))) {
			w.write("key\tid\tprice\tvalue\tsold\tanchor\tsold_count\tsold_match\tweight_sales\tstars\trecomb\treforge\tpet_level\tparts\ttraits\n");
			for (Map.Entry<String, List<PriceBook.Sale>> e : byKey.entrySet()) {
				List<PriceBook.Sale> sales = new ArrayList<>(e.getValue());
				if (sales.size() < 40) continue;
				sales.sort(Comparator.comparingLong(PriceBook.Sale::end));
				// Today's listings price the parts (dyes, skins, pet items ...), but never this item's own copies.
				List<Auctions.Listing> others = new ArrayList<>();
				for (Auctions.Listing l : live.auctions().all()) if (!l.priceKey().equals(e.getKey())) others.add(l);
				PriceBook book = new PriceBook(live.bazaar(), new Auctions(others), live.data(), weights);
				int cut = sales.size() * 3 / 4;
				for (int i = cut; i < sales.size(); i++) {
					PriceBook.Sale s = sales.get(i);
					List<PriceBook.Sale> known = sales.subList(0, i);
					PriceBook.Valuation v = book.value(s.info(), s.id(), known, Double.NaN, s.end());
					if (v == null || !v.source().equals("AH") || v.estimate() == null) continue;
					PriceBook.Estimate est = v.estimate();
					ItemInfo info = s.info();
					StringBuilder parts = new StringBuilder();
					for (ItemInfo.Part p : info.parts()) {
						if (parts.length() > 0) parts.append(';');
						parts.append(p.priceId()).append('x').append(p.qty());
					}
					double n = info.count();
					w.write(String.join("\t", e.getKey(), s.id(), num(s.price() * n), num(v.total()), num(est.sold()), num(est.anchor()),
							String.valueOf(est.soldCount()), num(est.soldMatch()), String.valueOf(est.weightSales()), String.valueOf(info.stars()),
							info.recomb() ? "1" : "0", info.reforge(), String.valueOf(info.petLevel()), parts.toString(), String.join(";", info.traits())) + "\n");
				}
			}
		}
	}

	private static String num(double d) {
		return Double.isNaN(d) ? "" : String.valueOf(Math.round(d));
	}
}
