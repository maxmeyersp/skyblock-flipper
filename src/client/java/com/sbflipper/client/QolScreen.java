package com.sbflipper.client;

import com.sbflipper.client.qol.QolOption;
import com.sbflipper.client.qol.QolOptions;
import com.sbflipper.core.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * The QoL section: how the game looks and feels, and performance. The look-and-feel rows come from
 * {@link QolOptions}; each feature describes its own options and this page draws them.
 */
final class QolScreen extends PanelScreen {
	private static final int CARD_H = 132;

	QolScreen(SbFlipperClient mod, Settings settings, Screen parent) {
		super(mod, settings, parent, "QoL", 190);
	}

	@Override
	protected void build() {
		// Left card: look and feel. If it fills up, the rest continues in the right card.
		int x = leftX + 6, w = colW - 12, y = cardTop + 16;
		int bottom = cardTop + CARD_H - 4;
		boolean right = false;
		for (QolOption option : QolOptions.options()) {
			int h = option instanceof QolOption.Toggle ? TOGGLE_H : option instanceof QolOption.Slider ? SLIDER_H : CHOICE_H;
			if (!right && y + h > bottom) {
				right = true;
				x = rightX + 6;
				y = cardTop + 16 + TOGGLE_H + 4; // under the FPS boost switch
			}
			if (y + h > bottom) break; // no room left on this page
			switch (option) {
				case QolOption.Toggle t -> y = toggle(x, y, w, t.name(), t.get(), t.set(), t.tip());
				case QolOption.Slider s -> y = slider(x, y, w, s.name(), s.get().getAsDouble(), s.text(), s.set(), s.tip());
				case QolOption.Choice c -> y = choice(x, y, w, c.name(), c.labels(), c.get(), c.set(), c.tip());
			}
		}

		// Right card: performance.
		toggle(rightX + 6, cardTop + 16, w, "FPS boost", () -> settings.fpsBoost, v -> {
			if (v) FpsBoost.apply(minecraft, settings);
			else FpsBoost.restore(minecraft, settings);
		}, "Switches the slowest video settings to their fastest values: fewer particles, no clouds or entity shadows, "
				+ "no smooth lighting, shorter render and entity distance, no VSync or FPS cap. "
				+ "Turning it off puts your old settings back.");
	}

	@Override
	protected void drawPage(GuiGraphicsExtractor g) {
		card(g, leftX, cardTop, colW, CARD_H, "LOOK AND FEEL");
		card(g, rightX, cardTop, colW, CARD_H, "PERFORMANCE");
		g.text(font, "Swing speed only changes the animation.", x0 + 12, panelBottom() - 17, FAINT, false);
	}

	@Override
	public void removed() {
		QolOptions.save();
		super.removed();
	}
}
