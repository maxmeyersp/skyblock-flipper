package com.sbflipper.core;

import java.util.Map;

/**
 * A way to make an item.
 *
 * @param output        price key of what you get
 * @param outputName    readable name (colour codes removed)
 * @param outputCount   how many you get per craft
 * @param inputs        price key -> amount needed
 * @param forge         true for Dwarven Forge recipes, false for crafting table recipes
 * @param durationSec   forge time in seconds (0 for crafting)
 * @param requirement   unlock needed, e.g. "Requires: Diamond VII" (may be empty)
 */
public record Recipe(String output, String outputName, int outputCount, Map<String, Double> inputs,
					 boolean forge, long durationSec, String requirement) {}
