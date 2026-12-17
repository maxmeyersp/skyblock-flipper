package com.sbflipper.test;

import com.sbflipper.client.SbFlipperClient;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs the mod in a real client (singleplayer world, live Hypixel prices) and checks the
 * item values, the calculator box and the commands. Needs -Dsbflipper.forceActive=true,
 * which the Gradle run config sets, because prices normally only load on Hypixel.
 */
public class SbFlipperGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("sbflipper-test");
	private static final int KEY_E = 69, KEY_ESCAPE = 256;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("clear @p");
			world.getServer().runCommand("give @p diamond_sword[custom_name=\"Fabled Hyperion\",custom_data={id:\"HYPERION\",rarity_upgrades:1,hot_potato_count:15,upgrade_level:5,modifier:\"fabled\",enchantments:{sharpness:7,ultimate_wise:5}}] 1");
			world.getServer().runCommand("give @p coal[custom_data={id:\"ENCHANTED_COAL\"}] 64");
			world.getServer().runCommand("give @p cobblestone[custom_data={id:\"COBBLESTONE\"}] 64");
			world.getServer().runCommand("give @p bone[custom_name=\"[Lvl 100] Tiger\",custom_data={id:\"PET\",petInfo:'{\"type\":\"TIGER\",\"tier\":\"LEGENDARY\",\"exp\":3.0E7}'}] 1");
			world.getServer().runCommand("give @p stick 1");
			// What a listing looks like while browsing the auction house: the price is in the description.
			world.getServer().runCommand("give @p diamond_sword[custom_name=\"Hyperion\",lore=[\"Seller: someone\",\"Buy it now: 100,000,000 coins\"],custom_data={id:\"HYPERION\"}] 1");
			world.getServer().runCommand("give @p diamond_sword[custom_name=\"Hyperion\",lore=[\"Buy it now: 9,000,000,000 coins\"],custom_data={id:\"HYPERION\"}] 1");

			context.waitFor(mc -> SbFlipperClient.currentPrices() != null, 20 * 120);
			context.waitTicks(20);

			List<String> tips = context.computeOnClient(mc -> {
				List<String> out = new ArrayList<>();
				for (int slot = 0; slot < 7; slot++) {
					ItemStack stack = mc.player.getInventory().getItem(slot);
					StringBuilder b = new StringBuilder("slot " + slot + ":");
					for (Component line : stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) {
						b.append(" | ").append(line.getString());
					}
					out.add(b.toString());
				}
				return out;
			});
			tips.forEach(t -> LOG.info("TOOLTIP {}", t));
			require(tips.get(0).contains("Value:") && tips.get(0).contains("AH estimate"), "Hyperion should show an AH value: " + tips.get(0));
			require(tips.get(1).contains("Bazaar sell") || tips.get(1).contains("NPC sell"), "Enchanted coal should show a Bazaar or NPC value: " + tips.get(1));
			// Usually the NPC price (1 coin), unless the Bazaar happens to pay more at the moment
			require(tips.get(2).contains("NPC sell") || tips.get(2).contains("Bazaar sell"), "Cobblestone should show an NPC or Bazaar price: " + tips.get(2));
			require(tips.get(3).contains("Value:"), "Pet should show a value: " + tips.get(3));
			require(!tips.get(4).contains("Value:"), "A plain stick has no SkyBlock value: " + tips.get(4));
			require(tips.get(5).matches(".*Flip: \\+[\\d.]+[kMB] \\(\\d+%\\) after AH fees.*"), "A cheap listing should show the flip profit: " + tips.get(5));
			require(tips.get(6).contains("Flip: no profit at this price"), "An overpriced listing is no flip: " + tips.get(6));

			// Sales history lines arrive a moment later (one lookup a second)
			context.waitFor(mc -> {
				String tip = tooltip(mc, 0);
				return tip.contains("Sold in 30 days") && tip.matches(".*Price change: \\([^?]+\\).*");
			}, 20 * 40);
			context.waitTicks(60); // the sold prices of similar copies are the third lookup
			String withHistory = context.computeOnClient(mc -> tooltip(mc, 0));
			LOG.info("TOOLTIP with history:{}", withHistory);
			String pct = "([+-][\\d.]+%|0%|\\?)";
			require(withHistory.matches(".*Price change: \\(" + pct + ", " + pct + ", " + pct + "\\).*"),
					"Price change line should read (day, week, month) in percent: " + withHistory);
			String coal = context.computeOnClient(mc -> mc.player.getInventory().getItem(1)
					.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).toString());
			require(!coal.contains("Sold in 30 days") && !coal.contains("Price change"), "Bazaar items must not get auction history lines: " + coal);

			// FPS boost changes video settings and puts them back
			boolean shadowsBefore = context.computeOnClient(mc -> mc.options.entityShadows().get());
			context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip fps on"));
			context.waitTicks(5);
			require(!context.computeOnClient(mc -> mc.options.entityShadows().get()), "FPS boost should turn entity shadows off");
			context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip fps off"));
			context.waitTicks(5);
			require(context.computeOnClient(mc -> mc.options.entityShadows().get()) == shadowsBefore, "FPS boost off should restore settings");

			// The menu: main page with the two sections, then each section
			String[] shots = {"0-menu-main", "0-menu-money", "0-menu-qol"};
			for (int section = 0; section < 3; section++) {
				SbFlipperClient.openMenuForTest(section);
				context.waitTicks(5);
				require(context.computeOnClient(mc -> mc.gui.screen() != null && mc.gui.screen().getTitle().getString().equals("SkyBlock Flipper")), "Menu should open");
				context.takeScreenshot(shots[section]);
				context.getInput().pressKey(KEY_ESCAPE);
				context.waitTicks(2);
				if (section > 0) {
					// Escape on a section goes back to the main menu first
					require(context.computeOnClient(mc -> mc.gui.screen() != null), "Escape on a section should return to the main menu");
					context.getInput().pressKey(KEY_ESCAPE);
					context.waitTicks(2);
				}
				require(context.computeOnClient(mc -> mc.gui.screen() == null), "Escape on the main menu should close it");
			}

			// Price sign: the calculator must take the typing, not the sign
			world.getServer().runCommand("execute at @p run setblock ~ ~ ~1 oak_sign");
			context.waitTicks(5);
			context.runOnClient(mc -> {
				var sign = (net.minecraft.world.level.block.entity.SignBlockEntity) mc.level.getBlockEntity(mc.player.blockPosition().south());
				mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.SignEditScreen(sign, true, false));
			});
			context.waitTicks(3);
			double signScale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
			int[] signSize = context.computeOnClient(mc -> new int[]{mc.gui.screen().width, mc.gui.screen().height});
			// the calculator sits at the middle of the right edge
			context.getInput().setCursorPos((signSize[0] - 30) * signScale, (signSize[1] / 2.0 - 6) * signScale);
			context.getInput().pressMouse(0);
			context.waitTick();
			context.getInput().typeChars("64x 2.5k");
			context.waitTicks(2);
			context.takeScreenshot("0-sign-calculator");
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTick();
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(3);
			String signText = context.computeOnClient(mc -> {
				var sign = (net.minecraft.world.level.block.entity.SignBlockEntity) mc.level.getBlockEntity(mc.player.blockPosition().south());
				return sign.getFrontText().getMessage(0, false).getString();
			});
			require(signText.isEmpty(), "Typing in the calculator must not write on the sign, but it says: " + signText);

			// Inventory with the calculator box
			context.getInput().pressKey(options -> options.keyInventory);
			context.waitForScreen(InventoryScreen.class);
			double scale = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
			int[] size = context.computeOnClient(mc -> new int[]{mc.gui.screen().width, mc.gui.screen().height});
			context.waitTicks(3);
			require(SbFlipperClient.markedListingsForTest() == 1,
					"Exactly the underpriced listing should be framed, but " + SbFlipperClient.markedListingsForTest() + " are");
			context.getInput().setCursorPos((size[0] - 30) * scale, (size[1] / 2.0 - 6) * scale);
			context.getInput().pressMouse(0);
			context.waitTick();
			for (int i = 0; i < 12; i++) context.getInput().pressKey(259); // backspace: clear the sum left over from the sign
			context.getInput().typeChars("5m*3");
			context.waitTick();
			context.getInput().pressKey(KEY_E); // must type, not close the inventory
			context.waitTicks(2);
			require(context.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen), "E closed the inventory while typing in the calculator");

			// Hover the Hyperion in hotbar slot 0 (hold shift for the breakdown)
			double slotX = (size[0] - 176) / 2.0 + 8 + 8, slotY = (size[1] - 166) / 2.0 + 142 + 8;
			context.getInput().setCursorPos(slotX * scale, slotY * scale);
			context.waitTicks(3);
			context.takeScreenshot("1-inventory-value-and-calculator");
			context.getInput().holdShift();
			context.waitTicks(3);
			context.takeScreenshot("2-inventory-value-breakdown");
			context.getInput().releaseShift();
			// ... and the underpriced "auction listing" in slot 5
			context.getInput().setCursorPos((slotX + 5 * 18) * scale, slotY * scale);
			context.waitTicks(3);
			context.takeScreenshot("2b-auction-listing-highlight");

			context.getInput().pressKey(KEY_ESCAPE); // first Escape leaves the calculator
			context.waitTicks(2);
			require(context.computeOnClient(mc -> mc.gui.screen() instanceof InventoryScreen), "First Escape should only leave the calculator box");
			context.getInput().pressKey(KEY_ESCAPE);
			context.waitTicks(2);
			require(context.computeOnClient(mc -> mc.gui.screen() == null), "Second Escape should close the inventory");

			// Commands
			context.runOnClient(mc -> mc.player.connection.sendCommand("calc (1.2b - 950m) / 4"));
			context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip minprofit 500k"));
			context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip ah 5"));
			context.waitTicks(120); // going through 40,000 listings takes a few seconds
			context.takeScreenshot("3-chat-flips");
			context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip crafts 5"));
			context.waitTicks(40);
			context.takeScreenshot("4-chat-crafts");

			if (Boolean.getBoolean("sbflipper.testLive")) {
				context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip minprofit 1"));
				context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip minpercent 0"));
				context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip live on"));
				context.waitTicks(20 * 75);
				context.takeScreenshot("5-chat-live-flips");
				context.runOnClient(mc -> mc.player.connection.sendCommand("sbflip live off"));
			}
		}
	}

	private static String tooltip(net.minecraft.client.Minecraft mc, int slot) {
		StringBuilder b = new StringBuilder();
		for (Component line : mc.player.getInventory().getItem(slot).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)) {
			b.append(" | ").append(line.getString());
		}
		return b.toString();
	}

	private static void require(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}
}
