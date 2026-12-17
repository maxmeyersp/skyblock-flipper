package com.sbflipper.client.qol;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * One row in the QoL section of the menu. Features describe their options with these records and the
 * menu draws them in its own style, so every row looks the same no matter which feature it belongs to.
 * Setters are called on the game thread while the menu is open; saving is up to the feature.
 */
public sealed interface QolOption {
	/** Name shown on the left of the row. */
	String name();

	/** Hover text explaining the option. */
	String tip();

	/** An on/off switch. */
	record Toggle(String name, String tip, BooleanSupplier get, Consumer<Boolean> set) implements QolOption {}

	/**
	 * A slider. The position runs from 0 (far left) to 1 (far right); the feature maps it to its own range.
	 *
	 * @param text what to show as the value for a position, e.g. pos -> Math.round(30 + pos * 80) + ""
	 */
	record Slider(String name, String tip, DoubleSupplier get, DoubleConsumer set, DoubleFunction<String> text) implements QolOption {}

	/**
	 * Pick one of a few named choices (shown as buttons side by side).
	 *
	 * @param labels short names of the choices, at most four
	 * @param get    index of the current choice
	 */
	record Choice(String name, String tip, List<String> labels, IntSupplier get, IntConsumer set) implements QolOption {}
}
