package com.sbflipper.client.qol.mixin;

import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import com.sbflipper.client.qol.ItemEntityStateAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemEntityRenderState.class)
public class ItemEntityRenderStateMixin implements ItemEntityStateAccess {
	@Unique
	private boolean sbflipper$onGround;

	@Override
	public boolean sbflipper$onGround() {
		return sbflipper$onGround;
	}

	@Override
	public void sbflipper$setOnGround(boolean onGround) {
		sbflipper$onGround = onGround;
	}
}
