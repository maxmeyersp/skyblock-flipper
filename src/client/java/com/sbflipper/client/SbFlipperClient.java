package com.sbflipper.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.sbflipper.core.Coins;
import com.sbflipper.core.CraftFinder;
import com.sbflipper.core.FlipFinder;
import com.sbflipper.core.Market;
import com.sbflipper.core.Settings;
import com.sbflipper.core.Updater;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client entry point. Adds the /sbflip command.
 *
 * Everything here only reads public price data and prints it in chat. Nothing is bought,
 * bid on or clicked automatically: that would break Hypixel's rules.
 */
public class SbFlipperClient implements ClientModInitializer {
	private Market market;
	private Settings settings;
	private Updater updater;
	private boolean checkedForUpdate;

	@Override
	public void onInitializeClient() {
		Path config = FabricLoader.getInstance().getConfigDir();
		settings = Settings.load(config.resolve("sbflipper.json"));
		market = new Market(config.resolve("sbflipper"));

		ModContainer mod = FabricLoader.getInstance().getModContainer("sbflipper").orElseThrow();
		String version = mod.getMetadata().getVersion().getFriendlyString();
		Path jar = mod.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH
				? mod.getOrigin().getPaths().stream().filter(p -> p.toString().endsWith(".jar")).findFirst().orElse(null)
				: null;
		updater = new Updater(version, jar, config.resolve("sbflipper").resolve("update"));
		updater.cleanup();

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> register(dispatcher));
		// Look for a new version once per game session, the first time you join a world or server.
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (checkedForUpdate || !settings.checkForUpdates) return;
			checkedForUpdate = true;
			checkForUpdate(false);
		});
	}

	private void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(literal("sbflip")
				.executes(this::help)
				.then(literal("help").executes(this::help))
				.then(literal("crafts")
						.executes(c -> crafts(c, false, settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> crafts(c, false, IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("forge")
						.executes(c -> crafts(c, true, settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> crafts(c, true, IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("ah")
						.executes(c -> flips(c, settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> flips(c, IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("budget")
						.executes(c -> showSettings(c))
						.then(argument("coins", StringArgumentType.word())
								.executes(c -> setCoins(c, "budget"))))
				.then(literal("minprofit")
						.executes(c -> showSettings(c))
						.then(argument("coins", StringArgumentType.word())
								.executes(c -> setCoins(c, "minprofit"))))
				.then(literal("update").executes(c -> {
					installUpdate();
					return 1;
				}))
				.then(literal("version").executes(c -> {
					checkForUpdate(true);
					return 1;
				}))
				.then(literal("refresh").executes(c -> {
					market.clear();
					c.getSource().sendFeedback(prefix().append("Cleared cached prices and recipes."));
					return 1;
				})));
	}

	private int help(CommandContext<FabricClientCommandSource> c) {
		FabricClientCommandSource s = c.getSource();
		s.sendFeedback(prefix().append(Component.literal("SkyBlock Flipper commands").withStyle(ChatFormatting.BOLD)));
		s.sendFeedback(line("/sbflip crafts [n]", "most profitable crafts (bazaar & AH prices)"));
		s.sendFeedback(line("/sbflip forge [n]", "best Dwarven Forge recipes (hover for forge time)"));
		s.sendFeedback(line("/sbflip ah [n]", "auction house BIN flips; click one to open it"));
		s.sendFeedback(line("/sbflip budget <coins>", "most you want to spend, e.g. 5m (0 = no limit)"));
		s.sendFeedback(line("/sbflip minprofit <coins>", "smallest AH flip profit to show, e.g. 200k"));
		s.sendFeedback(line("/sbflip refresh", "re-download prices and recipes"));
		s.sendFeedback(line("/sbflip version", "your version, and check for updates"));
		s.sendFeedback(line("/sbflip update", "download the newest version (applies on restart)"));
		return 1;
	}

	private int crafts(CommandContext<FabricClientCommandSource> c, boolean forge, int count) {
		say(prefix().append(forge ? "Pricing forge recipes..." : "Pricing crafts... (first run downloads recipes, ~20s)")
				.withStyle(ChatFormatting.GRAY));
		CompletableFuture.allOf(market.recipes(), market.bazaar(), market.auctions())
				.thenApply(v -> CraftFinder.find(market.recipes().join(), market.bazaar().join(),
						market.auctions().join(), forge, settings.craftFilters()))
				.whenComplete((results, err) -> {
					if (err != null) {
						fail(err);
						return;
					}
					showCrafts(results, forge, count);
				});
		return 1;
	}

	private void showCrafts(List<CraftFinder.Result> results, boolean forge, int count) {
		if (results.isEmpty()) {
			say(prefix().append("No profitable " + (forge ? "forge recipes" : "crafts") + " found with your settings."));
			return;
		}
		say(prefix().append(Component.literal(forge ? "Top forge recipes (profit per item)" : "Top crafts (profit per craft)")
				.withStyle(ChatFormatting.BOLD)));
		int i = 1;
		for (CraftFinder.Result r : results.subList(0, Math.min(count, results.size()))) {
			MutableComponent hover = Component.literal(r.recipe().outputName()).withStyle(ChatFormatting.YELLOW);
			hover.append(Component.literal("\nIngredients (insta-buy):").withStyle(ChatFormatting.GRAY));
			for (var e : r.costs().entrySet()) {
				hover.append(Component.literal("\n " + pretty(e.getKey()) + " x" + amount(r.recipe().inputs().get(e.getKey()))
						+ ": " + Coins.format(e.getValue())).withStyle(ChatFormatting.WHITE));
			}
			hover.append(Component.literal("\nCost: " + Coins.format(r.cost())).withStyle(ChatFormatting.RED));
			hover.append(Component.literal("\nSell " + r.recipe().outputCount() + " on " + r.soldOn() + " (after tax): "
					+ Coins.format(r.sellEach() * r.recipe().outputCount())).withStyle(ChatFormatting.GREEN));
			if (forge) hover.append(Component.literal("\nForge time: " + duration(r.recipe().durationSec())).withStyle(ChatFormatting.AQUA));
			if (!r.recipe().requirement().isBlank()) {
				hover.append(Component.literal("\n" + r.recipe().requirement()).withStyle(ChatFormatting.DARK_GRAY));
			}

			MutableComponent row = Component.literal(" " + i++ + ". ").withStyle(ChatFormatting.DARK_GRAY)
					.append(Component.literal(r.recipe().outputName()).withStyle(ChatFormatting.YELLOW))
					.append(Component.literal(" +" + Coins.format(r.profit())).withStyle(ChatFormatting.GREEN))
					.append(Component.literal(forge ? " (" + Coins.format(r.profitPerHour()) + "/h)" : "").withStyle(ChatFormatting.AQUA))
					.append(Component.literal(" cost " + Coins.format(r.cost()) + ", " + percent(r.margin()) + ", " + r.soldOn())
							.withStyle(ChatFormatting.GRAY));
			say(row.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover))));
		}
		say(Component.literal(" Hover a line for the ingredient list.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}

	private int flips(CommandContext<FabricClientCommandSource> c, int count) {
		say(prefix().append("Scanning the auction house... (a few seconds)").withStyle(ChatFormatting.GRAY));
		market.auctions()
				.thenApply(a -> FlipFinder.find(a, settings.flipFilters()))
				.whenComplete((flips, err) -> {
					if (err != null) {
						fail(err);
						return;
					}
					showFlips(flips, count);
				});
		return 1;
	}

	private void showFlips(List<FlipFinder.Flip> flips, int count) {
		if (flips.isEmpty()) {
			say(prefix().append("No flips found with your budget and minimum profit."));
			return;
		}
		say(prefix().append(Component.literal("Top AH flips").withStyle(ChatFormatting.BOLD)));
		int i = 1;
		for (FlipFinder.Flip f : flips.subList(0, Math.min(count, flips.size()))) {
			MutableComponent hover = Component.literal(f.listing().name()).withStyle(ChatFormatting.YELLOW)
					.append(Component.literal("\nBuy at: " + Coins.format(f.listing().price())).withStyle(ChatFormatting.RED))
					.append(Component.literal("\nNext cheapest: " + Coins.format(f.resellAt())).withStyle(ChatFormatting.WHITE))
					.append(Component.literal("\nProfit after AH fees: " + Coins.format(f.profit())).withStyle(ChatFormatting.GREEN))
					.append(Component.literal("\n" + f.listings() + " listed right now").withStyle(ChatFormatting.GRAY));
			if (f.margin() > 1.0) {
				hover.append(Component.literal("\nUnusually cheap: it may be missing enchants, gems or upgrades"
						+ " the others have.").withStyle(ChatFormatting.RED));
			}
			hover
					.append(Component.literal("\nCheck the item yourself before buying!").withStyle(ChatFormatting.GOLD))
					.append(Component.literal("\nClick to open the auction").withStyle(ChatFormatting.AQUA));
			MutableComponent row = Component.literal(" " + i++ + ". ").withStyle(ChatFormatting.DARK_GRAY)
					.append(Component.literal(f.listing().name()).withStyle(tierColor(f.listing().tier())))
					.append(Component.literal(" " + Coins.format(f.listing().price()) + " -> " + Coins.format(f.resellAt()))
							.withStyle(ChatFormatting.GRAY))
					.append(Component.literal(" +" + Coins.format(f.profit())).withStyle(ChatFormatting.GREEN))
					.append(Component.literal(f.margin() > 1.0 ? " (!)" : "").withStyle(ChatFormatting.RED))
					.append(Component.literal(" [OPEN]").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
			say(row.withStyle(s -> s
					.withHoverEvent(new HoverEvent.ShowText(hover))
					.withClickEvent(new ClickEvent.RunCommand("/viewauction " + f.listing().uuid()))));
		}
		say(Component.literal(" Prices are up to a minute old, so good flips may already be gone.")
				.withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}

	private int setCoins(CommandContext<FabricClientCommandSource> c, String which) {
		String text = StringArgumentType.getString(c, "coins");
		double value;
		try {
			value = Coins.parse(text);
		} catch (NumberFormatException e) {
			c.getSource().sendError(Component.literal("Not a coin amount: " + text + " (try 500k, 2m or 1.5b)"));
			return 0;
		}
		if (which.equals("budget")) settings.flipBudget = value;
		else settings.flipMinProfit = value;
		settings.save();
		return showSettings(c);
	}

	private int showSettings(CommandContext<FabricClientCommandSource> c) {
		c.getSource().sendFeedback(prefix().append("Budget: " + (settings.flipBudget <= 0 ? "no limit" : Coins.format(settings.flipBudget))
				+ ", AH min profit: " + Coins.format(settings.flipMinProfit)));
		return 1;
	}

	// --- updates ---

	private void checkForUpdate(boolean verbose) {
		CompletableFuture.supplyAsync(() -> {
			try {
				return updater.latest();
			} catch (Exception e) {
				throw new RuntimeException("Couldn't check for updates: " + e.getMessage(), e);
			}
		}).whenComplete((release, err) -> {
			if (err != null) {
				if (verbose) fail(err);
				return;
			}
			if (updater.isNewer(release)) {
				MutableComponent msg = prefix()
						.append(Component.literal("Version " + release.version() + " is out (you have "
								+ updater.currentVersion() + "). ").withStyle(ChatFormatting.WHITE))
						.append(Component.literal("[Click to update]").withStyle(s -> s
								.withColor(ChatFormatting.GREEN).withBold(true)
								.withClickEvent(new ClickEvent.RunCommand("/sbflip update"))
								.withHoverEvent(new HoverEvent.ShowText(Component.literal(
										"What's new:\n" + shorten(release.notes()) + "\n\nClick to download. It installs when you restart the game.")))));
				say(msg);
			} else if (verbose) {
				say(prefix().append("You have version " + updater.currentVersion() + ", the newest one."));
			}
		});
	}

	private void installUpdate() {
		if (updater.hasPendingUpdate()) {
			say(prefix().append("The update is already downloaded. Restart the game to finish.").withStyle(ChatFormatting.GREEN));
			return;
		}
		say(prefix().append("Downloading the update...").withStyle(ChatFormatting.GRAY));
		CompletableFuture.supplyAsync(() -> {
			try {
				Updater.Release r = updater.latest();
				if (!updater.isNewer(r)) return null;
				if (!updater.canSelfInstall()) return r;
				updater.download(r);
				return r;
			} catch (Exception e) {
				throw new RuntimeException("Update failed: " + e.getMessage(), e);
			}
		}).whenComplete((r, err) -> {
			if (err != null) {
				fail(err);
			} else if (r == null) {
				say(prefix().append("You already have the newest version (" + updater.currentVersion() + ")."));
			} else if (!updater.hasPendingUpdate()) {
				say(prefix().append(Component.literal("Couldn't find the installed mod file, so download " + r.version()
						+ " yourself: ").append(Component.literal("[open download page]").withStyle(s -> s
						.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.OpenUrl(java.net.URI.create(r.pageUrl())))))));
			} else {
				say(prefix().append(Component.literal("Version " + r.version()
						+ " downloaded. Close and reopen the game to finish updating.").withStyle(ChatFormatting.GREEN)));
			}
		});
	}

	private static String shorten(String notes) {
		String n = notes == null ? "" : notes.strip();
		if (n.isEmpty()) return "(no notes)";
		return n.length() > 400 ? n.substring(0, 400) + "..." : n;
	}

	// --- chat helpers ---

	private static MutableComponent prefix() {
		return Component.literal("[SBFlip] ").withStyle(ChatFormatting.GOLD);
	}

	private static Component line(String cmd, String what) {
		return Component.literal(" " + cmd).withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(" - " + what).withStyle(ChatFormatting.GRAY));
	}

	/** Prints to chat from any thread. */
	private static void say(Component message) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player != null) mc.player.sendSystemMessage(message);
		});
	}

	private static void fail(Throwable err) {
		Throwable cause = err;
		while (cause.getCause() != null && cause != cause.getCause()) cause = cause.getCause();
		say(prefix().append(Component.literal("Something went wrong: " + cause.getMessage()).withStyle(ChatFormatting.RED)));
	}

	private static String pretty(String key) {
		String s = key.replace('_', ' ').toLowerCase(Locale.ROOT);
		StringBuilder b = new StringBuilder();
		for (String w : s.split(" ")) {
			if (w.isEmpty()) continue;
			b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
		}
		return b.toString().trim();
	}

	private static String amount(Double d) {
		if (d == null) return "?";
		return d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d);
	}

	private static String percent(double margin) {
		return String.format(Locale.ROOT, "%.0f%%", margin * 100);
	}

	private static String duration(long sec) {
		long h = sec / 3600, m = (sec % 3600) / 60;
		return h > 0 ? h + "h " + m + "m" : m + "m";
	}

	private static ChatFormatting tierColor(String tier) {
		return switch (tier) {
			case "UNCOMMON" -> ChatFormatting.GREEN;
			case "RARE" -> ChatFormatting.BLUE;
			case "EPIC" -> ChatFormatting.DARK_PURPLE;
			case "LEGENDARY" -> ChatFormatting.GOLD;
			case "MYTHIC" -> ChatFormatting.LIGHT_PURPLE;
			case "DIVINE" -> ChatFormatting.AQUA;
			case "SPECIAL", "VERY_SPECIAL" -> ChatFormatting.RED;
			default -> ChatFormatting.WHITE;
		};
	}
}
