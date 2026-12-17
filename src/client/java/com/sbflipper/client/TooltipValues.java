package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.Fees;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.PriceBook;
import com.sbflipper.core.SalesHistory;
import com.sbflipper.core.Settings;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Adds the "Value:" line, the sold count and the price change to item descriptions. */
final class TooltipValues {
	// The game asks for the same tooltip every frame while you hover, so remember the last answer.
	private CustomData lastData;
	private PriceBook lastBook;
	private int lastCount;
	private boolean lastShift;
	private String lastName;
	private int lastHistoryVersion;
	private int lastFlags;
	private double lastListed;
	private List<Component> lastLines = List.of();

	void append(ItemStack stack, List<Component> tooltip, PriceBook book, boolean loading, boolean shift,
				Settings settings, SalesHistory history) {
		if (stack.isEmpty()) return;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || data.isEmpty()) return;
		String name = stack.getHoverName().getString();
		AhScanner.Listed listed = AhScanner.listed(stack);
		double price = listed != null && listed.bin() ? listed.price() : Double.NaN;
		int flags = (settings.showSold ? 1 : 0) | (settings.showVolatility ? 2 : 0);
		if (data != lastData || book != lastBook || stack.getCount() != lastCount || shift != lastShift || !name.equals(lastName)
				|| history.version() != lastHistoryVersion || flags != lastFlags || Double.compare(price, lastListed) != 0) {
			lastHistoryVersion = history.version();
			lastFlags = flags;
			lastData = data;
			lastBook = book;
			lastCount = stack.getCount();
			lastShift = shift;
			lastName = name;
			lastListed = price;
			lastLines = build(data, stack.getCount(), name, book, loading, shift, settings, history, price);
		}
		tooltip.addAll(lastLines);
	}

	/**
	 * @param listedPrice the BIN price this item is listed at when you look at it in the auction house, else NaN
	 */
	static List<Component> build(CustomData data, int count, String name, PriceBook book, boolean loading, boolean shift,
								 Settings settings, SalesHistory history, double listedPrice) {
		ItemInfo info = ItemInfo.parse(NbtConvert.toMap(data.copyTag()), count, name);
		if (info == null) return List.of();
		if (book == null) {
			return loading ? List.of(Component.literal("Value: loading prices...").withStyle(ChatFormatting.DARK_GRAY)) : List.of();
		}
		PriceBook.Sold sold = history.peekSold(info);
		PriceBook.Valuation v = book.value(info, null, sold, listedPrice);
		// Auction items: look up what similar copies sold for. The tooltip redraws when the answer arrives.
		boolean auctionItem = v == null ? book.bazaar().get(info.key()) == null : v.source().equals("AH");
		if (auctionItem && sold == null) history.sold(info);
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
		if (v.source().equals("AH") && !Double.isNaN(listedPrice) && listedPrice > 0) {
			double profit = Fees.netFromBin(v.total()) - listedPrice;
			if (profit > 0) {
				out.add(Component.literal("Flip: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal("+" + Coins.format(profit) + " (" + Math.round(profit / listedPrice * 100) + "%)")
								.withStyle(ChatFormatting.GREEN))
						.append(Component.literal(" after AH fees").withStyle(ChatFormatting.DARK_GRAY)));
			} else {
				out.add(Component.literal("Flip: no profit at this price").withStyle(ChatFormatting.DARK_GRAY));
			}
		}
		PriceBook.Estimate est = v.estimate();
		if (v.source().equals("AH") && est != null) {
			if (shift) {
				if (!Double.isNaN(est.similar())) {
					String how = est.matchAdded() > 0 ? " + " + Coins.format(est.matchAdded()) + " missing upgrades" : " same or better upgrades";
					out.add(line("Closest BIN", est.matchPrice()).append(Component.literal(how).withStyle(ChatFormatting.DARK_GRAY)));
				} else {
					out.add(Component.literal("  None listed right now").withStyle(ChatFormatting.DARK_GRAY));
				}
				PriceBook.Sold s = est.sold();
				if (s != null && s.monthCount() > 0) {
					String week = s.weekCount() > 0 ? Coins.format(s.weekAvg() * count) + " week, " : "";
					out.add(Component.literal("  Similar sold: ").withStyle(ChatFormatting.DARK_GRAY)
							.append(Component.literal(week + Coins.format(s.monthAvg() * count) + " month").withStyle(ChatFormatting.GRAY))
							.append(Component.literal(" (" + s.monthCount() + " sales)").withStyle(ChatFormatting.DARK_GRAY)));
				}
				if (!Double.isNaN(est.networth()) && !v.lines().isEmpty()) {
					out.add(line("Plain BIN + upgrades", est.networth()));
					int shown = 0;
					double rest = 0;
					for (PriceBook.Line l : v.lines()) {
						if (shown < 6) {
							out.add(line("  " + l.label(), l.coins()));
							shown++;
						} else {
							rest += l.coins();
						}
					}
					if (rest > 0) out.add(line("  other upgrades", rest));
				}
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
							.append(Component.literal(String.format(Locale.US, "%,d", stats.soldMonth())).withStyle(ChatFormatting.AQUA)));
				}
				if (settings.showVolatility) {
					out.add(Component.literal("Price change: ").withStyle(ChatFormatting.GRAY)
							.append(Component.literal("(").withStyle(ChatFormatting.GRAY))
							.append(change(stats.dayChange()))
							.append(Component.literal(", ").withStyle(ChatFormatting.GRAY))
							.append(change(stats.weekChange()))
							.append(Component.literal(", ").withStyle(ChatFormatting.GRAY))
							.append(change(stats.monthChange()))
							.append(Component.literal(")").withStyle(ChatFormatting.GRAY)));
					if (shift) {
						out.add(Component.literal("  (since 1 day, 1 week, 1 month ago)").withStyle(ChatFormatting.DARK_GRAY));
					}
				}
			}
		}
		return out;
	}

	/** Green when the price went up since then, red when it went down, "?" when there were no sales to compare. */
	static Component change(double change) {
		if (Double.isNaN(change)) return Component.literal("?").withStyle(ChatFormatting.DARK_GRAY);
		double percent = change * 100;
		String text = Math.abs(percent) < 9.95 ? String.format(Locale.US, "%+.1f%%", percent) : String.format(Locale.US, "%+.0f%%", percent);
		if (Math.abs(percent) < 0.05) return Component.literal("0%").withStyle(ChatFormatting.GRAY);
		return Component.literal(text).withStyle(percent > 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	private static MutableComponent line(String label, double coins) {
		return Component.literal("  " + label + ": ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(Coins.format(coins)).withStyle(ChatFormatting.GRAY));
	}
}
