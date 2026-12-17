package com.sbflipper.client.qol.mixin;

import com.sbflipper.client.qol.SwingClock;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Swing speed slider. Vanilla moves the arm once per game tick (20 times a second), so a faster swing
 * only has 1 to 3 steps and looks like no swing at all. Instead, your own arm is animated from a real-time
 * clock every frame, at the chosen speed. The game's own swing logic is untouched, so it stays visual only.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
	@Shadow
	public int swingTime;
	@Shadow
	public boolean swinging;

	@Shadow
	private int getCurrentSwingDuration() {
		throw new AssertionError();
	}

	@Shadow
	public abstract ItemStack getItemInHand(InteractionHand hand);

	@Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("TAIL"))
	private void sbflipper$startSwing(InteractionHand hand, boolean send, CallbackInfo ci) {
		if (!sbflipper$isMe() || !swinging || swingTime != -1) return; // only when vanilla (re)started a swing
		int withEffects = getCurrentSwingDuration();
		int plain = getItemInHand(hand).getSwingAnimation().duration();
		SwingClock.swing(withEffects, plain);
	}

	@Inject(method = "getAttackAnim", at = @At("HEAD"), cancellable = true)
	private void sbflipper$smoothSwing(float partialTick, CallbackInfoReturnable<Float> cir) {
		if (!sbflipper$isMe()) return;
		float p = SwingClock.progress();
		if (p >= 0) cir.setReturnValue(p);
	}

	private boolean sbflipper$isMe() {
		return (Object) this == Minecraft.getInstance().player;
	}
}
