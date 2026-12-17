package com.sbflipper.client;

import com.sbflipper.core.PriceBook;
import com.sbflipper.core.Settings;
import com.sbflipper.core.Weights;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/** The $$$ section: the live flipper with its filters, and what is shown on items. */
final class MoneyScreen extends PanelScreen {
	private static final int[] SOLD_STEPS = {0, 1, 2, 3, 5, 10, 20, 30, 50, 100, 200, 300, 500, 1000};
	private static final int CARD_H = 184;

	MoneyScreen(SbFlipperClient mod, Settings settings, Screen parent) {
		super(mod, settings, parent, "$$$", 244);
	}

	@Override
	protected void build() {
		// Left card: the live flipper and its filters.
		int x = leftX + 6, w = colW - 12, y = cardTop + 16;
		y = toggle(x, y, w, "Live flip alerts", () -> settings.liveFlips, v -> settings.liveFlips = v,
				"Alerts you in chat the moment a newly listed auction is priced below its value. "
						+ "Click the alert or press the 'open newest flip' key to open the auction.");
		y = toggle(x, y, w, "Alert sound", () -> settings.liveSound, v -> settings.liveSound = v,
				"Plays a sound with each live flip alert.");
		y = toggle(x, y, w, "Safe flips only", () -> settings.flipSafeOnly, v -> settings.flipSafeOnly = v,
				"Only alert for and highlight low-risk flips: priced below the value by at least how much the sold "
						+ "prices of similar copies spread. Fewer alerts, about a third as many losers.");
		y = coins(x, y, w, "Min profit", "any", settings.flipMinProfit, v -> settings.flipMinProfit = v,
				"Smallest profit in coins, after auction house fees.");
		y = slider(x, y, w, "Min profit %", Math.max(0, Math.min(1, settings.flipMinPercent / 100.0)),
				pos -> Math.round(pos * 100) + "%", pos -> settings.flipMinPercent = Math.round(pos * 100),
				"Smallest profit as a percentage of the price. 20% means a 10M item must make at least 2M.");
		y = coins(x, y, w, "Min item value", "any", settings.flipMinValue, v -> settings.flipMinValue = v,
				"Ignore items worth less than this.");
		y = coins(x, y, w, "Max price", "no limit", settings.flipBudget, v -> settings.flipBudget = v,
				"The most you want to pay for one item.");
		slider(x, y, w, "Min sold / 30 days", soldPosition(settings.flipMinSold),
				pos -> soldAt(pos) == 0 ? "any" : String.valueOf(soldAt(pos)), pos -> settings.flipMinSold = soldAt(pos),
				"Sells-well filter: only alert for items that sold at least this many times on the auction house "
						+ "in the last 30 days, so you can sell again quickly.");

		// Right card: what is shown on items.
		x = rightX + 6;
		y = cardTop + 16;
		y = toggle(x, y, w, "Item value", () -> settings.showValues, v -> settings.showValues = v,
				"Shows what an item is worth in its description: Bazaar price, NPC price, or for auction items the "
						+ "average sold price and the lowest BIN of the copies most like it. Hold Shift for both.");
		y = toggle(x, y, w, "Sold in 30 days", () -> settings.showSold, v -> settings.showSold = v,
				"Auction items only: how many were sold on the auction house in the last 30 days.");
		y = toggle(x, y, w, "Price change", () -> settings.showVolatility, v -> settings.showVolatility = v,
				"Auction items only: how the average sale price moved since (1 day, 1 week, 1 month) ago. "
						+ "Green is up, red is down.");
		y = toggle(x, y, w, "AH page highlights", () -> settings.scanAuctions, v -> settings.scanAuctions = v,
				"While you browse the auction house, frames every Buy It Now listing that is priced below its value "
						+ "and passes your flip filters. Hover it for the numbers.");
		toggle(x, y, w, "Calculator box", () -> settings.calculator, v -> settings.calculator = v,
				"A calculator at the middle right of the inventory, trade, Bazaar and auction house menus and price signs.");
	}

	private static double soldPosition(int sold) {
		int best = 0;
		for (int i = 0; i < SOLD_STEPS.length; i++) if (SOLD_STEPS[i] <= sold) best = i;
		return best / (double) (SOLD_STEPS.length - 1);
	}

	private static int soldAt(double pos) {
		return SOLD_STEPS[(int) Math.round(pos * (SOLD_STEPS.length - 1))];
	}

	@Override
	protected void drawPage(GuiGraphicsExtractor g) {
		card(g, leftX, cardTop, colW, CARD_H, "LIVE FLIPPER");
		card(g, rightX, cardTop, colW, CARD_H, "ITEM INFO");
		g.text(font, "/sbflip ah, crafts, forge", rightX + 7, cardTop + 116, MUTED, false);
		g.text(font, "/sbflip help lists them all", rightX + 7, cardTop + 128, FAINT, false);
		g.text(font, "Sales history from sky.coflnet.com", x0 + 12, panelBottom() - 17, FAINT, false);
		// Upgrade weights: how many items the daily file covers and how old it is.
		PriceBook book = SbFlipperClient.currentPrices();
		Weights w = book == null ? Weights.EMPTY : book.weights();
		String weights;
		if (w.size() == 0) {
			weights = "Weights: fitted as you go";
		} else {
			long hours = Math.max(0, (System.currentTimeMillis() - w.time()) / 3_600_000L);
			weights = "Weights: " + String.format(java.util.Locale.US, "%,d", w.size()) + " items, "
					+ (hours < 1 ? "just updated" : hours < 48 ? hours + "h old" : hours / 24 + " days old");
		}
		g.text(font, weights, rightX + 7, cardTop + 146, FAINT, false);
	}
}
