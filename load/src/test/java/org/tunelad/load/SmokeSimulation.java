package org.tunelad.load;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.global;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * One user: an anonymous read, then an authenticated call as alice. Proves the setup, the token helper and the report.
 */
public class SmokeSimulation extends Simulation {

	private static final String BASE_URL = System.getProperty("tunelad.baseUrl", "http://localhost:8080");
	private static final String KEYCLOAK_URL = System.getProperty("tunelad.keycloakUrl", "http://localhost:8180");

	private static String token;

	@Override
	public void before() {
		token = KeycloakToken.fetch(KEYCLOAK_URL, "alice", "alice");
	}

	public SmokeSimulation() {
		ScenarioBuilder smoke = scenario("Smoke")
				.exec(http("List tracks (anonymous)").get("/api/tracks").check(status().is(200)))
				.exec(http("Who am I (alice)").get("/api/me")
						.header("Authorization", session -> "Bearer " + token)
						.check(status().is(200)));

		setUp(smoke.injectOpen(atOnceUsers(1)))
				.protocols(http.baseUrl(BASE_URL).acceptHeader("application/json"))
				.assertions(global().successfulRequests().percent().is(100.0));
	}
}
