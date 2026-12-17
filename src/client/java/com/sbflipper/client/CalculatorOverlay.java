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
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * A calculator box in the top-left corner of the inventory and every chest-style menu.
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

	static void register(Settings settings) {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!settings.calculator || !(screen instanceof AbstractContainerScreen<?>)) return;
			try {
				attach(screen);
			} catch (Throwable t) {
				SbFlipperClient.warnOnce("calculator", t);
			}
		});
	}

	private static void attach(Screen screen) {
		var font = Screens.getFont(screen);
		EditBox box = new EditBox(font, 4, 4, 130, 16, Component.literal("Calculator"));
		box.setMaxLength(120);
		box.setHint(Component.literal("Calc: 5m*3").withStyle(ChatFormatting.DARK_GRAY));
		StringWidget answer = new StringWidget(4, 23, 260, 10, Component.empty(), font);
		box.setResponder(text -> {
			lastText = text;
			answer.setMessage(result(text));
		});
		box.setValue(lastText);
		answer.setMessage(result(lastText));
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
		ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
			if (box.isFocused() && !box.isMouseOver(click.x(), click.y())) unfocus(s, box);
			return true;
		});
	}

	private static void unfocus(Screen screen, EditBox box) {
		box.setFocused(false);
		if (screen.getFocused() == box) screen.setFocused(null);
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
