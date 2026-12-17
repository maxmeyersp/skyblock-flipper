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

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * What every page of the mod's menu shares: one dark panel, the header, and the flat switches, sliders
 * and buttons. Everything is drawn by the mod itself so it looks the same in any resource pack.
 */
abstract class PanelScreen extends Screen {
	// Colours (ARGB).
	static final int PANEL = 0xF2101319, CARD = 0xFF181D26, CARD_EDGE = 0xFF252C38, ROW_HOVER = 0xFF202733;
	static final int TEXT = 0xFFE8ECF2, MUTED = 0xFF8C96A6, FAINT = 0xFF5D6675;
	static final int ACCENT = 0xFFF5B83D, ON = 0xFF45D483, OFF_TRACK = 0xFF39414E, KNOB = 0xFFF4F6F9;
	static final int MONEY = 0xFF45D483, QOL = 0xFF4CC3F5;

	static final int TOGGLE_H = 18, SLIDER_H = 22, CHOICE_H = 31;

	protected final SbFlipperClient mod;
	protected final Settings settings;
	/** The page to go back to, or null for the main menu. */
	protected final Screen parent;
	private final String section;
	private final int panelHeight;
	protected int x0, y0, panelW, colW, leftX, rightX, cardTop;

	/**
	 * @param section name shown after the title ("$$$", "QoL"), or null on the main menu
	 */
	PanelScreen(SbFlipperClient mod, Settings settings, Screen parent, String section, int panelHeight) {
		super(Component.literal("SkyBlock Flipper"));
		this.mod = mod;
		this.settings = settings;
		this.parent = parent;
		this.section = section;
		this.panelHeight = panelHeight;
	}

	@Override
	protected void init() {
		panelW = Math.min(width - 12, 404);
		x0 = (width - panelW) / 2;
		y0 = Math.max(2, (height - panelHeight) / 2);
		colW = (panelW - 30) / 2;
		leftX = x0 + 10;
		rightX = leftX + colW + 10;
		cardTop = y0 + 30;
		addRenderableWidget(new FlatButton(x0 + panelW - 60, y0 + 7, 50, 16, parent == null ? "Done" : "Back", true, this::onClose));
		build();
	}

	/** Adds this page's widgets. */
	protected abstract void build();

	/** Draws this page's cards and labels (behind the widgets). */
	protected abstract void drawPage(GuiGraphicsExtractor g);

	protected int panelBottom() {
		return y0 + panelHeight;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractBackground(g, mouseX, mouseY, delta);
		// Panel with a thin gold line under the header.
		rounded(g, x0, y0, panelW, panelHeight, PANEL);
		Component title = Component.literal("SkyBlock Flipper").withStyle(s -> s.withBold(true));
		g.text(font, title, x0 + 12, y0 + 11, ACCENT, false);
		int x = x0 + 18 + font.width(title);
		if (section == null) {
			g.text(font, "v" + mod.version(), x, y0 + 11, FAINT, false);
		} else {
			g.text(font, "/", x, y0 + 11, FAINT, false);
			g.text(font, section, x + 10, y0 + 11, TEXT, false);
		}
		g.fill(x0 + 10, y0 + 26, x0 + panelW - 10, y0 + 27, CARD_EDGE);
		g.fill(x0 + 10, y0 + 26, x0 + 10 + panelW / 3, y0 + 27, ACCENT);
		drawPage(g);
	}

	protected void card(GuiGraphicsExtractor g, int x, int y, int w, int h, String title) {
		rounded(g, x, y, w, h, CARD_EDGE);
		rounded(g, x + 1, y + 1, w - 2, h - 2, CARD);
		if (title != null) {
			g.fill(x + 6, y + 5, x + 8, y + 13, ACCENT);
			g.text(font, title, x + 12, y + 5, MUTED, false);
		}
	}

	/** A rectangle with the four corner pixels cut off, which reads as slightly rounded. */
	static void rounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x + 1, y, x + w - 1, y + 1, color);
		g.fill(x, y + 1, x + w, y + h - 1, color);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, color);
	}

	protected int toggle(int x, int y, int w, String name, BooleanSupplier get, Consumer<Boolean> set, String tip) {
		addRenderableWidget(new Toggle(x, y, w, name, get, set, tip));
		return y + TOGGLE_H;
	}

	protected int slider(int x, int y, int w, String name, double pos, DoubleFunction<String> text, DoubleConsumer apply, String tip) {
		addRenderableWidget(new Slider(x, y, w, name, pos, text, apply, tip));
		return y + SLIDER_H;
	}

	protected int choice(int x, int y, int w, String name, List<String> labels, IntSupplier get, IntConsumer set, String tip) {
		addRenderableWidget(new Choice(x, y, w, name, labels, get, set, tip));
		return y + CHOICE_H;
	}

	/** A slider for coin amounts from 1k to 10B, in powers of ten; all the way left means "off". */
	protected int coins(int x, int y, int w, String name, String zeroText, double coins, DoubleConsumer apply, String tip) {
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

	/** Escape or Back returns to the main menu; from the main menu it closes. */
	@Override
	public void onClose() {
		if (parent != null) minecraft.gui.setScreen(parent);
		else super.onClose();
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
	protected final class Toggle extends AbstractWidget {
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
	protected final class Slider extends AbstractWidget {
		private final DoubleFunction<String> text;
		private final DoubleConsumer apply;
		private double pos;

		Slider(int x, int y, int w, String name, double pos, DoubleFunction<String> text, DoubleConsumer apply, String tip) {
			super(x, y, w, SLIDER_H, Component.literal(name));
			this.pos = Math.max(0, Math.min(1, pos));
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

	/** A name with a few choices under it, side by side; the current one is filled in. */
	protected final class Choice extends AbstractWidget {
		private final List<String> labels;
		private final IntSupplier get;
		private final IntConsumer set;

		Choice(int x, int y, int w, String name, List<String> labels, IntSupplier get, IntConsumer set, String tip) {
			super(x, y, w, CHOICE_H, Component.literal(name));
			this.labels = labels;
			this.get = get;
			this.set = set;
			setTooltip(Tooltip.create(Component.literal(tip)));
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			if (event.y() < getY() + 13) return;
			int index = (int) ((event.x() - getX()) * labels.size() / getWidth());
			set.accept(Math.max(0, Math.min(labels.size() - 1, index)));
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			int x = getX(), y = getY(), w = getWidth(), n = labels.size();
			g.text(font, getMessage(), x, y + 3, TEXT, false);
			int current = get.getAsInt();
			rounded(g, x, y + 14, w, 15, OFF_TRACK);
			for (int i = 0; i < n; i++) {
				int sx = x + w * i / n, ex = x + w * (i + 1) / n;
				boolean hot = isHovered() && mouseY >= y + 14 && mouseX >= sx && mouseX < ex;
				if (i == current) rounded(g, sx + 1, y + 15, ex - sx - 2, 13, ACCENT);
				else if (hot) rounded(g, sx + 1, y + 15, ex - sx - 2, 13, ROW_HOVER);
				String label = labels.get(i);
				g.text(font, label, sx + (ex - sx - font.width(label)) / 2, y + 18, i == current ? 0xFF1A1405 : hot ? TEXT : MUTED, false);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}

	/** A flat button: filled gold when it is the main action, outlined otherwise. */
	protected final class FlatButton extends AbstractWidget {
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

	/** A big tile on the main menu that opens one section. */
	protected final class Tile extends AbstractWidget {
		private final String title;
		private final List<String> lines;
		private final int color;
		private final Runnable action;

		Tile(int x, int y, int w, int h, String title, List<String> lines, int color, Runnable action) {
			super(x, y, w, h, Component.literal(title));
			this.title = title;
			this.lines = lines;
			this.color = color;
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
			rounded(g, x, y, w, h, hot ? color : CARD_EDGE);
			rounded(g, x + 1, y + 1, w - 2, h - 2, hot ? ROW_HOVER : CARD);
			g.fill(x + 1, y + 1, x + w - 1, y + 3, color);
			// The section name, three times the normal text size.
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x + w / 2f, y + 14);
			pose.scale(3, 3);
			g.text(font, title, -font.width(title) / 2, 0, color, false);
			pose.popMatrix();
			int ty = y + 46;
			for (String line : lines) {
				g.text(font, line, x + (w - font.width(line)) / 2, ty, hot ? TEXT : MUTED, false);
				ty += 11;
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			defaultButtonNarrationText(out);
		}
	}
}
