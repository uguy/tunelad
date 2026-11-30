package org.tunelad.load;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.core.Simulation;

import java.util.Map;
import java.util.Queue;
import java.util.stream.Collectors;

import static io.gatling.javaapi.http.HttpDsl.ByteArrayBodyPart;
import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.http.HttpDsl.StringBodyPart;
import static io.gatling.javaapi.core.CoreDsl.asLongAs;
import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Fills the stack through the REST API, as alice: Tunes, Albums, Sets, Tracks (multipart upload of a generated WAV, with
 * its Set and Performances), then Comments. Idempotent: it tops up to the targets (see {@link SeedConfig}) and creates
 * only what is missing. Run one seed at a time.
 */
public class SeedSimulation extends Simulation {

	private static final String BASE_URL = System.getProperty("tunelad.baseUrl", "http://localhost:8080");
	private static final String KEYCLOAK_URL = System.getProperty("tunelad.keycloakUrl", "http://localhost:8180");
	private static final String[] DANCE_TYPES = {"jig", "reel", "hornpipe", "slide", "polka", "slip jig", "waltz", "barndance"};
	private static final String IDX = "idx";

	private static final SeedConfig CONFIG = SeedConfig.load();
	private static String token;
	private static SeedState state;

	@Override
	public void before() {
		token = KeycloakToken.fetch(KEYCLOAK_URL, "alice", "alice");
		state = SeedState.discover(BASE_URL, CONFIG);
		System.out.printf("Seed plan: %d tunes, %d albums, %d tracks and %d comments to create; %d sets to post (config %s)%n",
				state.tunesToCreate.size(), state.albumsToCreate.size(), state.tracksToCreate.size(),
				state.commentsToPost.size(), state.setsToPost.size(), CONFIG);
	}

	public SeedSimulation() {
		var tunes = worker("Seed tunes", () -> state.tunesToCreate, http("Create tune").post("/api/tunes")
				.header("Authorization", SeedSimulation::bearer)
				.header("Content-Type", "application/json")
				.body(StringBody(s -> """
						{"name":"%s","danceType":"%s"}""".formatted(SeedState.tuneName(idx(s)), DANCE_TYPES[idx(s) % DANCE_TYPES.length])))
				.check(status().is(201), jsonPath("$.id").saveAs("createdId")),
				remember(s -> state.tuneIds[idx(s)] = s.getString("createdId")));

		var albums = worker("Seed albums", () -> state.albumsToCreate, http("Create album").post("/api/albums")
				.header("Authorization", SeedSimulation::bearer)
				.header("Content-Type", "application/json")
				.body(StringBody(s -> """
						{"title":"%s","artist":"%s"}""".formatted(SeedState.albumTitle(idx(s)), SeedState.albumArtist(idx(s)))))
				.check(status().is(201)));

		var sets = worker("Seed sets", () -> state.setsToPost, http("Create set").post("/api/sets")
				.header("Authorization", SeedSimulation::bearer)
				.header("Content-Type", "application/json")
				.body(StringBody(s -> "{\"tuneIds\":[" + SeedState.setWindow(idx(s), CONFIG.tunes()).stream()
						.map(t -> "\"" + state.tuneIds[t] + "\"").collect(Collectors.joining(",")) + "]}"))
				.check(status().in(200, 201), jsonPath("$.id").saveAs("createdId")),
				remember(s -> state.setIds[idx(s)] = s.getString("createdId")));

		var tracks = worker("Seed tracks", () -> state.tracksToCreate, http("Upload track").post("/api/tracks")
				.header("Authorization", SeedSimulation::bearer)
				.asMultipartForm()
				.bodyPart(ByteArrayBodyPart("file", s -> WavGenerator.wav(idx(s))).fileName(s -> "seed-track-%05d.wav".formatted(idx(s))).contentType("audio/wav"))
				.bodyPart(StringBodyPart("title", s -> SeedState.trackTitle(idx(s))))
				.bodyPart(StringBodyPart("artist", s -> SeedState.albumArtist(idx(s) % CONFIG.albums())))
				.bodyPart(StringBodyPart("album", s -> SeedState.albumTitle(idx(s) % CONFIG.albums())))
				.bodyPart(StringBodyPart("setId", s -> state.setIds[idx(s) % CONFIG.sets()]))
				.bodyPart(StringBodyPart("performances", s -> performances(state.tunesInSet[idx(s) % CONFIG.sets()])))
				.check(status().is(201), jsonPath("$.id").saveAs("createdId")),
				remember(s -> state.trackIds[idx(s)] = s.getString("createdId")));

		var comments = worker("Seed comments", () -> state.commentsToPost, http("Comment on track")
				.post(s -> "/api/tracks/" + state.trackIds[idx(s)] + "/comments")
				.header("Authorization", SeedSimulation::bearer)
				.header("Content-Type", "application/json")
				.body(StringBody(s -> "{\"text\":\"" + SeedState.commentText(idx(s), (int) (System.nanoTime() % 100000)) + "\"}"))
				.check(status().is(201)));

		int n = CONFIG.parallelism();
		setUp(tunes.injectOpen(atOnceUsers(n)).andThen(
				albums.injectOpen(atOnceUsers(n)).andThen(
						sets.injectOpen(atOnceUsers(n)).andThen(
								tracks.injectOpen(atOnceUsers(n)).andThen(
										comments.injectOpen(atOnceUsers(n)))))))
				.protocols(http.baseUrl(BASE_URL).acceptHeader("application/json"))
				.assertions(global().successfulRequests().percent().is(100.0));
	}

	/** {@code parallelism} users, each taking indexes from the queue until it is empty and running the request. */
	private static ScenarioBuilder worker(String name, java.util.function.Supplier<Queue<Integer>> queue, io.gatling.javaapi.http.HttpRequestActionBuilder request) {
		return worker(name, queue, request, exec(s -> s));
	}

	private static ScenarioBuilder worker(String name, java.util.function.Supplier<Queue<Integer>> queue, io.gatling.javaapi.http.HttpRequestActionBuilder request, ChainBuilder afterwards) {
		return scenario(name).exec(asLongAs(s -> !queue.get().isEmpty()).on(
				exec(s -> {
					Integer next = queue.get().poll();
					return s.set(IDX, next == null ? -1 : next);
				}).exitHereIf(s -> s.getInt(IDX) < 0).exec(request).exec(afterwards)));
	}

	private static ChainBuilder remember(java.util.function.Consumer<Session> action) {
		return exec(s -> {
			action.accept(s);
			return s;
		});
	}

	private static int idx(Session s) {
		return s.getInt(IDX);
	}

	private static String bearer(Session s) {
		return "Bearer " + token;
	}

	private static String performances(int tunesInSet) {
		return java.util.stream.IntStream.range(0, tunesInSet)
				.mapToObj(i -> "{\"startOffsetSeconds\":" + i * 0.1 + "}")
				.collect(Collectors.joining(",", "[", "]"));
	}
}
