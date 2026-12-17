package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.PriceBook;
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
	private List<Component> lastLines = List.of();

	void append(ItemStack stack, List<Component> tooltip, PriceBook book, boolean loading, boolean shift) {
		if (stack.isEmpty()) return;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || data.isEmpty()) return;
		String name = stack.getHoverName().getString();
		if (data != lastData || book != lastBook || stack.getCount() != lastCount || shift != lastShift || !name.equals(lastName)) {
			lastData = data;
			lastBook = book;
			lastCount = stack.getCount();
			lastShift = shift;
			lastName = name;
			lastLines = build(data, stack.getCount(), name, book, loading, shift);
		}
		tooltip.addAll(lastLines);
	}

	static List<Component> build(CustomData data, int count, String name, PriceBook book, boolean loading, boolean shift) {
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
		return out;
	}

	private static Component line(String label, double coins) {
		return Component.literal("  " + label + ": ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(Coins.format(coins)).withStyle(ChatFormatting.GRAY));
	}
}
