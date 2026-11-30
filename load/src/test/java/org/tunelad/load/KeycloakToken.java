package org.tunelad.load;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches a bearer token for a test user from the local Keycloak with the password grant. Blocking on purpose: it runs
 * once, before the simulation starts, in load-tool code (not on a WebFlux request path).
 */
final class KeycloakToken {

	private static final Pattern ACCESS_TOKEN = Pattern.compile("\"access_token\"\\s*:\\s*\"([^\"]+)\"");

	private KeycloakToken() {
	}

	static String fetch(String keycloakUrl, String username, String password) {
		var form = "grant_type=password&client_id=tunelad&client_secret=tunelad-dev-secret&username=" + enc(username) + "&password=" + enc(password);
		var request = HttpRequest.newBuilder(URI.create(keycloakUrl + "/realms/tunelad/protocol/openid-connect/token"))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form))
				.build();
		try {
			var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IllegalStateException("Keycloak answered " + response.statusCode() + ": " + response.body());
			}
			Matcher matcher = ACCESS_TOKEN.matcher(response.body());
			if (!matcher.find()) {
				throw new IllegalStateException("No access_token in the Keycloak response");
			}
			return matcher.group(1);
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot reach Keycloak at " + keycloakUrl + " (docker compose up -d?)", e);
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
