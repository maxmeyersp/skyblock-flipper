package com.sbflipper.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.zip.GZIPInputStream;

/** Small HTTP helper: gzip downloads (the auction pages shrink by half) and "only if changed" requests. */
public final class Http {
	/**
	 * @param status       200, or 304 when the data has not changed since {@code ifModifiedSince}
	 * @param ageSeconds   how long ago the server cached this answer
	 * @param lastModified value to pass back next time
	 */
	public record Response(int status, String body, long ageSeconds, String lastModified) {}

	private final HttpClient client = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	private HttpRequest.Builder request(String url) {
		return HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60))
				.header("User-Agent", "SkyBlockFlipper-mod")
				.header("Accept-Encoding", "gzip");
	}

	public String get(String url) throws IOException {
		Response r = get(url, null);
		if (r.status() != 200) throw new IOException("HTTP " + r.status() + " from " + url);
		return r.body();
	}

	public Response get(String url, String ifModifiedSince) throws IOException {
		HttpRequest.Builder req = request(url);
		if (ifModifiedSince != null) req.header("If-Modified-Since", ifModifiedSince);
		try {
			HttpResponse<InputStream> res = client.send(req.build(), HttpResponse.BodyHandlers.ofInputStream());
			long age = res.headers().firstValue("age").map(Http::parseLong).orElse(0L);
			String lastModified = res.headers().firstValue("last-modified").orElse(null);
			try (InputStream raw = res.body()) {
				if (res.statusCode() == 304) return new Response(304, "", age, ifModifiedSince);
				boolean gzip = res.headers().firstValue("content-encoding").orElse("").contains("gzip");
				InputStream in = gzip ? new GZIPInputStream(raw) : raw;
				String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
				return new Response(res.statusCode(), body, age, lastModified);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
	}

	public void download(String url, Path target) throws IOException {
		Path tmp = target.resolveSibling(target.getFileName() + ".part");
		try {
			HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(3))
					.header("User-Agent", "SkyBlockFlipper-mod").build();
			HttpResponse<Path> res = client.send(req, HttpResponse.BodyHandlers.ofFile(tmp));
			if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + " from " + url);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		}
	}

	private static long parseLong(String s) {
		try {
			return Long.parseLong(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
