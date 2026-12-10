package org.tunelad.load;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.jmesPath;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * One Explore visit as alice: list the Dashboards, read one, then run the queries its program names, as the browser does.
 * Needs the backend started with {@code tunelad.explore.enabled=true}. Queries are limited per Account (burst of 120, then
 * 60 a minute by default) and every user here is alice, so the default rate stays under that limit and the run asserts
 * that every request succeeds, a 429 included as a failure.
 */
public class ExploreSimulation extends Simulation {

	private static final String BASE_URL = System.getProperty("tunelad.baseUrl", "http://localhost:8080");
	private static final String KEYCLOAK_URL = System.getProperty("tunelad.keycloakUrl", "http://localhost:8180");

	private static String token;

	@Override
	public void before() {
		token = KeycloakToken.fetch(KEYCLOAK_URL, "alice", "alice");
	}

	public ExploreSimulation() {
		var config = ExploreConfig.load();

		ScenarioBuilder visit = scenario("Explore")
				.exec(http("Dashboard list").get("/api/explore/dashboards")
						.check(status().is(200), jmesPath("[].id").ofList().saveAs("dashboardIds")))
				.exec(session -> {
					List<String> ids = session.getList("dashboardIds");
					return session.set("dashboardId", ids.get(ThreadLocalRandom.current().nextInt(ids.size())));
				})
				.pause(Duration.ofMillis(500), Duration.ofSeconds(2))
				.exec(http("Dashboard read").get("/api/explore/dashboards/#{dashboardId}")
						.check(status().is(200), jmesPath("id").isEL("#{dashboardId}"),
								regex("Query\\(\\\\?\"([a-z_]+)").findAll().saveAs("queries")))
				.foreach("#{queries}", "query").on(
						exec(http("Dashboard query").get("/api/explore/queries/#{query}")
								.check(status().is(200)))
								.pause(Duration.ofMillis(200), Duration.ofSeconds(1)));

		setUp(visit.injectOpen(constantUsersPerSec(config.rate()).during(Duration.ofSeconds(config.seconds()))))
				.protocols(http.baseUrl(BASE_URL).acceptHeader("application/json")
						.header("Authorization", session -> "Bearer " + token))
				.assertions(global().successfulRequests().percent().is(100.0));
	}
}
