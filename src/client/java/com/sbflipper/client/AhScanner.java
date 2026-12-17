package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.Fees;
import com.sbflipper.core.FlipFinder;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.PriceBook;
import com.sbflipper.core.SalesHistory;
import com.sbflipper.core.Settings;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auction house page scanner. While you browse the auction house, every Buy It Now listing on the
 * page is priced the moment it appears and the underpriced ones get a green frame. Hover one for the
 * numbers. Nothing is clicked or bought for you: this only marks what is already on your screen.
 */
final class AhScanner {
	/** A price read from an auction listing's description. */
	record Listed(double price, boolean bin) {}

	/** @param passes true if the listing gets through your flip filters */
	private record Mark(PriceBook book, int historyVersion, double profit, boolean passes) {}

	private static final Pattern BIN = Pattern.compile("Buy it now: ([\\d,]+) coins");
	private static final Pattern BID = Pattern.compile("(?:Starting bid|Top bid): ([\\d,]+) coins");
	private static final int FRAME = 0xFF4CE06A, FILL = 0x804CE06A, TEXT = 0xFF4CE06A;
	private static final Field LEFT = field("leftPos"), TOP = field("topPos");

	private static final Map<ItemStack, Mark> MARKS = new IdentityHashMap<>();
	/** How many listings were framed in the last drawn frame. Read by the automated game test. */
	static volatile int lastMarked;

	private AhScanner() {}

	static void register(Settings settings, Supplier<PriceBook> prices, SalesHistory history) {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> menu)) return;
			MARKS.clear();
			// Drawn as part of the screen (under the item icons and the hover text), not on top of everything.
			Screens.getWidgets(screen).add(new Overlay(menu, settings, prices, history));
		});
	}

	/** An invisible, click-through widget whose only job is to draw the frames at the right moment. */
	private static final class Overlay extends AbstractWidget {
		private final AbstractContainerScreen<?> menu;
		private final Settings settings;
		private final Supplier<PriceBook> prices;
		private final SalesHistory history;

		Overlay(AbstractContainerScreen<?> menu, Settings settings, Supplier<PriceBook> prices, SalesHistory history) {
			super(0, 0, 0, 0, Component.empty());
			this.menu = menu;
			this.settings = settings;
			this.prices = prices;
			this.history = history;
			this.active = false;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
			if (!settings.scanAuctions) {
				lastMarked = 0;
				return;
			}
			try {
				draw(menu, graphics, settings, prices.get(), history);
			} catch (Throwable t) {
				SbFlipperClient.warnOnce("auction page scanner", t);
			}
		}

		@Override
		public boolean isMouseOver(double x, double y) {
			return false;
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
		}
	}

	private static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, Settings settings, PriceBook book,
							 SalesHistory history) throws IllegalAccessException {
		if (book == null || LEFT == null || TOP == null) return;
		int left = LEFT.getInt(screen), top = TOP.getInt(screen);
		FlipFinder.Filters filters = settings.flipFilters();
		int marked = 0;
		double best = 0;
		if (MARKS.size() > 400) MARKS.clear();
		for (Slot slot : screen.getMenu().slots) {
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			Mark mark = MARKS.get(stack);
			if (mark == null || mark.book() != book || mark.historyVersion() != history.version()) {
				mark = evaluate(stack, book, history, filters);
				MARKS.put(stack, mark);
			}
			if (!mark.passes()) continue;
			int x = left + slot.x, y = top + slot.y;
			g.fill(x, y, x + 16, y + 16, FILL);
			g.outline(x - 1, y - 1, 18, 18, FRAME);
			marked++;
			best = Math.max(best, mark.profit());
		}
		lastMarked = marked;
		if (marked > 0) {
			String text = marked + (marked == 1 ? " underpriced listing" : " underpriced listings") + ", best +" + Coins.format(best);
			g.text(Screens.getFont(screen), text, left, top - 11, TEXT, true);
		}
	}

	private static Mark evaluate(ItemStack stack, PriceBook book, SalesHistory history, FlipFinder.Filters f) {
		Mark none = new Mark(book, history.version(), 0, false);
		Listed listed = listed(stack);
		if (listed == null || !listed.bin() || listed.price() <= 0) return none;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || data.isEmpty()) return none;
		ItemInfo info = ItemInfo.parse(NbtConvert.toMap(data.copyTag()), stack.getCount(), stack.getHoverName().getString());
		if (info == null) return none;
		PriceBook.Valuation v = book.value(info, null, history.peekSales(info), listed.price());
		if (v == null || !v.source().equals("AH") || v.comparables() < f.minListings()) return none;
		double profit = Fees.netFromBin(v.total()) - listed.price();
		boolean passes = profit >= Math.max(1, f.minProfit()) && profit / listed.price() >= f.minMargin()
				&& v.total() >= f.minValue() && listed.price() <= f.budget();
		return new Mark(book, history.version(), profit, passes);
	}

	/** Reads "Buy it now: 1,000,000 coins" (or the bid lines) from an auction listing's description. */
	static Listed listed(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return null;
		Listed bid = null;
		for (Component line : lore.lines()) {
			String text = line.getString();
			if (text.indexOf(':') < 0) continue;
			Matcher m = BIN.matcher(text);
			if (m.find()) return new Listed(Double.parseDouble(m.group(1).replace(",", "")), true);
			m = BID.matcher(text);
			if (m.find()) bid = new Listed(Double.parseDouble(m.group(1).replace(",", "")), false);
		}
		return bid;
	}

	/** The menu's position on screen. The game keeps these fields to itself, so they are read by name. */
	private static Field field(String name) {
		try {
			Field f = AbstractContainerScreen.class.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (ReflectiveOperationException | RuntimeException e) {
			SbFlipperClient.warnOnce("auction page scanner setup", e);
			return null;
		}
	}
}
