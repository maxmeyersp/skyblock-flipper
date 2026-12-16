package com.sbflipper.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

/**
 * Self-updater. New versions are published as GitHub releases; this checks the latest one,
 * downloads its jar, and when the game closes starts {@link UpdateSwap} to replace the old jar.
 * Nothing changes until the player asks for the update.
 */
public final class Updater {
	public static final String REPO = "maxmeyersp/skyblock-flipper";

	/** A published version. */
	public record Release(String version, String notes, String jarName, String jarUrl, String pageUrl) {}

	private final String currentVersion;
	private final Path currentJar; // null when running from an IDE / dev environment
	private final Path workDir;
	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	private volatile Path pendingJar;
	private volatile boolean hookAdded;

	public Updater(String currentVersion, Path currentJar, Path workDir) {
		this.currentVersion = currentVersion;
		this.currentJar = currentJar;
		this.workDir = workDir;
	}

	/** Removes downloaded updates that are already installed. Call at startup. */
	public void cleanup() {
		try (var files = Files.list(workDir)) {
			for (Path p : files.toList()) {
				String name = p.getFileName().toString();
				if (name.endsWith(".part") || name.endsWith(".jar")) Files.deleteIfExists(p);
			}
		} catch (IOException ignored) {
		}
	}

	public String currentVersion() {
		return currentVersion;
	}

	public boolean canSelfInstall() {
		return currentJar != null && Files.isRegularFile(currentJar) && currentJar.toString().endsWith(".jar");
	}

	public boolean hasPendingUpdate() {
		return pendingJar != null;
	}

	/** Latest release, or null if there is none yet. */
	public Release latest() throws IOException, InterruptedException {
		HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/" + REPO + "/releases/latest"))
				.timeout(Duration.ofSeconds(20))
				.header("Accept", "application/vnd.github+json")
				.header("User-Agent", "SkyBlockFlipper-mod")
				.build();
		HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() == 404) return null;
		if (res.statusCode() != 200) throw new IOException("GitHub answered HTTP " + res.statusCode());
		return parseRelease(res.body());
	}

	static Release parseRelease(String json) {
		JsonObject o = JsonParser.parseString(json).getAsJsonObject();
		String tag = o.get("tag_name").getAsString();
		String version = tag.startsWith("v") ? tag.substring(1) : tag;
		String notes = o.has("body") && !o.get("body").isJsonNull() ? o.get("body").getAsString() : "";
		String page = o.has("html_url") ? o.get("html_url").getAsString() : "";
		for (JsonElement a : o.getAsJsonArray("assets")) {
			JsonObject asset = a.getAsJsonObject();
			String name = asset.get("name").getAsString();
			if (name.endsWith(".jar") && !name.contains("-sources")) {
				return new Release(version, notes, name, asset.get("browser_download_url").getAsString(), page);
			}
		}
		return new Release(version, notes, null, null, page);
	}

	public boolean isNewer(Release r) {
		return r != null && r.jarUrl() != null && compareVersions(r.version(), currentVersion) > 0;
	}

	/** Compares dotted versions like 0.10.2 and 0.9.0. Non-numeric parts count as 0. */
	public static int compareVersions(String a, String b) {
		String[] x = a.split("[.+-]"), y = b.split("[.+-]");
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int c = Integer.compare(num(x, i), num(y, i));
			if (c != 0) return c;
		}
		return 0;
	}

	private static int num(String[] parts, int i) {
		if (i >= parts.length) return 0;
		try {
			return Integer.parseInt(parts[i]);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * Downloads the release jar and arranges for it to replace the current jar when the game exits.
	 * Call from a background thread.
	 */
	public void download(Release r) throws IOException, InterruptedException {
		if (!canSelfInstall()) throw new IOException("Can't find the installed mod file to replace");
		Files.createDirectories(workDir);
		Path target = workDir.resolve(r.jarName());
		Path part = workDir.resolve(r.jarName() + ".part");
		HttpRequest req = HttpRequest.newBuilder(URI.create(r.jarUrl()))
				.timeout(Duration.ofMinutes(2))
				.header("User-Agent", "SkyBlockFlipper-mod")
				.build();
		HttpResponse<Path> res = http.send(req, HttpResponse.BodyHandlers.ofFile(part));
		if (res.statusCode() != 200) throw new IOException("Download failed: HTTP " + res.statusCode());
		verifyJar(part);
		Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		pendingJar = target;
		if (!hookAdded) {
			hookAdded = true;
			Runtime.getRuntime().addShutdownHook(new Thread(this::launchSwap, "sbflipper-update"));
		}
	}

	/** Makes sure the download really is this mod, not an error page. */
	static void verifyJar(Path jar) throws IOException {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			var entry = zip.getEntry("fabric.mod.json");
			if (entry == null) throw new IOException("Downloaded file is not a Fabric mod");
			String json = new String(zip.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			if (!JsonParser.parseString(json).getAsJsonObject().get("id").getAsString().equals("sbflipper")) {
				throw new IOException("Downloaded file is a different mod");
			}
		}
	}

	/** Runs at game exit: starts a small separate Java process that swaps the jars once the game is gone. */
	private void launchSwap() {
		Path pending = pendingJar;
		if (pending == null || currentJar == null) return;
		try {
			String java = ProcessHandle.current().info().command()
					.orElse(Path.of(System.getProperty("java.home"), "bin", "java").toString());
			List<String> cmd = new ArrayList<>();
			cmd.add(java);
			cmd.add("-cp");
			cmd.add(pending.toString());
			cmd.add(UpdateSwap.class.getName());
			cmd.add(String.valueOf(ProcessHandle.current().pid()));
			cmd.add(currentJar.toAbsolutePath().toString());
			cmd.add(pending.toAbsolutePath().toString());
			new ProcessBuilder(cmd)
					.redirectErrorStream(true)
					.redirectOutput(workDir.resolve("update.log").toFile())
					.start();
		} catch (IOException | RuntimeException ignored) {
			// If this fails the old version keeps working; the update can be retried next time.
		}
	}
}
