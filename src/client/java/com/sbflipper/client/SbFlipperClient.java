package com.sbflipper.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.sbflipper.core.Calc;
import com.sbflipper.core.Coins;
import com.sbflipper.core.CraftFinder;
import com.sbflipper.core.FlipFinder;
import com.sbflipper.core.ItemInfo;
import com.sbflipper.core.MarketService;
import com.sbflipper.core.PriceBook;
import com.sbflipper.core.SalesHistory;
import com.sbflipper.core.Settings;
import com.sbflipper.core.Updater;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import static com.sbflipper.client.Chat.fail;
import static com.sbflipper.client.Chat.prefix;
import static com.sbflipper.client.Chat.say;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * Client entry point: item values in descriptions, the calculator box, the live flip alerts
 * and the /sbflip command.
 *
 * Everything here only reads public price data and shows it. Nothing is bought, bid on or
 * clicked automatically: that would break Hypixel's rules.
 */
public class SbFlipperClient implements ClientModInitializer {
	private static final Logger LOG = LoggerFactory.getLogger("sbflipper");
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

	private static SbFlipperClient instance;

	private MarketService market;
	private Settings settings;
	private Updater updater;
	private boolean checkedForUpdate;
	private final TooltipValues tooltips = new TooltipValues();
	private final SalesHistory history = new SalesHistory();
	private KeyMapping menuKey;
	private KeyMapping flipKey;
	/** Live flips not opened yet, newest first, for the "open newest flip" key. */
	private final java.util.concurrent.ConcurrentLinkedDeque<RecentFlip> recentFlips = new java.util.concurrent.ConcurrentLinkedDeque<>();

	private record RecentFlip(FlipFinder.Flip flip, long at) {}
	private volatile boolean openMenuNextTick;
	private volatile int openSection;

	/** Logs a problem once instead of every frame; a broken extra must never crash the game. */
	static void warnOnce(String what, Throwable t) {
		if (WARNED.add(what)) LOG.warn("SkyBlock Flipper: {} failed", what, t);
	}

	/** Current prices, or null while they are still loading. Used by the automated game test. */
	public static PriceBook currentPrices() {
		return instance == null ? null : instance.market.book();
	}

	/** For the automated game test: how many listings the auction page scanner framed in the last frame. */
	public static int markedListingsForTest() {
		return AhScanner.lastMarked;
	}

	/** For the automated game test: opens the menu (0 = main menu, 1 = $$$, 2 = QoL). */
	public static void openMenuForTest(int section) {
		if (instance == null) return;
		instance.openSection = section;
		instance.openMenuNextTick = true;
	}

	String version() {
		return updater.currentVersion();
	}

	/** The key currently bound to the menu or to "open newest flip", for display. */
	String keyName(boolean flip) {
		KeyMapping key = flip ? flipKey : menuKey;
		return key == null || key.isUnbound() ? "(not set)" : key.getTranslatedKeyMessage().getString();
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		com.sbflipper.client.qol.QolFeatures.init();
		Path config = FabricLoader.getInstance().getConfigDir();
		settings = Settings.load(config.resolve("sbflipper.json"));
		String cacheOverride = System.getProperty("sbflipper.cacheDir");
		Path cache = cacheOverride != null ? Path.of(cacheOverride) : config.resolve("sbflipper");
		market = new MarketService(cache, settings, this::announceFlip, history);
		market.start();

		ModContainer mod = FabricLoader.getInstance().getModContainer("sbflipper").orElseThrow();
		String version = mod.getMetadata().getVersion().getFriendlyString();
		Path jar = mod.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH
				? mod.getOrigin().getPaths().stream().filter(p -> p.toString().endsWith(".jar")).findFirst().orElse(null)
				: null;
		updater = new Updater(version, jar, config.resolve("sbflipper").resolve("update"));
		updater.cleanup();

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> register(dispatcher));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			market.setActive(shouldRun(client));
			// Look for a new version once per game session, the first time you join a world or server.
			if (checkedForUpdate || !settings.checkForUpdates) return;
			checkedForUpdate = true;
			checkForUpdate(false);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> market.setActive(false));

		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (!settings.showValues) return;
			try {
				tooltips.append(stack, lines, market.book(), market.isActive(), Minecraft.getInstance().hasShiftDown(),
						settings, history);
			} catch (Throwable t) {
				warnOnce("item value", t);
			}
		});

		CalculatorOverlay.register(settings, () -> openMenuNextTick = true);
		AhScanner.register(settings, market::book, history);

		// Menu: K by default (change it under Options > Controls > Key Binds), /sbflip, or the inventory button.
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sbflipper", "main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sbflipper.menu", InputConstants.Type.KEYSYM, 75 /* K */,
				category));
		// One press opens the newest live flip, exactly like clicking its chat line.
		flipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sbflipper.openflip", InputConstants.Type.KEYSYM, 72 /* H */,
				category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			boolean open = openMenuNextTick;
			openMenuNextTick = false;
			while (menuKey.consumeClick()) open = true;
			if (open && client.player != null) {
				MainMenuScreen main = new MainMenuScreen(this, settings);
				int section = openSection;
				openSection = 0;
				client.gui.setScreen(section == 1 ? new MoneyScreen(this, settings, main) : section == 2 ? new QolScreen(this, settings, main) : main);
			}
			boolean flip = false;
			while (flipKey.consumeClick()) flip = true;
			if (flip && client.player != null) openNewestFlip(client);
		});
	}

	/** Prices are only downloaded while you are on Hypixel (unless that setting is turned off). */
	private boolean shouldRun(Minecraft client) {
		if (!settings.onlyOnHypixel || Boolean.getBoolean("sbflipper.forceActive")) return true;
		ServerData server = client.getCurrentServer();
		return server != null && server.ip != null && server.ip.toLowerCase(Locale.ROOT).contains("hypixel");
	}

	private void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(literal("sbflip")
				.executes(c -> openMenu())
				.then(literal("menu").executes(c -> openMenu()))
				.then(literal("help").executes(this::help))
				.then(literal("fps")
						.then(literal("on").executes(c -> fps(true)))
						.then(literal("off").executes(c -> fps(false))))
				.then(literal("crafts")
						.executes(c -> crafts(false, settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> crafts(false, IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("forge")
						.executes(c -> crafts(true, settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> crafts(true, IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("ah")
						.executes(c -> flips(settings.resultCount))
						.then(argument("count", IntegerArgumentType.integer(1, 50))
								.executes(c -> flips(IntegerArgumentType.getInteger(c, "count")))))
				.then(literal("live")
						.executes(c -> liveStatus())
						.then(literal("on").executes(c -> setLive(true)))
						.then(literal("off").executes(c -> setLive(false))))
				.then(literal("budget")
						.executes(c -> showSettings())
						.then(argument("coins", StringArgumentType.word()).executes(c -> setCoins(c, "budget"))))
				.then(literal("minprofit")
						.executes(c -> showSettings())
						.then(argument("coins", StringArgumentType.word()).executes(c -> setCoins(c, "minprofit"))))
				.then(literal("minvalue")
						.executes(c -> showSettings())
						.then(argument("coins", StringArgumentType.word()).executes(c -> setCoins(c, "minvalue"))))
				.then(literal("minpercent")
						.executes(c -> showSettings())
						.then(argument("percent", DoubleArgumentType.doubleArg(0, 10_000)).executes(c -> {
							settings.flipMinPercent = DoubleArgumentType.getDouble(c, "percent");
							settings.save();
							return showSettings();
						})))
				.then(literal("minsold")
						.executes(c -> showSettings())
						.then(argument("sales", IntegerArgumentType.integer(0, 100_000)).executes(c -> {
							settings.flipMinSold = IntegerArgumentType.getInteger(c, "sales");
							settings.save();
							return showSettings();
						})))
				.then(literal("toggle")
						.then(literal("values").executes(c -> toggle("values")))
						.then(literal("calculator").executes(c -> toggle("calculator")))
						.then(literal("sound").executes(c -> toggle("sound")))
						.then(literal("sold").executes(c -> toggle("sold")))
						.then(literal("change").executes(c -> toggle("change")))
						.then(literal("highlights").executes(c -> toggle("highlights")))
						.then(literal("safe").executes(c -> toggle("safe"))))
				.then(literal("settings").executes(c -> showSettings()))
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
					say(prefix().append("Cleared cached prices and recipes."));
					return 1;
				})));

		d.register(literal("calc")
				.then(argument("sum", StringArgumentType.greedyString()).executes(c -> {
					String sum = StringArgumentType.getString(c, "sum");
					try {
						say(prefix().append(Chat.text(sum + " = ", ChatFormatting.GRAY))
								.append(Chat.text(Calc.describe(Calc.eval(sum)), ChatFormatting.GREEN)));
						return 1;
					} catch (IllegalArgumentException e) {
						c.getSource().sendError(Component.literal("Can't work that out: " + e.getMessage()));
						return 0;
					}
				})));
	}

	private int openMenu() {
		openMenuNextTick = true; // the chat screen closes first, so open on the next tick
		return 1;
	}

	private int fps(boolean on) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (on) FpsBoost.apply(mc, settings);
			else FpsBoost.restore(mc, settings);
			say(prefix().append(on ? "FPS boost is ON: fastest video settings applied. /sbflip fps off puts yours back."
					: "FPS boost is OFF: your old video settings are back."));
		});
		return 1;
	}

	private int help(CommandContext<FabricClientCommandSource> c) {
		say(prefix().append(Chat.text("SkyBlock Flipper " + updater.currentVersion(), ChatFormatting.BOLD)));
		say(line("/sbflip (or press K)", "open the menu with every switch and filter"));
		say(line("/sbflip crafts [n]", "most profitable crafts (bazaar & AH prices)"));
		say(line("/sbflip forge [n]", "best Dwarven Forge recipes (hover for forge time)"));
		say(line("/sbflip ah [n]", "auction house BIN flips; click one to open it"));
		say(line("/sbflip live on|off", "alert me when a new underpriced auction appears (" + keyName(true) + " opens the newest)"));
		say(line("/sbflip budget <coins>", "most to spend, e.g. 5m (0 = no limit)"));
		say(line("/sbflip minprofit <coins>", "smallest flip profit, e.g. 200k"));
		say(line("/sbflip minvalue <coins>", "smallest item value for flips, e.g. 1m"));
		say(line("/sbflip minpercent <n>", "smallest flip profit in percent, e.g. 20"));
		say(line("/sbflip minsold <n>", "live alerts only for items sold at least n times in 30 days"));
		say(line("/sbflip toggle values|calculator|sound|sold|change|highlights|safe", "turn a feature on or off"));
		say(line("/sbflip fps on|off", "FPS boost: fastest video settings, off puts yours back"));
		say(line("/sbflip settings", "show your current settings"));
		say(line("/calc <sum>", "calculator, e.g. /calc 5m*3 (also a box on inventory screens)"));
		say(line("/sbflip version | update | refresh", "updates and re-downloading prices"));
		return 1;
	}

	// --- crafts ---

	private int crafts(boolean forge, int count) {
		say(prefix().append(forge ? "Pricing forge recipes..." : "Pricing crafts...").withStyle(ChatFormatting.GRAY));
		market.fresh()
				.thenApply(b -> CraftFinder.find(b.data().recipes(), b.bazaar(), b.auctions(), forge, settings.craftFilters()))
				.whenComplete((results, err) -> {
					if (err != null) fail(err);
					else showCrafts(results, forge, count);
				});
		return 1;
	}

	private void showCrafts(List<CraftFinder.Result> results, boolean forge, int count) {
		if (results.isEmpty()) {
			say(prefix().append("No profitable " + (forge ? "forge recipes" : "crafts") + " found with your settings."));
			return;
		}
		say(prefix().append(Chat.text(forge ? "Top forge recipes (profit per item)" : "Top crafts (profit per craft)", ChatFormatting.BOLD)));
		int i = 1;
		for (CraftFinder.Result r : results.subList(0, Math.min(count, results.size()))) {
			MutableComponent hover = Chat.text(r.recipe().outputName(), ChatFormatting.YELLOW);
			hover.append(Chat.text("\nIngredients (insta-buy):", ChatFormatting.GRAY));
			for (var e : r.costs().entrySet()) {
				hover.append(Chat.text("\n " + ItemInfo.pretty(e.getKey()) + " x" + amount(r.recipe().inputs().get(e.getKey()))
						+ ": " + Coins.format(e.getValue()), ChatFormatting.WHITE));
			}
			hover.append(Chat.text("\nCost: " + Coins.format(r.cost()), ChatFormatting.RED));
			hover.append(Chat.text("\nSell " + r.recipe().outputCount() + " on " + r.soldOn() + " (after tax): "
					+ Coins.format(r.sellEach() * r.recipe().outputCount()), ChatFormatting.GREEN));
			if (forge) hover.append(Chat.text("\nForge time: " + duration(r.recipe().durationSec()), ChatFormatting.AQUA));
			if (!r.recipe().requirement().isBlank()) {
				hover.append(Chat.text("\n" + r.recipe().requirement(), ChatFormatting.DARK_GRAY));
			}
			MutableComponent row = Chat.text(" " + i++ + ". ", ChatFormatting.DARK_GRAY)
					.append(Chat.text(r.recipe().outputName(), ChatFormatting.YELLOW))
					.append(Chat.text(" +" + Coins.format(r.profit()), ChatFormatting.GREEN))
					.append(Chat.text(forge ? " (" + Coins.format(r.profitPerHour()) + "/h)" : "", ChatFormatting.AQUA))
					.append(Chat.text(" cost " + Coins.format(r.cost()) + ", " + percent(r.margin()) + ", " + r.soldOn(), ChatFormatting.GRAY));
			say(row.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover))));
		}
		say(Chat.text(" Hover a line for the ingredient list.", ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
	}

	// --- auction flips ---

	private int flips(int count) {
		say(prefix().append("Checking the auction house...").withStyle(ChatFormatting.GRAY));
		market.fresh()
				.thenApply(b -> FlipFinder.find(b, settings.flipFilters(), history))
				.whenComplete((flips, err) -> {
					if (err != null) {
						fail(err);
					} else if (flips.isEmpty()) {
						say(prefix().append("No flips match your filters (/sbflip settings)."));
					} else {
						say(prefix().append(Chat.text("Top AH flips", ChatFormatting.BOLD)));
						int i = 1;
						for (FlipFinder.Flip f : flips.subList(0, Math.min(count, flips.size()))) {
							say(flipRow(Chat.text(" " + i++ + ". ", ChatFormatting.DARK_GRAY), f));
						}
						say(Chat.text(" Hover for the maths, click to open. Always check the item before buying.",
								ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
					}
				});
		return 1;
	}

	/** Called from the background thread when the live flipper spots a new underpriced auction. */
	private void announceFlip(FlipFinder.Flip f) {
		recentFlips.addFirst(new RecentFlip(f, System.currentTimeMillis()));
		while (recentFlips.size() > 20) recentFlips.pollLast();
		say(flipRow(Chat.text("[FLIP] ", ChatFormatting.GREEN, ChatFormatting.BOLD), f));
		if (settings.liveSound) {
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				try {
					mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 0.6f));
				} catch (Throwable t) {
					warnOnce("flip sound", t);
				}
			});
		}
	}

	/**
	 * Opens the newest live flip you haven't opened yet, as if you had clicked its chat line.
	 * One key press sends one /viewauction; looking at the item and buying it stay up to you.
	 */
	private void openNewestFlip(Minecraft client) {
		long now = System.currentTimeMillis();
		RecentFlip recent;
		while ((recent = recentFlips.pollFirst()) != null) {
			if (now - recent.at() > 120_000) continue; // older than two minutes: almost certainly gone
			client.player.connection.sendCommand("viewauction " + recent.flip().listing().uuid());
			return;
		}
		say(prefix().append(Chat.text("No new flip to open.", ChatFormatting.GRAY)));
	}

	static MutableComponent riskLine(FlipFinder.Risk risk) {
		return switch (risk) {
			case LOW -> Chat.text("\nRisk: low (cheaper than similar copies usually sell for)", ChatFormatting.GREEN);
			case MEDIUM -> Chat.text("\nRisk: medium (similar copies sell over a wide range)", ChatFormatting.YELLOW);
			case HIGH -> Chat.text("\nRisk: high (within the usual range of sold prices)", ChatFormatting.RED);
			case UNKNOWN -> Chat.text("\nRisk: unknown (no similar sales to compare)", ChatFormatting.DARK_GRAY);
		};
	}

	private static MutableComponent flipRow(MutableComponent start, FlipFinder.Flip f) {
		PriceBook.Valuation v = f.valuation();
		PriceBook.Estimate est = v.estimate();
		boolean suspicious = f.value() > 2 * f.listing().price();
		MutableComponent hover = Chat.text(f.listing().name(), ChatFormatting.YELLOW)
				.append(Chat.text("\nPrice: " + Coins.format(f.listing().price()), ChatFormatting.RED))
				.append(Chat.text("\nEstimated value: " + Coins.format(f.value()), ChatFormatting.GOLD));
		if (est != null && !Double.isNaN(est.lbin())) {
			hover.append(Chat.text("\n  Lowest similar BIN: " + Coins.format(est.lbin()) + " (" + Math.round(est.lbinMatch() * 100)
					+ "% match, " + est.lbinCount() + " listed)", ChatFormatting.GRAY));
		}
		if (est != null && !Double.isNaN(est.sold())) {
			hover.append(Chat.text("\n  Similar sold: " + Coins.format(est.sold()) + " (avg of " + est.soldCount() + " sales, "
					+ Math.round(est.soldMatch() * 100) + "% match)", ChatFormatting.GRAY));
		} else if (est != null && est.soldTotal() < 0) {
			hover.append(Chat.text("\n  Sold prices not checked yet", ChatFormatting.DARK_GRAY));
		} else {
			hover.append(Chat.text("\n  No similar sales in 30 days", ChatFormatting.DARK_GRAY));
		}
		if (est != null && !Double.isNaN(est.anchor())) {
			hover.append(Chat.text("\n  Plain copy + upgrades: " + Coins.format(est.anchor()), ChatFormatting.GRAY));
		}
		hover.append(Chat.text("\nLikely resale: " + Coins.format(f.resale()), ChatFormatting.GOLD));
		if (!f.checked()) {
			hover.append(Chat.text("\n  Cautious: not checked against sold prices yet", ChatFormatting.DARK_GRAY));
		} else if (f.resale() < f.value() * 0.98) {
			hover.append(Chat.text("\n  Items this cheap usually resell a bit under their value", ChatFormatting.DARK_GRAY));
		}
		hover.append(Chat.text("\nProfit after AH fees: " + Coins.format(f.profit()) + " (" + percent(f.margin()) + ")", ChatFormatting.GREEN));
		hover.append(riskLine(f.risk()));
		if (suspicious) {
			hover.append(Chat.text("\nUnusually cheap. Check it isn't a different or damaged item.", ChatFormatting.RED));
		}
		hover.append(Chat.text("\nClick to open the auction", ChatFormatting.AQUA));

		MutableComponent row = start
				.append(Component.literal(f.listing().name()).withStyle(tierColor(f.listing().tier())))
				.append(Chat.text(" " + Coins.format(f.listing().price()) + " -> " + Coins.format(f.resale()), ChatFormatting.GRAY))
				.append(Chat.text(" +" + Coins.format(f.profit()) + " (" + percent(f.margin()) + ")", ChatFormatting.GREEN))
				.append(Chat.text(suspicious ? " (!)" : "", ChatFormatting.RED))
				.append(Chat.text(" [OPEN]", ChatFormatting.AQUA, ChatFormatting.BOLD));
		return row.withStyle(s -> s
				.withHoverEvent(new HoverEvent.ShowText(hover))
				.withClickEvent(new ClickEvent.RunCommand("/viewauction " + f.listing().uuid())));
	}

	private int setLive(boolean on) {
		settings.liveFlips = on;
		settings.save();
		if (on && !market.isActive()) {
			say(prefix().append("Live flips are on. They start when you're on Hypixel."));
		} else {
			say(prefix().append("Live flip alerts are " + (on ? "ON" : "OFF") + "."));
		}
		if (on) showSettings();
		return 1;
	}

	private int liveStatus() {
		say(prefix().append("Live flip alerts are " + (settings.liveFlips ? "ON" : "OFF") + ". " + market.status()));
		return showSettings();
	}

	// --- settings ---

	private int setCoins(CommandContext<FabricClientCommandSource> c, String which) {
		String text = StringArgumentType.getString(c, "coins");
		double value;
		try {
			value = Coins.parse(text);
		} catch (NumberFormatException e) {
			c.getSource().sendError(Component.literal("Not a coin amount: " + text + " (try 500k, 2m or 1.5b)"));
			return 0;
		}
		switch (which) {
			case "budget" -> settings.flipBudget = value;
			case "minvalue" -> settings.flipMinValue = value;
			default -> settings.flipMinProfit = value;
		}
		settings.save();
		return showSettings();
	}

	private int toggle(String what) {
		boolean now;
		switch (what) {
			case "values" -> now = settings.showValues = !settings.showValues;
			case "calculator" -> now = settings.calculator = !settings.calculator;
			case "sold" -> now = settings.showSold = !settings.showSold;
			case "change" -> now = settings.showVolatility = !settings.showVolatility;
			case "highlights" -> now = settings.scanAuctions = !settings.scanAuctions;
			case "safe" -> now = settings.flipSafeOnly = !settings.flipSafeOnly;
			default -> now = settings.liveSound = !settings.liveSound;
		}
		settings.save();
		say(prefix().append(ItemInfo.pretty(what) + " is now " + (now ? "ON" : "OFF") + "."));
		return 1;
	}

	private int showSettings() {
		say(prefix().append(Chat.text("Flip filters: ", ChatFormatting.WHITE))
				.append(Chat.text("budget " + (settings.flipBudget <= 0 ? "no limit" : Coins.format(settings.flipBudget))
						+ ", min profit " + Coins.format(settings.flipMinProfit)
						+ ", min value " + Coins.format(settings.flipMinValue)
						+ ", min percent " + trimNumber(settings.flipMinPercent) + "%"
						+ ", min sold " + (settings.flipMinSold <= 0 ? "any" : settings.flipMinSold + " per 30 days")
						+ ", safe flips only " + onOff(settings.flipSafeOnly), ChatFormatting.GRAY)));
		say(Chat.text(" Live alerts " + onOff(settings.liveFlips) + ", sound " + onOff(settings.liveSound)
				+ ", item values " + onOff(settings.showValues) + ", sold " + onOff(settings.showSold)
				+ ", price change " + onOff(settings.showVolatility) + ", AH highlights " + onOff(settings.scanAuctions)
				+ ", calculator " + onOff(settings.calculator)
				+ ", FPS boost " + onOff(settings.fpsBoost), ChatFormatting.GRAY));
		return 1;
	}

	// --- updates ---

	void checkForUpdate(boolean verbose) {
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
						.append(Chat.text("Version " + release.version() + " is out (you have "
								+ updater.currentVersion() + "). ", ChatFormatting.WHITE))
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
				say(prefix().append(Chat.text("Version " + r.version()
						+ " downloaded. Close and reopen the game to finish updating.", ChatFormatting.GREEN)));
			}
		});
	}

	// --- small helpers ---

	private static String shorten(String notes) {
		String n = notes == null ? "" : notes.strip();
		if (n.isEmpty()) return "(no notes)";
		return n.length() > 400 ? n.substring(0, 400) + "..." : n;
	}

	private static Component line(String cmd, String what) {
		return Chat.text(" " + cmd, ChatFormatting.YELLOW).append(Chat.text(" - " + what, ChatFormatting.GRAY));
	}

	private static String onOff(boolean b) {
		return b ? "ON" : "OFF";
	}

	private static String trimNumber(double d) {
		return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
	}

	private static String amount(Double d) {
		return d == null ? "?" : trimNumber(d);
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
