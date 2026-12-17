package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.PriceBook;
import com.sbflipper.core.SalesHistory;
import com.sbflipper.core.Settings;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;

/** Adds a "Value:" line to item descriptions. */
final class TooltipValues {
	// The game asks for the same tooltip every frame while you hover, so remember the last answer.
	private CustomData lastData;
	private PriceBook lastBook;
	private int lastCount;
	private boolean lastShift;
	private String lastName;
	private int lastHistoryVersion;
	private int lastFlags;
	private List<Component> lastLines = List.of();

	void append(ItemStack stack, List<Component> tooltip, PriceBook book, boolean loading, boolean shift,
				Settings settings, SalesHistory history) {
		if (stack.isEmpty()) return;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || data.isEmpty()) return;
		String name = stack.getHoverName().getString();
		int flags = (settings.showSold ? 1 : 0) | (settings.showVolatility ? 2 : 0);
		if (data != lastData || book != lastBook || stack.getCount() != lastCount || shift != lastShift || !name.equals(lastName)
				|| history.version() != lastHistoryVersion || flags != lastFlags) {
			lastHistoryVersion = history.version();
			lastFlags = flags;
			lastData = data;
			lastBook = book;
			lastCount = stack.getCount();
			lastShift = shift;
			lastName = name;
			lastLines = build(data, stack.getCount(), name, book, loading, shift, settings, history);
		}
		tooltip.addAll(lastLines);
	}

	static List<Component> build(CustomData data, int count, String name, PriceBook book, boolean loading, boolean shift,
								 Settings settings, SalesHistory history) {
		ItemInfo info = ItemInfo.parse(NbtConvert.toMap(data.copyTag()), count, name);
		if (info == null) return List.of();
		if (book == null) {
			return loading ? List.of(Component.literal("Value: loading prices...").withStyle(ChatFormatting.DARK_GRAY)) : List.of();
		}
		PriceBook.Valuation v = book.value(info);
		if (v == null) return List.of();

		List<Component> out = new ArrayList<>();
		String each = count > 1 ? " (" + Coins.format(v.total() / count) + " each)" : "";
		String where = switch (v.source()) {
			case "Bazaar" -> "Bazaar sell";
			case "NPC" -> "NPC sell";
			default -> "AH estimate";
		};
		out.add(Component.literal("Value: ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(Coins.format(v.total())).withStyle(ChatFormatting.GOLD))
				.append(Component.literal(each + " " + where).withStyle(ChatFormatting.DARK_GRAY)));
		if (v.source().equals("Bazaar") && !Double.isNaN(v.bazaarBuy())) {
			out.add(Component.literal("Bazaar buy: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(Coins.format(v.bazaarBuy())).withStyle(ChatFormatting.YELLOW)));
		}
		if (v.source().equals("AH") && !v.lines().isEmpty()) {
			if (shift) {
				out.add(line(info.isPet() ? "Same pet, this level or higher" : "Lowest BIN", v.base()));
				int shown = 0;
				double rest = 0;
				for (PriceBook.Line l : v.lines()) {
					if (shown < 8) {
						out.add(line("+ " + l.label(), l.coins() * count));
						shown++;
					} else {
						rest += l.coins() * count;
					}
				}
				if (rest > 0) out.add(line("+ other upgrades", rest));
			} else {
				out.add(Component.literal("Hold Shift for the breakdown").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
			}
		}
		// Sales history: auction items only.
		if (v.source().equals("AH") && (settings.showSold || settings.showVolatility)) {
			SalesHistory.Stats stats = history.get(info.key());
			if (stats == null) {
				out.add(Component.literal("Sales history: loading...").withStyle(ChatFormatting.DARK_GRAY));
			} else if (stats.found()) {
				if (settings.showSold) {
					out.add(Component.literal("Sold in 30 days: ").withStyle(ChatFormatting.GRAY)
							.append(Component.literal(String.format(java.util.Locale.US, "%,d", stats.soldMonth())).withStyle(ChatFormatting.AQUA)));
				}
				if (settings.showVolatility) {
					var line = Component.literal("Volatility: ").withStyle(ChatFormatting.GRAY)
							.append(Component.literal("(").withStyle(ChatFormatting.GRAY))
							.append(score(stats.weekScore()))
							.append(Component.literal(", ").withStyle(ChatFormatting.GRAY))
							.append(score(stats.monthScore()))
							.append(Component.literal(")").withStyle(ChatFormatting.GRAY));
					if (stats.recentSpike()) line.append(Component.literal(" spike this week").withStyle(ChatFormatting.RED));
					out.add(line);
					if (shift) {
						out.add(Component.literal("  (this week, this month): 1 calm, 10 wild").withStyle(ChatFormatting.DARK_GRAY));
						if (stats.recentSpike()) {
							out.add(Component.literal("  Much jumpier than usual: possibly manipulated").withStyle(ChatFormatting.DARK_GRAY));
						}
					}
				}
			}
		}
		return out;
	}

	/** 1-3 green, 4-6 yellow, 7-10 red, "?" when there were too few sales to tell. */
	private static Component score(int score) {
		if (score <= 0) return Component.literal("?").withStyle(ChatFormatting.DARK_GRAY);
		ChatFormatting color = score <= 3 ? ChatFormatting.GREEN : score <= 6 ? ChatFormatting.YELLOW : ChatFormatting.RED;
		return Component.literal(String.valueOf(score)).withStyle(color);
	}

	private static Component line(String label, double coins) {
		return Component.literal("  " + label + ": ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(Coins.format(coins)).withStyle(ChatFormatting.GRAY));
	}
}
