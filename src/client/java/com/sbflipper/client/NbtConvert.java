package com.sbflipper.client;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns Minecraft's NBT into plain maps and lists, the form the price code understands. */
final class NbtConvert {
	private NbtConvert() {}

	static Map<String, Object> toMap(CompoundTag tag) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (String key : tag.keySet()) {
			Object value = convert(tag.get(key));
			if (value != null) map.put(key, value);
		}
		return map;
	}

	private static Object convert(Tag tag) {
		if (tag == null) return null;
		if (tag instanceof CompoundTag c) return toMap(c);
		if (tag instanceof ListTag list) {
			List<Object> out = new ArrayList<>(list.size());
			for (int i = 0; i < list.size(); i++) {
				Object value = convert(list.get(i));
				if (value != null) out.add(value);
			}
			return out;
		}
		if (tag instanceof StringTag s) return s.value();
		return tag.asNumber().orElse(null);
	}
}
