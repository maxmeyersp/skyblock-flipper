package com.sbflipper.client;

import com.sbflipper.core.Coins;
import com.sbflipper.core.Fees;
import com.sbflipper.core.FlipFinder;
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
		List<PriceBook.Sale> sales = history.peekSales(info);
		PriceBook.Valuation v = book.value(info, null, sales, listedPrice);
		// Auction items: look up what copies like it sold for. The tooltip redraws when the answer arrives.
		boolean auctionItem = v == null ? book.bazaar().get(info.key()) == null : v.source().equals("AH");
		if (auctionItem && sales == null) history.sales(info);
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
			// Same as the flipper: what it would realistically resell for, after fees.
			double profit = Fees.netFromBin(FlipFinder.resale(v.total(), listedPrice, FlipFinder.isChecked(v))) - listedPrice;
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
				if (!Double.isNaN(est.lbin())) {
					String listed = Math.abs(est.lbin() - est.lbinListed()) > est.lbinListed() * 0.005
							? ", listed " + Coins.format(est.lbinListed()) : "";
					out.add(line("Lowest similar BIN", est.lbin()).append(Component.literal(
							" (" + percent(est.lbinMatch()) + " match" + listed + ", " + est.lbinCount() + " listed)").withStyle(ChatFormatting.DARK_GRAY)));
				} else {
					out.add(Component.literal("  None listed right now").withStyle(ChatFormatting.DARK_GRAY));
				}
				if (!Double.isNaN(est.sold())) {
					out.add(line("Similar sold", est.sold()).append(Component.literal(
							" (avg of " + est.soldCount() + (est.soldCount() == 1 ? " sale, " : " sales, ") + percent(est.soldMatch()) + " match)")
							.withStyle(ChatFormatting.DARK_GRAY)));
				} else if (est.soldTotal() < 0 && !history.salesKnown(info)) {
					out.add(Component.literal("  Similar sold: loading...").withStyle(ChatFormatting.DARK_GRAY));
				} else {
					out.add(Component.literal("  Similar sold: no sales in 30 days").withStyle(ChatFormatting.DARK_GRAY));
				}
				if (!Double.isNaN(est.anchor())) {
					out.add(line("Plain copy + upgrades", est.anchor()).append(Component.literal(" (the yardstick)").withStyle(ChatFormatting.DARK_GRAY)));
				}
				if (!Double.isNaN(est.cap()) && est.cap() <= v.total() * 1.0001) {
					out.add(Component.literal("  Capped: one at least as good is listed at " + Coins.format(est.cap())).withStyle(ChatFormatting.DARK_GRAY));
				}
				// What this copy's upgrades are worth on this item, biggest first.
				if (!v.lines().isEmpty()) {
					out.add(Component.literal(est.weightSales() > 0
							? "  Upgrades, cost and worth here (from " + String.format(Locale.US, "%,d", est.weightSales()) + " sales):"
							: "  Upgrades, cost and worth here (typical for items at this price):").withStyle(ChatFormatting.DARK_GRAY));
					int shown = 0;
					for (PriceBook.Line l : v.lines()) {
						if (shown == 6) {
							out.add(Component.literal("   + " + (v.lines().size() - shown) + " more").withStyle(ChatFormatting.DARK_GRAY));
							break;
						}
						shown++;
						String worth = l.coins() > 0
								? Coins.format(l.coins()) + " -> " + Coins.format(l.worth()) + " (" + percent(l.worth() / l.coins()) + ")"
								: (l.worth() >= 0 ? "+" : "-") + Coins.format(Math.abs(l.worth()));
						out.add(Component.literal("   " + l.label() + ": ").withStyle(ChatFormatting.DARK_GRAY)
								.append(Component.literal(worth).withStyle(ChatFormatting.GRAY)));
					}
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

	private static String percent(double share) {
		return Math.round(share * 100) + "%";
	}

	private static MutableComponent line(String label, double coins) {
		return Component.literal("  " + label + ": ").withStyle(ChatFormatting.DARK_GRAY)
				.append(Component.literal(Coins.format(coins)).withStyle(ChatFormatting.GRAY));
	}
}
