package com.sbflipper.client.qol;

/** Extra fields the item physics needs on the dropped-item render state. */
public interface ItemEntityStateAccess {
	boolean sbflipper$onGround();

	void sbflipper$setOnGround(boolean onGround);
}
