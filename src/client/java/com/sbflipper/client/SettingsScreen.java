package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * The mod's menu: one dark panel with every switch and flip filter. Opened with K, /sbflip or the
 * inventory button. Everything is drawn by the mod itself (flat switches and thin sliders) so it
 * looks the same in any resource pack.
 */
final class SettingsScreen extends Screen {
	// Colours (ARGB).
	private static final int PANEL = 0xF2101319, CARD = 0xFF181D26, CARD_EDGE = 0xFF252C38, ROW_HOVER = 0xFF202733;
	private static final int TEXT = 0xFFE8ECF2, MUTED = 0xFF8C96A6, FAINT = 0xFF5D6675;
	private static final int ACCENT = 0xFFF5B83D, ON = 0xFF45D483, OFF_TRACK = 0xFF39414E, KNOB = 0xFFF4F6F9;

	private static final int PANEL_H = 230, TOGGLE_H = 18, SLIDER_H = 22;
	private static final int[] SOLD_STEPS = {0, 1, 2, 3, 5, 10, 20, 30, 50, 100, 200, 300, 500, 1000};

	private final SbFlipperClient mod;
	private final Settings settings;
	private int x0, y0, panelW, colW, leftX, rightX, cardTop, cardH, extrasY;

	SettingsScreen(SbFlipperClient mod, Settings settings) {
		super(Component.literal("SkyBlock Flipper"));
		this.mod = mod;
		this.settings = settings;
	}

	@Override
	protected void init() {
		panelW = Math.min(width - 12, 404);
		x0 = (width - panelW) / 2;
		y0 = Math.max(2, (height - PANEL_H) / 2);
		colW = (panelW - 30) / 2;
		leftX = x0 + 10;
		rightX = leftX + colW + 10;
		cardTop = y0 + 30;
		cardH = 166;

		addRenderableWidget(new FlatButton(x0 + panelW - 60, y0 + 7, 50, 16, "Done", true, this::onClose));

		// Left card: the live flipper and its filters.
		int x = leftX + 6, w = colW - 12, y = cardTop + 16;
		y = toggle(x, y, w, "Live flip alerts", () -> settings.liveFlips, v -> settings.liveFlips = v,
				"Alerts you in chat the moment a newly listed auction is priced below its value. "
						+ "Click the alert or press the 'open newest flip' key to open the auction.");
		y = toggle(x, y, w, "Alert sound", () -> settings.liveSound, v -> settings.liveSound = v,
				"Plays a sound with each live flip alert.");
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

		// Right card: what is shown on items, then the extras.
		x = rightX + 6;
		y = cardTop + 16;
		y = toggle(x, y, w, "Item value", () -> settings.showValues, v -> settings.showValues = v,
				"Shows what an item is worth in its description: Bazaar price, NPC price, or for auction items an "
						+ "estimate from the closest listing, what similar copies sold for, and the upgrade value.");
		y = toggle(x, y, w, "Sold in 30 days", () -> settings.showSold, v -> settings.showSold = v,
				"Auction items only: how many were sold on the auction house in the last 30 days.");
		y = toggle(x, y, w, "Price change", () -> settings.showVolatility, v -> settings.showVolatility = v,
				"Auction items only: how the average sale price moved since (1 day, 1 week, 1 month) ago. "
						+ "Green is up, red is down.");
		y = toggle(x, y, w, "AH page highlights", () -> settings.scanAuctions, v -> settings.scanAuctions = v,
				"While you browse the auction house, frames every Buy It Now listing that is priced below its value "
						+ "and passes your flip filters. Hover it for the numbers.");
		y = toggle(x, y, w, "Calculator box", () -> settings.calculator, v -> settings.calculator = v,
				"A calculator at the middle right of the inventory, trade, Bazaar and auction house menus and price signs.");
		extrasY = y + 5;
		y = extrasY + 13;
		y = toggle(x, y, w, "FPS boost", () -> settings.fpsBoost, v -> {
			if (v) FpsBoost.apply(minecraft, settings);
			else FpsBoost.restore(minecraft, settings);
		}, "Switches the slowest video settings to their fastest values: fewer particles, no clouds or entity shadows, "
				+ "no smooth lighting, shorter render and entity distance, no VSync or FPS cap. "
				+ "Turning it off puts your old settings back.");
		toggle(x, y, w, "Tell me about updates", () -> settings.checkForUpdates, v -> settings.checkForUpdates = v,
				"Checks for a new version when you join and offers a one-click update in chat.");

		addRenderableWidget(new FlatButton(x0 + panelW - 110, y0 + PANEL_H - 27, 100, 16, "Check for updates", false, () -> {
			onClose();
			mod.checkForUpdate(true);
		}));
	}

	private int toggle(int x, int y, int w, String name, BooleanSupplier get, Consumer<Boolean> set, String tip) {
		addRenderableWidget(new Toggle(x, y, w, name, get, set, tip));
		return y + TOGGLE_H;
	}

	private int slider(int x, int y, int w, String name, double pos, DoubleFunction<String> text, DoubleConsumer apply, String tip) {
		addRenderableWidget(new Slider(x, y, w, name, pos, text, apply, tip));
		return y + SLIDER_H;
	}

	/** A slider for coin amounts from 1k to 10B, in powers of ten; all the way left means "off". */
	private int coins(int x, int y, int w, String name, String zeroText, double coins, DoubleConsumer apply, String tip) {
		return slider(x, y, w, name, coinPosition(coins), pos -> coinsAt(pos) <= 0 ? zeroText : Coins.format(coinsAt(pos)),
				pos -> apply.accept(coinsAt(pos)), tip + " Drag left for " + zeroText + ".");
	}

	private static double coinPosition(double coins) {
		if (coins < 1000) return 0;
		return Math.min(1, 0.02 + 0.98 * (Math.log10(coins) - 3) / 7);
	}

	private static double coinsAt(double pos) {
		if (pos < 0.02) return 0;
		double raw = Math.pow(10, 3 + (pos - 0.02) / 0.98 * 7);
		double step = Math.pow(10, Math.floor(Math.log10(raw)) - 1); // keep two digits: 1.2M, 35k
		return Math.round(raw / step) * step;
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
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		// Panel with a thin gold line under the header.
		rounded(g, x0, y0, panelW, PANEL_H, PANEL);
		g.text(font, Component.literal("SkyBlock Flipper").withStyle(s -> s.withBold(true)), x0 + 12, y0 + 11, ACCENT, false);
		int titleW = font.width(Component.literal("SkyBlock Flipper").withStyle(s -> s.withBold(true)));
		g.text(font, "v" + mod.version(), x0 + 18 + titleW, y0 + 11, FAINT, false);
		g.fillGradient(x0 + 10, y0 + 26, x0 + panelW - 10, y0 + 27, ACCENT, ACCENT);
		g.fill(x0 + 10 + panelW / 3, y0 + 26, x0 + panelW - 10, y0 + 27, CARD_EDGE);

		card(g, leftX, cardTop, colW, cardH, "LIVE FLIPPER");
		card(g, rightX, cardTop, colW, cardH, "ITEM INFO");
		g.text(font, "EXTRAS", rightX + 6, extrasY + 2, MUTED, false);
		g.fill(rightX + 6 + font.width("EXTRAS") + 5, extrasY + 6, rightX + colW - 6, extrasY + 7, CARD_EDGE);

		g.text(font, "Keys: menu " + mod.keyName(false) + ", open newest flip " + mod.keyName(true), x0 + 12, y0 + PANEL_H - 29, MUTED, false);
		g.text(font, "Sales history from sky.coflnet.com", x0 + 12, y0 + PANEL_H - 17, FAINT, false);
	}

	private void card(GuiGraphicsExtractor g, int x, int y, int w, int h, String title) {
		rounded(g, x, y, w, h, CARD_EDGE);
		rounded(g, x + 1, y + 1, w - 2, h - 2, CARD);
		g.fill(x + 6, y + 5, x + 8, y + 13, ACCENT);
		g.text(font, title, x + 12, y + 5, MUTED, false);
	}

	/** A rectangle with the four corner pixels cut off, which reads as slightly rounded. */
	private static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x + 1, y, x + w - 1, y + 1, color);
		g.fill(x, y + 1, x + w, y + h - 1, color);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
	}

	@Override
	public void removed() {
		settings.save();
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** A row with a name on the left and an on/off switch on the right. Click anywhere on the row. */
	private final class Toggle extends AbstractWidget {
		private final BooleanSupplier get;
		private final Consumer<Boolean> set;

		Toggle(int x, int y, int w, String name, BooleanSupplier get, Consumer<Boolean> set, String tip) {
			super(x, y, w, TOGGLE_H, Component.literal(name));
			this.get = get;
			this.set = set;
			setTooltip(Tooltip.create(Component.literal(tip)));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			set.accept(!get.getAsBoolean());
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean on = get.getAsBoolean();
			int x = getX(), y = getY(), w = getWidth();
			if (isHoveredOrFocused()) rounded(g, x - 3, y, w + 6, TOGGLE_H - 1, ROW_HOVER);
			g.text(font, getMessage(), x, y + 5, on ? TEXT : MUTED, false);
			int sx = x + w - 22, sy = y + 4;
			rounded(g, sx, sy, 22, 10, on ? ON : OFF_TRACK);
			rounded(g, on ? sx + 13 : sx + 1, sy + 1, 8, 8, KNOB);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	/** A name and value on one line with a thin track under it. Click or drag along the row. */
	private final class Slider extends AbstractWidget {
		private final DoubleFunction<String> text;
		private final DoubleConsumer apply;
		private double pos;

		Slider(int x, int y, int w, String name, double pos, DoubleFunction<String> text, DoubleConsumer apply, String tip) {
			super(x, y, w, SLIDER_H, Component.literal(name));
			this.pos = pos;
			this.text = text;
			this.apply = apply;
			setTooltip(Tooltip.create(Component.literal(tip)));
		}

		private void moveTo(double mouseX) {
			pos = Math.max(0, Math.min(1, (mouseX - getX() - 2) / (getWidth() - 4.0)));
			apply.accept(pos);
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			moveTo(event.x());
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double dx, double dy) {
			moveTo(event.x());
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth();
			if (isHoveredOrFocused()) rounded(g, x - 3, y, w + 6, SLIDER_H - 1, ROW_HOVER);
			String value = text.apply(pos);
			g.text(font, getMessage(), x, y + 3, TEXT, false);
			g.text(font, value, x + w - font.width(value), y + 3, pos <= 0 ? MUTED : ACCENT, false);
			int ty = y + 15;
			int knob = x + 2 + (int) Math.round(pos * (w - 4));
			g.fill(x, ty, x + w, ty + 2, OFF_TRACK);
			g.fill(x, ty, knob, ty + 2, ACCENT);
			rounded(g, knob - 2, ty - 3, 5, 8, KNOB);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	/** A flat button: filled gold when it is the main action, outlined otherwise. */
	private final class FlatButton extends AbstractWidget {
		private final boolean primary;
		private final Runnable action;

		FlatButton(int x, int y, int w, int h, String label, boolean primary, Runnable action) {
			super(x, y, w, h, Component.literal(label));
			this.primary = primary;
			this.action = action;
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			action.run();
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			boolean hot = isHoveredOrFocused();
			if (primary) {
				rounded(g, x, y, w, h, hot ? 0xFFFFCB5C : ACCENT);
			} else {
				rounded(g, x, y, w, h, hot ? ACCENT : CARD_EDGE);
				rounded(g, x + 1, y + 1, w - 2, h - 2, CARD);
			}
			int color = primary ? 0xFF1A1405 : hot ? ACCENT : TEXT;
			g.text(font, getMessage(), x + (w - font.width(getMessage())) / 2, y + (h - 8) / 2, color, false);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}
}
