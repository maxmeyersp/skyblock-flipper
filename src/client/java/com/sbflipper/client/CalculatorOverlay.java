package com.sbflipper.client;

import com.sbflipper.core.Calc;
import com.sbflipper.core.Settings;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * A calculator box at the middle of the right edge of the inventory, every chest-style menu (trade,
 * Bazaar, auction house, ...) and the sign screens where Hypixel asks you to type a price.
 * Click it, type a sum like "5m*3" and the answer shows underneath. Enter puts the answer in the box,
 * Escape (or clicking elsewhere) gives the keyboard back to the game.
 */
final class CalculatorOverlay {
	private static final int KEY_ESCAPE = 256;
	private static final int KEY_ENTER = 257;
	private static final int KEY_NUMPAD_ENTER = 335;

	/** Kept between screens, so your sum survives clicking through menus. */
	private static String lastText = "";

	private CalculatorOverlay() {}

	static void register(Settings settings, Runnable openMenu) {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			try {
				boolean menu = screen instanceof AbstractContainerScreen<?>;
				if (settings.calculator && (menu || screen instanceof AbstractSignEditScreen)) attach(screen, width, height);
				// The player's own inventory also gets a button for the mod's menu.
				if (screen instanceof InventoryScreen) {
					Screens.getWidgets(screen).add(Button.builder(Component.literal("SB Flipper"), b -> openMenu.run())
							.bounds(4, 4, 62, 20).build());
				}
			} catch (Throwable t) {
				SbFlipperClient.warnOnce("calculator", t);
			}
		});
	}

	private static void attach(Screen screen, int width, int height) {
		var font = Screens.getFont(screen);
		// Middle of the right edge. Menus are 176 wide and centred, so on a small window the box
		// shrinks to stay clear of them.
		int w = Math.max(70, Math.min(130, (width - 176) / 2 - 8));
		int x = width - w - 4;
		int y = height / 2 - 14;
		EditBox box = new EditBox(font, x, y, w, 16, Component.literal("Calculator"));
		box.setMaxLength(120);
		box.setHint(Component.literal("Calc: 5m*3").withStyle(ChatFormatting.DARK_GRAY));
		StringWidget answer = new StringWidget(x, y + 19, w, 10, Component.empty(), font);
		box.setResponder(text -> {
			lastText = text;
			answer.setMessage(fit(text, font, w));
		});
		box.setValue(lastText);
		answer.setMessage(fit(lastText, font, w));
		Screens.getWidgets(screen).add(box);
		Screens.getWidgets(screen).add(answer);

		ScreenKeyboardEvents.allowKeyPress(screen).register((s, key) -> {
			if (!box.isFocused()) return true;
			if (key.key() == KEY_ESCAPE) {
				unfocus(s, box);
			} else if (key.key() == KEY_ENTER || key.key() == KEY_NUMPAD_ENTER) {
				try {
					double v = Calc.eval(box.getValue());
					box.setValue(v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf((long) v)
							: String.format(Locale.ROOT, "%.4f", v));
				} catch (IllegalArgumentException ignored) {
				}
			} else {
				box.keyPressed(key);
			}
			return false; // while typing, keys like E must not close the inventory
		});
		// Typed letters go to the box, not to the sign or menu behind it.
		ScreenKeyboardEvents.allowCharType(screen).register((s, typed) -> {
			if (!box.isFocused()) return true;
			box.charTyped(typed);
			return false;
		});
		ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
			if (box.isFocused() && !box.isMouseOver(click.x(), click.y())) unfocus(s, box);
			return true;
		});
	}

	private static void unfocus(Screen screen, EditBox box) {
		box.setFocused(false);
		if (screen.getFocused() == box) screen.setFocused(null);
	}

	/** The answer, shortened to "= 1.5M" when the long form doesn't fit under the box. */
	private static Component fit(String text, net.minecraft.client.gui.Font font, int width) {
		Component full = result(text);
		if (font.width(full) <= width || text == null || text.isBlank()) return full;
		try {
			return Component.literal("= " + com.sbflipper.core.Coins.format(Calc.eval(text))).withStyle(ChatFormatting.GREEN);
		} catch (IllegalArgumentException e) {
			return full;
		}
	}

	static Component result(String text) {
		if (text == null || text.isBlank()) return Component.empty();
		try {
			return Component.literal("= " + Calc.describe(Calc.eval(text))).withStyle(ChatFormatting.GREEN);
		} catch (IllegalArgumentException e) {
			return Component.literal("= ?").withStyle(ChatFormatting.DARK_GRAY);
		}
	}
}
