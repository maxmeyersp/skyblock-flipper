package com.sbflipper.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/**
 * Downloads and caches market data. Everything runs off the game thread.
 * Hypixel refreshes these endpoints about once a minute, so we never fetch more often than that.
 */
public final class Market {
	private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
	private static final String AUCTIONS_URL = "https://api.hypixel.net/v2/skyblock/auctions?page=";
	private static final long PRICE_TTL_MS = 60_000;
	private static final long RECIPE_TTL_MS = 24L * 60 * 60 * 1000;

	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	private final ExecutorService executor = Executors.newFixedThreadPool(4, r -> {
		Thread t = new Thread(r, "sbflipper-net");
		t.setDaemon(true);
		return t;
	});
	private final Path cacheDir;

	private volatile Bazaar bazaar;
	private volatile long bazaarAt;
	private volatile Auctions auctions;
	private volatile long auctionsAt;
	private volatile List<Recipe> recipes;
	private CompletableFuture<Auctions> auctionsLoading;

	public Market(Path cacheDir) {
		this.cacheDir = cacheDir;
	}

	public CompletableFuture<Bazaar> bazaar() {
		if (bazaar != null && System.currentTimeMillis() - bazaarAt < PRICE_TTL_MS) {
			return CompletableFuture.completedFuture(bazaar);
		}
		return CompletableFuture.supplyAsync(() -> {
			Bazaar b = Bazaar.parse(get(BAZAAR_URL));
			bazaar = b;
			bazaarAt = System.currentTimeMillis();
			return b;
		}, executor);
	}

	/** All BIN auctions. Fetches every page in parallel (about 50 pages, a few seconds). */
	public synchronized CompletableFuture<Auctions> auctions() {
		if (auctions != null && System.currentTimeMillis() - auctionsAt < PRICE_TTL_MS) {
			return CompletableFuture.completedFuture(auctions);
		}
		if (auctionsLoading != null && !auctionsLoading.isDone()) return auctionsLoading;
		auctionsLoading = CompletableFuture.supplyAsync(() -> {
			Auctions.Page first = Auctions.parsePage(get(AUCTIONS_URL + 0));
			List<Auctions.Listing> all = new ArrayList<>(first.listings());
			Semaphore limit = new Semaphore(6);
			List<CompletableFuture<Auctions.Page>> pages = new ArrayList<>();
			for (int page = 1; page < first.totalPages(); page++) {
				int p = page;
				pages.add(CompletableFuture.supplyAsync(() -> {
					limit.acquireUninterruptibly();
					try {
						return Auctions.parsePage(get(AUCTIONS_URL + p));
					} finally {
						limit.release();
					}
				}));
			}
			for (CompletableFuture<Auctions.Page> page : pages) all.addAll(page.join().listings());
			Auctions a = new Auctions(all);
			auctions = a;
			auctionsAt = System.currentTimeMillis();
			return a;
		}, executor);
		return auctionsLoading;
	}

	/** Recipes from the NEU repo, downloaded at most once a day and cached on disk. */
	public CompletableFuture<List<Recipe>> recipes() {
		if (recipes != null) return CompletableFuture.completedFuture(recipes);
		return CompletableFuture.supplyAsync(() -> {
			try {
				Files.createDirectories(cacheDir);
				Path zip = cacheDir.resolve("neu-repo.zip");
				boolean fresh = Files.exists(zip)
						&& System.currentTimeMillis() - Files.getLastModifiedTime(zip).toMillis() < RECIPE_TTL_MS;
				if (!fresh) download(NeuRepo.ZIP_URL, zip);
				try (InputStream in = Files.newInputStream(zip)) {
					recipes = NeuRepo.parseZip(in);
				}
				return recipes;
			} catch (IOException e) {
				throw new RuntimeException("Could not load recipes: " + e.getMessage(), e);
			}
		}, executor);
	}

	/** Forget cached prices and recipes so the next command fetches fresh data. */
	public void clear() {
		bazaarAt = 0;
		auctionsAt = 0;
		recipes = null;
		try {
			Files.deleteIfExists(cacheDir.resolve("neu-repo.zip"));
		} catch (IOException ignored) {
		}
	}

	private HttpRequest.Builder request(String url) {
		return HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60))
				.header("User-Agent", "SkyBlockFlipper-mod");
	}

	private String get(String url) {
		try {
			HttpResponse<String> res = http.send(request(url).build(), HttpResponse.BodyHandlers.ofString());
			if (res.statusCode() != 200) throw new RuntimeException("HTTP " + res.statusCode() + " from " + url);
			return res.body();
		} catch (IOException e) {
			throw new RuntimeException("Network error: " + e.getMessage(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new RuntimeException(e);
		}
	}

	private void download(String url, Path target) throws IOException {
		Path tmp = target.resolveSibling(target.getFileName() + ".part");
		try {
			HttpResponse<Path> res = http.send(request(url).build(), HttpResponse.BodyHandlers.ofFile(tmp));
			if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + " downloading recipes");
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException(e);
		}
	}
}
