package org.tunelad.load;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the seed has to do: the ids of the seeded items already there, and a queue of the indexes still to create.
 * Found by paging the public API before the simulation starts (setup code, not measured traffic, blocking on purpose).
 */
final class SeedState {

	private static final ObjectMapper JSON = new ObjectMapper();
	private static final Pattern INDEX = Pattern.compile(" (\\d+)$");
	private static final int PAGE = 100;

	final String[] tuneIds;
	final String[] setIds;
	final String[] trackIds;
	final int[] tunesInSet;
	final ConcurrentLinkedQueue<Integer> tunesToCreate = new ConcurrentLinkedQueue<>();
	final ConcurrentLinkedQueue<Integer> albumsToCreate = new ConcurrentLinkedQueue<>();
	final ConcurrentLinkedQueue<Integer> setsToPost = new ConcurrentLinkedQueue<>();
	final ConcurrentLinkedQueue<Integer> tracksToCreate = new ConcurrentLinkedQueue<>();
	final ConcurrentLinkedQueue<Integer> commentsToPost = new ConcurrentLinkedQueue<>();

	private SeedState(SeedConfig config) {
		tuneIds = new String[config.tunes()];
		setIds = new String[config.sets()];
		trackIds = new String[config.tracks()];
		tunesInSet = new int[config.sets()];
	}

	static String tuneName(int i) {
		return "Seed Tune %05d".formatted(i);
	}

	static String albumTitle(int i) {
		return "Seed Album %05d".formatted(i);
	}

	static String albumArtist(int albumIndex) {
		return "Seed Artist %02d".formatted(albumIndex % 10);
	}

	static String trackTitle(int i) {
		return "Seed Track %05d".formatted(i);
	}

	static String commentText(int trackIndex, int n) {
		return "Seed comment %d on track %05d".formatted(n, trackIndex);
	}

	/** The seeded tunes of the set at this index: a window of up to three consecutive tunes (fewer if the catalogue is small). */
	static List<Integer> setWindow(int setIndex, int tunes) {
		int size = Math.min(1 + setIndex % 3, tunes);
		var window = new ArrayList<Integer>();
		for (int k = 0; k < size; k++) {
			window.add((setIndex * 3 + k) % tunes);
		}
		return window;
	}

	static SeedState discover(String baseUrl, SeedConfig config) {
		var state = new SeedState(config);
		var http = HttpClient.newHttpClient();

		var albums = new boolean[config.albums()];
		forEachItem(http, baseUrl, "/api/tunes?q=" + enc("Seed Tune") + "&", item -> mark(item.path("name").asText(), state.tuneIds, item.path("id").asText()));
		forEachItem(http, baseUrl, "/api/albums?", item -> {
			int i = indexOf(item.path("title").asText(), "Seed Album");
			if (i >= 0 && i < albums.length) {
				albums[i] = true;
			}
		});
		forEachItem(http, baseUrl, "/api/tracks?", item -> mark(item.path("title").asText(), state.trackIds, item.path("id").asText(), "Seed Track"));

		for (int i = 0; i < config.tunes(); i++) {
			if (state.tuneIds[i] == null) {
				state.tunesToCreate.add(i);
			}
		}
		for (int i = 0; i < config.albums(); i++) {
			if (!albums[i]) {
				state.albumsToCreate.add(i);
			}
		}
		for (int i = 0; i < config.sets(); i++) {
			state.setsToPost.add(i);
			state.tunesInSet[i] = setWindow(i, config.tunes()).size();
		}
		for (int i = 0; i < config.tracks(); i++) {
			if (state.trackIds[i] == null) {
				state.tracksToCreate.add(i);
			}
		}
		state.planComments(http, baseUrl, config);
		return state;
	}

	/** Spreads the comment target over the seeded tracks, minus the comments they already have. */
	private void planComments(HttpClient http, String baseUrl, SeedConfig config) {
		int tracks = config.tracks();
		for (int i = 0; i < tracks; i++) {
			long existing = 0;
			if (trackIds[i] != null) {
				existing = countComments(http, baseUrl, trackIds[i]);
			}
			int wanted = config.comments() / tracks + (i < config.comments() % tracks ? 1 : 0);
			for (long n = existing; n < wanted; n++) {
				commentsToPost.add(i);
			}
		}
	}

	private static long countComments(HttpClient http, String baseUrl, String trackId) {
		return get(http, baseUrl + "/api/tracks/comment-counts?ids=" + enc(trackId)).path(trackId).asLong(0);
	}

	private static void mark(String name, String[] ids, String id) {
		mark(name, ids, id, "Seed Tune");
	}

	private static void mark(String name, String[] ids, String id, String prefix) {
		int i = indexOf(name, prefix);
		if (i >= 0 && i < ids.length) {
			ids[i] = id;
		}
	}

	private static int indexOf(String name, String prefix) {
		if (!name.startsWith(prefix)) {
			return -1;
		}
		Matcher m = INDEX.matcher(name);
		return m.find() ? Integer.parseInt(m.group(1)) : -1;
	}

	private static void forEachItem(HttpClient http, String baseUrl, String pathWithQuery, java.util.function.Consumer<JsonNode> action) {
		String after = null;
		do {
			var url = baseUrl + pathWithQuery + (pathWithQuery.endsWith("?") || pathWithQuery.endsWith("&") ? "" : "&")
					+ "limit=" + PAGE + (after == null ? "" : "&after=" + enc(after));
			var page = get(http, url);
			page.path("items").forEach(action);
			after = page.path("nextCursor").isNull() || page.path("nextCursor").isMissingNode() ? null : page.path("nextCursor").asText();
		}
		while (after != null);
	}

	private static JsonNode get(HttpClient http, String url) {
		try {
			var response = http.send(HttpRequest.newBuilder(URI.create(url)).header("Accept", "application/json").GET().build(),
					HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IllegalStateException("GET " + url + " answered " + response.statusCode());
			}
			return JSON.readTree(response.body());
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot reach " + url + " (backend running?)", e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	private static String enc(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}
}
