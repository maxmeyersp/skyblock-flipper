package com.sbflipper.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UpdaterTest {
	@Test
	void comparesVersions() {
		assertTrue(Updater.compareVersions("0.10.0", "0.9.5") > 0);
		assertTrue(Updater.compareVersions("0.2.0", "0.2.0") == 0);
		assertTrue(Updater.compareVersions("0.2", "0.2.1") < 0);
		assertTrue(Updater.compareVersions("1.0.0", "0.99.99") > 0);
	}

	@Test
	void parsesGitHubRelease() {
		Updater.Release r = Updater.parseRelease("""
				{"tag_name":"v0.3.0","body":"Better flips","html_url":"https://github.com/x/y/releases/tag/v0.3.0",
				 "assets":[{"name":"skyblock-flipper-0.3.0-sources.jar","browser_download_url":"https://e/s.jar"},
				           {"name":"skyblock-flipper-0.3.0.jar","browser_download_url":"https://e/m.jar"}]}""");
		assertEquals("0.3.0", r.version());
		assertEquals("skyblock-flipper-0.3.0.jar", r.jarName());
		assertEquals("https://e/m.jar", r.jarUrl());
		Updater u = new Updater("0.2.0", null, Path.of("."));
		assertTrue(u.isNewer(r));
		assertFalse(new Updater("0.3.0", null, Path.of(".")).isNewer(r));
	}

	@Test
	void swapReplacesOldJar(@TempDir Path dir) throws Exception {
		Path mods = Files.createDirectory(dir.resolve("mods"));
		Path old = Files.writeString(mods.resolve("skyblock-flipper-0.2.0.jar"), "old");
		Path update = Files.writeString(dir.resolve("skyblock-flipper-0.3.0.jar"), "new");
		// pid that is not running, so it doesn't wait
		UpdateSwap.main(new String[]{"999999999", old.toString(), update.toString()});
		assertFalse(Files.exists(old));
		assertEquals("new", Files.readString(mods.resolve("skyblock-flipper-0.3.0.jar")));
	}
}
