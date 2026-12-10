package org.tunelad.explore.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/** The fixed Dashboards: metadata here, each program an OpenUI Lang file on the classpath, read once at startup. */
public final class Dashboards {

	/** @param program OpenUI Lang text whose figures come from {@code Query} calls the browser runs */
	public record Definition(String id, String title, String description, String program) {}

	private static final String DIRECTORY = "/explore/dashboards/";

	private static final List<Definition> ALL = List.of(
			definition("dance-types", "Dance types", "How many Tunes there are of each Dance type."),
			definition("top-tunes", "Most played Tunes", "The Tunes that appear in the most Sets."),
			definition("tune-pairs", "Tunes played together",
					"The pairs of Tunes most often played one right after the other in a Set."),
			definition("top-artists", "Artists by Tracks", "The Artists with the most Tracks."),
			definition("tracks-over-time", "Tracks added over time", "How many Tracks were added each month."),
			definition("keys", "Keys", "The usual keys of the Tunes."));

	private Dashboards() {
	}

	public static List<Definition> all() {
		return ALL;
	}

	public static Optional<Definition> find(String id) {
		return ALL.stream().filter(dashboard -> dashboard.id().equals(id)).findFirst();
	}

	private static Definition definition(String id, String title, String description) {
		return new Definition(id, title, description, program(id));
	}

	/** Fails class initialisation, so the application does not start, when a Dashboard has no program. */
	static String program(String id) {
		var path = DIRECTORY + id + ".openui";
		try (var in = Dashboards.class.getResourceAsStream(path)) {
			if (in == null) throw new IllegalStateException("Dashboard " + id + " has no program: missing classpath resource " + path);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Dashboard " + id + " program unreadable: " + path, e);
		}
	}
}
