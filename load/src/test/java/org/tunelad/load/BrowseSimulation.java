package org.tunelad.load;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.jmesPath;
import static io.gatling.javaapi.core.CoreDsl.rampUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Anonymous browsing of a seeded stack: the Track list and its next page, Track search, a Track with its Comments and
 * Performances, a Tune with its Tracks, a Set. Open injection that ramps up, holds, then ramps down. Run the seed first.
 * Checks flag a bad status or a missing field in the report; no assertion fails the run.
 */
public class BrowseSimulation extends Simulation {

	private static final String BASE_URL = System.getProperty("tunelad.baseUrl", "http://localhost:8080");
	private static final ObjectMapper JSON = new ObjectMapper();

	private static List<String> trackIds;
	private static List<String> tuneIds;
	private static List<String> setIds;

	@Override
	public void before() {
		trackIds = firstIds("/api/tracks?limit=100");
		tuneIds = firstIds("/api/tunes?limit=100");
		setIds = firstIds("/api/sets?limit=100");
		if (trackIds.isEmpty() || tuneIds.isEmpty() || setIds.isEmpty()) {
			throw new IllegalStateException("The stack has no Track, Tune or Set to browse: run SeedSimulation first");
		}
	}

	public BrowseSimulation() {
		var config = BrowseConfig.load();

		ChainBuilder trackList = exec(http("Track list, first page").get("/api/tracks?limit=20")
				.check(status().is(200), jmesPath("items").exists(), jmesPath("nextCursor").optional().saveAs("cursor")))
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.doIf(session -> session.contains("cursor") && session.get("cursor") != null)
				.then(exec(http("Track list, next page").get("/api/tracks?limit=20&after=#{cursor}")
						.check(status().is(200), jmesPath("items").exists())));

		ChainBuilder search = exec(http("Track search").get("/api/tracks/search?q=Seed&limit=20")
				.check(status().is(200), jmesPath("items").exists()));

		ChainBuilder trackDetail = exec(session -> session.set("trackId", pick(trackIds)))
				.exec(http("Track detail").get("/api/tracks/#{trackId}")
						.check(status().is(200), jmesPath("id").isEL("#{trackId}")))
				.exec(http("Track comments").get("/api/tracks/#{trackId}/comments").check(status().is(200)))
				.exec(http("Track performances").get("/api/tracks/#{trackId}/performances").check(status().in(200, 404)));

		ChainBuilder tune = exec(session -> session.set("tuneId", pick(tuneIds)))
				.exec(http("Tune detail").get("/api/tunes/#{tuneId}")
						.check(status().is(200), jmesPath("id").isEL("#{tuneId}")))
				.exec(http("Tune tracks").get("/api/tunes/#{tuneId}/tracks")
						.check(status().is(200), jmesPath("items").exists()));

		ChainBuilder set = exec(session -> session.set("setId", pick(setIds)))
				.exec(http("Set detail").get("/api/sets/#{setId}")
						.check(status().is(200), jmesPath("id").isEL("#{setId}")));

		ScenarioBuilder browse = scenario("Browse")
				.exec(trackList)
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.exec(search)
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.exec(trackDetail)
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.exec(tune)
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.exec(set);

		setUp(browse.injectOpen(
				rampUsersPerSec(1).to(config.peakRate()).during(Duration.ofSeconds(config.rampSeconds())),
				constantUsersPerSec(config.peakRate()).during(Duration.ofSeconds(config.holdSeconds())),
				rampUsersPerSec(config.peakRate()).to(1).during(Duration.ofSeconds(config.rampSeconds()))))
				.protocols(http.baseUrl(BASE_URL).acceptHeader("application/json"));
	}

	private static String pick(List<String> ids) {
		return ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
	}

	/** Setup code, blocking on purpose: the ids of the first page of a list endpoint. */
	private static List<String> firstIds(String path) {
		var request = HttpRequest.newBuilder(URI.create(BASE_URL + path)).header("Accept", "application/json").build();
		try {
			var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IllegalStateException(path + " answered " + response.statusCode() + " (is the backend running?)");
			}
			var ids = new ArrayList<String>();
			for (JsonNode item : JSON.readTree(response.body()).path("items")) {
				ids.add(item.path("id").asText());
			}
			return ids;
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot reach " + BASE_URL + " (backend running?)", e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}
}
