package com.sbflipper.client;

import com.sbflipper.core.Settings;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/**
 * The mod's main menu, opened with K, /sbflip or the inventory button. Two sections side by side:
 * $$$ (flipping and everything about coins) and QoL (look, feel and performance), with the update
 * button underneath.
 */
final class MainMenuScreen extends PanelScreen {
	private static final int TILE_H = 86;

	MainMenuScreen(SbFlipperClient mod, Settings settings) {
		super(mod, settings, null, null, 184);
	}

	@Override
	protected void build() {
		addRenderableWidget(new Tile(leftX, cardTop + 2, colW, TILE_H, "$$$",
				List.of("Live flips and filters", "Item values and sales", "AH highlights, calculator"), MONEY,
				() -> minecraft.gui.setScreen(new MoneyScreen(mod, settings, this))));
		addRenderableWidget(new Tile(rightX, cardTop + 2, colW, TILE_H, "QoL",
				List.of("Item physics, swing speed", "Field of view", "FPS boost"), QOL,
				() -> minecraft.gui.setScreen(new QolScreen(mod, settings, this))));

		int y = cardTop + TILE_H + 9;
		addRenderableWidget(new FlatButton(x0 + panelW / 2 - 70, y, 140, 18, "Check for updates", false, () -> {
			onClose();
			mod.checkForUpdate(true);
		}));
		toggle(x0 + panelW / 2 - 70, y + 22, 140, "Tell me about updates", () -> settings.checkForUpdates, v -> settings.checkForUpdates = v,
				"Checks for a new version when you join and offers a one-click update in chat.");
	}

	@Override
	protected void drawPage(GuiGraphicsExtractor g) {
		String keys = "Keys: menu " + mod.keyName(false) + ", open newest flip " + mod.keyName(true);
		g.text(font, keys, x0 + (panelW - font.width(keys)) / 2, panelBottom() - 14, FAINT, false);
	}
}
