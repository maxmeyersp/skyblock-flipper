package com.sbflipper.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Tiny program started by {@link Updater} as the game closes.
 * Waits for the game to exit (so the old jar is no longer locked), then puts the new jar in the
 * mods folder and removes the old one. Uses no Minecraft classes.
 *
 * Arguments: gamePid oldJar newJar
 */
public final class UpdateSwap {
	public static void main(String[] args) throws Exception {
		long pid = Long.parseLong(args[0]);
		Path oldJar = Path.of(args[1]);
		Path newJar = Path.of(args[2]);
		Path dest = oldJar.resolveSibling(newJar.getFileName().toString());

		ProcessHandle.of(pid).ifPresent(p -> {
			try {
				p.onExit().get(120, java.util.concurrent.TimeUnit.SECONDS);
			} catch (Exception ignored) {
			}
		});

		for (int attempt = 0; attempt < 60; attempt++) {
			try {
				if (!dest.equals(oldJar)) {
					Files.copy(newJar, dest, StandardCopyOption.REPLACE_EXISTING);
					Files.deleteIfExists(oldJar);
				} else {
					Files.copy(newJar, dest, StandardCopyOption.REPLACE_EXISTING);
				}
				System.out.println("Updated: " + oldJar + " -> " + dest);
				return;
			} catch (Exception e) {
				// Old jar still locked (Windows) - wait and try again.
				if (attempt == 59) {
					System.out.println("Update failed: " + e);
					// Don't leave two copies of the mod in the folder: Fabric refuses to start with duplicates.
					try {
						if (!dest.equals(oldJar) && Files.exists(oldJar)) Files.deleteIfExists(dest);
					} catch (Exception ignored) {
					}
				}
				Thread.sleep(500);
			}
		}
	}
}
