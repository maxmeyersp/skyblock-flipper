package com.sbflipper.client.qol.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.sbflipper.client.qol.QolFeatures;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Swing speed slider: changes how long your own arm swing animation lasts. Visual only. */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
	@ModifyReturnValue(method = "getCurrentSwingDuration", at = @At("RETURN"))
	private int sbflipper$swingSpeed(int duration, @Local(ordinal = 0) int base) {
		if ((Object) this != Minecraft.getInstance().player) return duration;
		return QolFeatures.adjustSwing(duration, base);
	}
}
