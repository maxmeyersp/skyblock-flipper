package com.sbflipper.client.qol.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sbflipper.client.qol.ItemEntityStateAccess;
import com.sbflipper.client.qol.QolConfig;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Item physics. Vanilla lifts each dropped item by a bobbing height and spins it every frame; here those two
 * steps are swapped out depending on the chosen mode. Nothing else about the item changes.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
	/** Flat items (swords, ingots, most SkyBlock items) are thinner than this; blocks and heads are not. */
	private static final double FLAT_DEPTH = 0.15;

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
			at = @At("TAIL"))
	private void sbflipper$keepOnGround(ItemEntity entity, ItemEntityRenderState state, float partialTick, CallbackInfo ci) {
		// On servers the client is often never told an item landed, so also look for a block right under it.
		boolean ground = entity.onGround()
				|| !entity.level().noCollision(entity, entity.getBoundingBox().move(0, -0.05, 0));
		((ItemEntityStateAccess) state).sbflipper$setOnGround(ground);
	}

	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
	private void sbflipper$lift(PoseStack pose, float x, float y, float z, Operation<Void> original,
			@Local(argsOnly = true) ItemEntityRenderState state, @Local AABB box) {
		QolConfig.ItemPhysics mode = QolConfig.get().itemPhysics;
		if (mode == QolConfig.ItemPhysics.VANILLA) {
			original.call(pose, x, y, z);
			return;
		}
		float rest = (float) -box.minY + 0.0625f; // what vanilla adds on top of the bobbing height
		if (mode == QolConfig.ItemPhysics.PHYSICS && isFlat(box)) {
			// lying flat: the item's thickness now points up, so rest it on its back face
			float lying = (float) Math.max(box.maxZ, -box.minZ) + 0.01f;
			boolean ground = ((ItemEntityStateAccess) state).sbflipper$onGround();
			original.call(pose, x, ground ? lying : rest, z);
			return;
		}
		original.call(pose, x, rest, z);
	}

	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionfc;)V"))
	private void sbflipper$turn(PoseStack pose, Quaternionfc spin, Operation<Void> original,
			@Local(argsOnly = true) ItemEntityRenderState state, @Local AABB box) {
		QolConfig.ItemPhysics mode = QolConfig.get().itemPhysics;
		if (mode == QolConfig.ItemPhysics.VANILLA) {
			original.call(pose, spin);
			return;
		}
		// a fixed direction per item (vanilla gives each drop a random bob offset; reuse it as its angle)
		original.call(pose, Axis.YP.rotation(state.bobOffset));
		if (mode == QolConfig.ItemPhysics.PHYSICS && isFlat(box)) {
			boolean ground = ((ItemEntityStateAccess) state).sbflipper$onGround();
			float tilt = ground ? 90f : (state.ageInTicks * 25f + state.bobOffset * 57.3f) % 360f;
			original.call(pose, Axis.XP.rotationDegrees(tilt));
		}
	}

	private static boolean isFlat(AABB box) {
		return box.maxZ - box.minZ < FLAT_DEPTH;
	}
}
