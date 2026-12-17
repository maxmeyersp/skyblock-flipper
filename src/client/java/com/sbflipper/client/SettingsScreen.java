package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.Settings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/** The mod's menu: every switch and flip filter in one place. Opened with K, /sbflip or the inventory button. */
final class SettingsScreen extends Screen {
	private static final int COLUMN = 150, GAP = 8, ROW = 22;

	private final SbFlipperClient mod;
	private final Settings settings;

	SettingsScreen(SbFlipperClient mod, Settings settings) {
		super(Component.literal("SkyBlock Flipper"));
		this.mod = mod;
		this.settings = settings;
	}

	@Override
	protected void init() {
		int left = width / 2 - COLUMN - GAP / 2;
		int right = width / 2 + GAP / 2;
		int y = Math.max(4, height / 2 - 112);

		label(Component.literal("SkyBlock Flipper " + mod.version()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), y);
		y += 16;

		toggle(left, y, "Live flip alerts", () -> settings.liveFlips, v -> settings.liveFlips = v,
				"Alerts you in chat when a newly listed auction is priced below its value. Click the alert to open the auction.");
		toggle(right, y, "Alert sound", () -> settings.liveSound, v -> settings.liveSound = v,
				"Plays a sound with each live flip alert.");
		y += ROW;

		label(Component.literal("Flip filters (live alerts and /sbflip ah)").withStyle(ChatFormatting.GRAY), y + 2);
		y += 12;
		addRenderableWidget(new CoinSlider(left, y, "Max price", "no limit", settings.flipBudget, v -> settings.flipBudget = v,
				"The most you want to pay for one item."));
		addRenderableWidget(new CoinSlider(right, y, "Min item value", "any", settings.flipMinValue, v -> settings.flipMinValue = v,
				"Ignore items worth less than this."));
		y += ROW;
		addRenderableWidget(new CoinSlider(left, y, "Min profit", "any", settings.flipMinProfit, v -> settings.flipMinProfit = v,
				"Smallest profit in coins, after auction house fees."));
		addRenderableWidget(new PercentSlider(right, y, settings.flipMinPercent, v -> settings.flipMinPercent = v));
		y += ROW;

		label(Component.literal("Item descriptions").withStyle(ChatFormatting.GRAY), y + 2);
		y += 12;
		toggle(left, y, "Item value", () -> settings.showValues, v -> settings.showValues = v,
				"Shows what an item is worth: Bazaar price, NPC price or an auction house estimate.");
		toggle(right, y, "Calculator box", () -> settings.calculator, v -> settings.calculator = v,
				"A calculator in the top-left of the inventory, trade, Bazaar and auction house menus and price signs.");
		y += ROW;
		toggle(left, y, "Sold in 30 days", () -> settings.showSold, v -> settings.showSold = v,
				"Auction items only: how many were sold on the auction house in the last 30 days.");
		toggle(right, y, "Volatility", () -> settings.showVolatility, v -> settings.showVolatility = v,
				"Auction items only: how jumpy the price is, as (this week, this month). 1 is calm, 10 is wild. "
						+ "A week far above the month can mean someone is manipulating the price.");
		y += ROW;

		label(Component.literal("Game").withStyle(ChatFormatting.GRAY), y + 2);
		y += 12;
		Button fps = Button.builder(onOff("FPS boost", settings.fpsBoost), b -> {
			if (settings.fpsBoost) FpsBoost.restore(minecraft, settings);
			else FpsBoost.apply(minecraft, settings);
			b.setMessage(onOff("FPS boost", settings.fpsBoost));
		}).bounds(left, y, COLUMN, 20).tooltip(Tooltip.create(Component.literal(
				"Switches the slowest video settings to their fastest values: fewer particles, no clouds or entity shadows, "
						+ "no smooth lighting, shorter render and entity distance, no VSync or FPS cap. "
						+ "Turning it off puts your old settings back."))).build();
		addRenderableWidget(fps);
		addRenderableWidget(Button.builder(Component.literal("Check for updates"), b -> {
			onClose();
			mod.checkForUpdate(true);
		}).bounds(right, y, COLUMN, 20).build());
		y += ROW + 2;

		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(width / 2 - 75, y, 150, 20).build());
		y += ROW;
		label(Component.literal("Sales history from sky.coflnet.com").withStyle(ChatFormatting.DARK_GRAY), y);
	}

	private void label(Component text, int y) {
		int w = font.width(text);
		addRenderableWidget(new StringWidget(width / 2 - w / 2, y, w, 10, text, font));
	}

	private void toggle(int x, int y, String name, BooleanSupplier get, Consumer<Boolean> set, String tip) {
		addRenderableWidget(Button.builder(onOff(name, get.getAsBoolean()), b -> {
			set.accept(!get.getAsBoolean());
			b.setMessage(onOff(name, get.getAsBoolean()));
		}).bounds(x, y, COLUMN, 20).tooltip(Tooltip.create(Component.literal(tip))).build());
	}

	private static MutableComponent onOff(String name, boolean on) {
		return Component.literal(name + ": ").append(Component.literal(on ? "ON" : "OFF")
				.withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED));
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

	/**
	 * A slider for coin amounts from 1k to 10B. It moves in powers of ten so small and huge amounts
	 * are both easy to hit; all the way left means "off".
	 */
	private static final class CoinSlider extends AbstractSliderButton {
		private static final double MIN_EXP = 3, MAX_EXP = 10;
		private final String name, zeroText;
		private final DoubleConsumer apply;

		CoinSlider(int x, int y, String name, String zeroText, double coins, DoubleConsumer apply, String tip) {
			super(x, y, COLUMN, 20, Component.empty(), toSlider(coins));
			this.name = name;
			this.zeroText = zeroText;
			this.apply = apply;
			setTooltip(Tooltip.create(Component.literal(tip + " Drag left for " + zeroText + ".")));
			updateMessage();
		}

		private static double toSlider(double coins) {
			if (coins < 1000) return 0;
			return Math.min(1, 0.02 + 0.98 * (Math.log10(coins) - MIN_EXP) / (MAX_EXP - MIN_EXP));
		}

		private double coins() {
			if (value < 0.02) return 0;
			double raw = Math.pow(10, MIN_EXP + (value - 0.02) / 0.98 * (MAX_EXP - MIN_EXP));
			double step = Math.pow(10, Math.floor(Math.log10(raw)) - 1); // keep two digits: 1.2M, 35k
			return Math.round(raw / step) * step;
		}

		@Override
		protected void updateMessage() {
			double c = coins();
			setMessage(Component.literal(name + ": " + (c <= 0 ? zeroText : Coins.format(c))));
		}

		@Override
		protected void applyValue() {
			apply.accept(coins());
		}
	}

	/** Minimum profit as a percentage of the price, 0 to 100. */
	private static final class PercentSlider extends AbstractSliderButton {
		private final DoubleConsumer apply;

		PercentSlider(int x, int y, double percent, DoubleConsumer apply) {
			super(x, y, COLUMN, 20, Component.empty(), Math.max(0, Math.min(1, percent / 100.0)));
			this.apply = apply;
			setTooltip(Tooltip.create(Component.literal("Smallest profit as a percentage of the price. 20% means a 10M item must make at least 2M.")));
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal("Min profit %: " + Math.round(value * 100) + "%"));
		}

		@Override
		protected void applyValue() {
			apply.accept(Math.round(value * 100));
		}
	}
}
