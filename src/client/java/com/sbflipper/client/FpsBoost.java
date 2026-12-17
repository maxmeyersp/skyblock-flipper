package com.sbflipper.client;

import com.sbflipper.core.Settings;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * FPS boost: switches the video settings that cost the most frames to their fastest values, and
 * remembers the old ones so they can be put back.
 *
 * This does not replace a rendering mod like Sodium (Lunar Client already includes one); it makes
 * sure the game's own settings aren't holding the frame rate down.
 */
final class FpsBoost {
	private FpsBoost() {}

	static void apply(Minecraft mc, Settings settings) {
		Options o = mc.options;
		if (!settings.fpsBoost || settings.fpsBackup.isEmpty()) {
			Map<String, String> b = new HashMap<>();
			b.put("particles", o.particles().get().name());
			b.put("clouds", o.cloudStatus().get().name());
			b.put("entityShadows", String.valueOf(o.entityShadows().get()));
			b.put("biomeBlend", String.valueOf(o.biomeBlendRadius().get()));
			b.put("ambientOcclusion", String.valueOf(o.ambientOcclusion().get()));
			b.put("improvedTransparency", String.valueOf(o.improvedTransparency().get()));
			b.put("cutoutLeaves", String.valueOf(o.cutoutLeaves().get()));
			b.put("menuBlur", String.valueOf(o.menuBackgroundBlurriness().get()));
			b.put("vsync", String.valueOf(o.enableVsync().get()));
			b.put("fpsLimit", String.valueOf(o.framerateLimit().get()));
			b.put("renderDistance", String.valueOf(o.renderDistance().get()));
			b.put("entityDistance", String.valueOf(o.entityDistanceScaling().get()));
			b.put("fadeIn", String.valueOf(o.chunkSectionFadeInTime().get()));
			b.put("preset", o.graphicsPreset().get().name());
			settings.fpsBackup = b;
		}
		set(o.graphicsPreset(), GraphicsPreset.CUSTOM);
		set(o.particles(), ParticleStatus.DECREASED); // not MINIMAL: some SkyBlock mechanics use particles
		set(o.cloudStatus(), CloudStatus.OFF);
		set(o.entityShadows(), false);
		set(o.biomeBlendRadius(), 0);
		set(o.ambientOcclusion(), false);
		set(o.improvedTransparency(), false);
		set(o.cutoutLeaves(), false);
		set(o.menuBackgroundBlurriness(), 0);
		set(o.enableVsync(), false);
		set(o.framerateLimit(), 260); // 260 = unlimited
		set(o.renderDistance(), Math.min(o.renderDistance().get(), 8));
		set(o.entityDistanceScaling(), Math.min(o.entityDistanceScaling().get(), 0.75));
		set(o.chunkSectionFadeInTime(), 0.0);
		settings.fpsBoost = true;
		settings.save();
		o.save();
	}

	static void restore(Minecraft mc, Settings settings) {
		Options o = mc.options;
		Map<String, String> b = settings.fpsBackup;
		restore(b, "particles", o.particles(), ParticleStatus::valueOf);
		restore(b, "clouds", o.cloudStatus(), CloudStatus::valueOf);
		restore(b, "entityShadows", o.entityShadows(), Boolean::valueOf);
		restore(b, "biomeBlend", o.biomeBlendRadius(), Integer::valueOf);
		restore(b, "ambientOcclusion", o.ambientOcclusion(), Boolean::valueOf);
		restore(b, "improvedTransparency", o.improvedTransparency(), Boolean::valueOf);
		restore(b, "cutoutLeaves", o.cutoutLeaves(), Boolean::valueOf);
		restore(b, "menuBlur", o.menuBackgroundBlurriness(), Integer::valueOf);
		restore(b, "vsync", o.enableVsync(), Boolean::valueOf);
		restore(b, "fpsLimit", o.framerateLimit(), Integer::valueOf);
		restore(b, "renderDistance", o.renderDistance(), Integer::valueOf);
		restore(b, "entityDistance", o.entityDistanceScaling(), Double::valueOf);
		restore(b, "fadeIn", o.chunkSectionFadeInTime(), Double::valueOf);
		restore(b, "preset", o.graphicsPreset(), GraphicsPreset::valueOf);
		settings.fpsBoost = false;
		settings.fpsBackup = new HashMap<>();
		settings.save();
		o.save();
	}

	private static <T> void set(OptionInstance<T> option, T value) {
		try {
			option.set(value);
		} catch (Throwable t) {
			SbFlipperClient.warnOnce("fps boost option", t);
		}
	}

	private static <T> void restore(Map<String, String> backup, String key, OptionInstance<T> option, Function<String, T> parse) {
		String saved = backup.get(key);
		if (saved == null) return;
		try {
			option.set(parse.apply(saved));
		} catch (Throwable t) {
			SbFlipperClient.warnOnce("fps restore option", t);
		}
	}
}
