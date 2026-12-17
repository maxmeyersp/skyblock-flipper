package com.sbflipper.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Chat helpers. */
final class Chat {
	private Chat() {}

	static MutableComponent prefix() {
		return Component.literal("[SBFlip] ").withStyle(ChatFormatting.GOLD);
	}

	static MutableComponent text(String s, ChatFormatting... style) {
		return Component.literal(s).withStyle(style);
	}

	/** Prints to chat from any thread. */
	static void say(Component message) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			if (mc.player != null) mc.player.sendSystemMessage(message);
		});
	}

	static void fail(Throwable err) {
		Throwable cause = err;
		while (cause.getCause() != null && cause != cause.getCause()) cause = cause.getCause();
		say(prefix().append(text("Something went wrong: " + cause.getMessage(), ChatFormatting.RED)));
	}
}
