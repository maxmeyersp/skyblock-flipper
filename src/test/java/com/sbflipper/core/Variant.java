package com.sbflipper.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Which price book the backtest runs with. */
final class Variant {
	static final String NAME = System.getenv().getOrDefault("SBFLIP_VARIANT", "file");

	static PriceBook book(PriceBook live, String key, List<PriceBook.Sale> train) {
		if (!NAME.equals("file")) return live; // weights fitted in the mod from the sales it is given
		// As the daily job does it: weights fitted beforehand from the known sales.
		long now = 0;
		for (PriceBook.Sale s : train) now = Math.max(now, s.end());
		// Pets first get their price-by-level curve, which the upgrade costs are then read with.
		double[][] curve = key.startsWith("PET_") ? curve(train) : null;
		PriceBook book = curve == null ? live : new PriceBook(live.bazaar(), live.auctions(), live.data(),
				new Weights(now, train.size(), Map.of(), Map.of(key, Weights.Item.NONE.withLevels(curve))));
		List<Map<String, Double>> features = new ArrayList<>();
		double[] prices = new double[train.size()];
		long[] ends = new long[train.size()];
		for (int i = 0; i < train.size(); i++) {
			features.add(book.upgrades(train.get(i).info()));
			prices[i] = train.get(i).price();
			ends[i] = train.get(i).end();
		}
		Weights.Fit fit = Weights.fit(features, prices, ends, now, kind -> Weights.EMPTY.prior(kind, 0));
		if (fit == null) return live;
		if (System.getenv("SBFLIP_DEBUG") != null) System.out.println("WEIGHTS " + key + " " + fit.item());
		Weights.Item item = fit.item().withLevels(curve);
		item = item.withBase(Weights.base(Weights.EMPTY.model(item, item.price()), features, prices, ends, now));
		return new PriceBook(live.bazaar(), live.auctions(), live.data(), new Weights(now, train.size(), Map.of(), Map.of(key, item)));
	}

	/** Price by level from the pets sold without a held item, skin or candy (all of them if those are few). */
	static double[][] curve(List<PriceBook.Sale> sales) {
		List<PriceBook.Sale> clean = sales.stream().filter(s -> s.info().parts().isEmpty() && s.info().traits().isEmpty()).toList();
		List<PriceBook.Sale> use = clean.size() >= 20 ? clean : sales;
		int[] levels = new int[use.size()];
		double[] prices = new double[use.size()];
		for (int i = 0; i < levels.length; i++) {
			levels[i] = use.get(i).info().petLevel();
			prices[i] = use.get(i).price();
		}
		return Weights.levelCurve(levels, prices);
	}
}
