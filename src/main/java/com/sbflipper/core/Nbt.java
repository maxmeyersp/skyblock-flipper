package com.sbflipper.core;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * A tiny reader for the gzipped NBT that the Hypixel API sends in {@code item_bytes}.
 * It does not depend on Minecraft classes, so it works the same on every game version
 * and can be unit tested without the game.
 *
 * Compounds become {@code Map<String, Object>}, lists become {@code List<Object>},
 * numbers become their boxed Java type, strings stay strings.
 */
public final class Nbt {
	private Nbt() {}

	/** Decodes a base64 + gzip NBT blob, as found in auction {@code item_bytes}. */
	public static Map<String, Object> readBase64Gzip(String base64) throws IOException {
		byte[] raw = Base64.getDecoder().decode(base64);
		return readGzip(new ByteArrayInputStream(raw));
	}

	public static Map<String, Object> readGzip(InputStream in) throws IOException {
		try (DataInputStream data = new DataInputStream(new GZIPInputStream(in))) {
			int type = data.readUnsignedByte();
			if (type != 10) throw new IOException("Root tag is not a compound: " + type);
			data.readUTF(); // root name, usually empty
			@SuppressWarnings("unchecked")
			Map<String, Object> root = (Map<String, Object>) readPayload(data, 10, 0);
			return root;
		}
	}

	private static Object readPayload(DataInputStream in, int type, int depth) throws IOException {
		if (depth > 512) throw new IOException("NBT nested too deep");
		switch (type) {
			case 1: return in.readByte();
			case 2: return in.readShort();
			case 3: return in.readInt();
			case 4: return in.readLong();
			case 5: return in.readFloat();
			case 6: return in.readDouble();
			case 7: {
				byte[] bytes = new byte[checkedLength(in.readInt())];
				in.readFully(bytes);
				return bytes;
			}
			case 8: return in.readUTF();
			case 9: {
				int elementType = in.readUnsignedByte();
				int length = checkedLength(in.readInt());
				List<Object> list = new ArrayList<>(Math.min(length, 1024));
				for (int i = 0; i < length; i++) list.add(readPayload(in, elementType, depth + 1));
				return list;
			}
			case 10: {
				Map<String, Object> map = new LinkedHashMap<>();
				while (true) {
					int childType = in.readUnsignedByte();
					if (childType == 0) return map;
					String name = in.readUTF();
					map.put(name, readPayload(in, childType, depth + 1));
				}
			}
			case 11: {
				int[] ints = new int[checkedLength(in.readInt())];
				for (int i = 0; i < ints.length; i++) ints[i] = in.readInt();
				return ints;
			}
			case 12: {
				long[] longs = new long[checkedLength(in.readInt())];
				for (int i = 0; i < longs.length; i++) longs[i] = in.readLong();
				return longs;
			}
			default: throw new IOException("Unknown NBT tag type " + type);
		}
	}

	private static int checkedLength(int length) throws IOException {
		if (length < 0 || length > 1 << 22) throw new IOException("Bad NBT length " + length);
		return length;
	}

	/** Follows a path of compound keys, returning null if any step is missing. */
	public static Object path(Map<String, Object> root, String... keys) {
		Object current = root;
		for (String key : keys) {
			if (!(current instanceof Map<?, ?> map)) return null;
			current = map.get(key);
		}
		return current;
	}

	@SuppressWarnings("unchecked")
	public static Map<String, Object> compound(Object o) {
		return o instanceof Map<?, ?> ? (Map<String, Object>) o : null;
	}

	public static int intValue(Object o, int fallback) {
		return o instanceof Number n ? n.intValue() : fallback;
	}
}
