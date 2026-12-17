package com.sbflipper.test;

import com.sbflipper.client.qol.QolConfig;
import com.sbflipper.client.qol.QolFeatures;
import com.sbflipper.client.qol.QolOption;
import com.sbflipper.client.qol.QolOptions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.InteractionHand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** Checks the appearance features: item physics modes render, swing speed changes the swing, FOV slider works. */
public class QolGameTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("sbflipper-qol-test");

	@Override
	public void runTest(ClientGameTestContext context) {
		QolFeatures.init();
		List<QolOption> rows = QolOptions.options();
		require(rows.size() == 4, "expected 4 QoL rows, got " + rows.size());

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("time set noon");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("weather clear");
			server.runCommand("fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 minecraft:smooth_stone");
			server.runCommand("fill ~-6 ~ ~-6 ~6 ~4 ~6 minecraft:air");
			server.runCommand("tp @p ~ ~ ~ 0 50");
			context.waitTicks(10);
			// a row of drops in front of the player: flat items and blocks
			String[] items = {"diamond_sword", "golden_apple", "stone", "bow", "enchanted_book", "player_head", "iron_ingot"};
			for (int i = 0; i < items.length; i++) {
				server.runCommand("summon item ~" + (i - 3) * 0.6 + " ~0.2 ~2.2 {Item:{id:\"minecraft:" + items[i] + "\",count:1},PickupDelay:32767,Age:-32768,Motion:[0.0,0.0,0.0]}");
			}
			context.waitTicks(40);

			Choice physics = new Choice((QolOption.Choice) rows.get(0));
			for (int mode = 0; mode < 3; mode++) {
				physics.set(mode);
				context.waitTicks(5);
				context.takeScreenshot("qol-item-physics-" + QolConfig.ItemPhysics.values()[mode].name().toLowerCase());
			}
			// mid-air: tumbling in physics mode
			server.runCommand("summon item ~ ~3 ~2.2 {Item:{id:\"minecraft:diamond_sword\",count:1},PickupDelay:32767,Motion:[0.0,0.4,0.0]}");
			context.waitTicks(4);
			context.takeScreenshot("qol-item-physics-falling");

			// swing speed: slowest swing (0.25x) still going after 10 ticks, fastest (4x) long finished
			QolOption.Slider swing = (QolOption.Slider) rows.get(1);
			swing.set().accept(0.0);
			require(swing.text().apply(0.0).equals("0.25x") && swing.text().apply(0.5).equals("Normal") && swing.text().apply(1.0).equals("4x"),
					"swing labels: " + swing.text().apply(0.0) + " / " + swing.text().apply(0.5) + " / " + swing.text().apply(1.0));
			context.runOnClient(mc -> mc.player.swing(InteractionHand.MAIN_HAND));
			context.waitTicks(10);
			float slowAnim = context.computeOnClient(mc -> mc.player.getAttackAnim(0));
			swing.set().accept(1.0);
			context.waitTicks(30);
			context.runOnClient(mc -> mc.player.swing(InteractionHand.MAIN_HAND));
			float fastStart = context.computeOnClient(mc -> mc.player.getAttackAnim(0));
			context.waitTicks(4);
			float fastAnim = context.computeOnClient(mc -> mc.player.getAttackAnim(0));
			swing.set().accept(0.5);
			context.waitTicks(10);
			context.runOnClient(mc -> mc.player.swing(InteractionHand.MAIN_HAND));
			context.waitTicks(2);
			float normalAnim = context.computeOnClient(mc -> mc.player.getAttackAnim(1));
			LOG.info("SWING slow={} fastStart={} fast={} normal={}", slowAnim, fastStart, fastAnim, normalAnim);
			require(slowAnim > 0.2f && slowAnim < 0.8f, "a 0.25x swing should be part way through after 10 ticks: " + slowAnim);
			require(fastAnim == 0f, "a 4x swing should be over after 4 ticks: " + fastAnim);
			require(normalAnim > 0f, "a normal swing lasts 6 ticks: " + normalAnim);

			// FOV slider drives the vanilla FOV option
			QolOption.Slider fov = (QolOption.Slider) rows.get(3);
			context.runOnClient(mc -> fov.set().accept(1.0));
			int max = context.computeOnClient(mc -> mc.options.fov().get());
			context.runOnClient(mc -> fov.set().accept(0.5));
			int mid = context.computeOnClient(mc -> mc.options.fov().get());
			LOG.info("FOV max={} mid={} label={}", max, mid, fov.text().apply(0.5));
			require(max == 110 && mid == 70, "FOV slider should go to 110 and have 70 in the middle: " + max + ", " + mid);
			context.runOnClient(mc -> QolOptions.save());
			physics.set(0);
		}
	}

	private record Choice(QolOption.Choice c) {
		void set(int i) {
			c.set().accept(i);
		}
	}

	private static void require(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}
}
