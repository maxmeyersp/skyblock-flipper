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
		List<Map<String, Double>> features = new ArrayList<>();
		double[] prices = new double[train.size()];
		long[] ends = new long[train.size()];
		long now = 0;
		for (int i = 0; i < train.size(); i++) {
			features.add(live.upgrades(train.get(i).info()));
			prices[i] = train.get(i).price();
			ends[i] = train.get(i).end();
			now = Math.max(now, ends[i]);
		}
		Weights.Fit fit = Weights.fit(features, prices, ends, now, kind -> 1.0);
		if (fit == null) return live;
		if (System.getenv("SBFLIP_DEBUG") != null) System.out.println("WEIGHTS " + key + " " + fit.item());
		return new PriceBook(live.bazaar(), live.auctions(), live.data(), new Weights(now, train.size(), Map.of(), Map.of(key, fit.item())));
	}
}
