package org.tunelad.load;

/**
 * Targets and parallelism of {@link SeedSimulation}. Each setting is read from the system property
 * {@code tunelad.seed.<name>}, then from the environment variable {@code TUNELAD_SEED_<NAME>}, then defaults.
 */
record SeedConfig(int tunes, int albums, int sets, int tracks, int comments, int parallelism) {

	static SeedConfig load() {
		var config = new SeedConfig(
				read("tunes", 200),
				read("albums", 20),
				read("sets", 100),
				read("tracks", 100),
				read("comments", 200),
				read("parallelism", 4));
		config.validate();
		return config;
	}

	void validate() {
		if (parallelism < 1) {
			throw new IllegalArgumentException("tunelad.seed.parallelism must be at least 1");
		}
		if (tracks > 0 && (sets < 1 || albums < 1)) {
			throw new IllegalArgumentException("Seeded tracks need at least one set and one album");
		}
		if (sets > 0 && tunes < 1) {
			throw new IllegalArgumentException("Seeded sets need at least one tune");
		}
		if (comments > 0 && tracks < 1) {
			throw new IllegalArgumentException("Seeded comments need at least one track");
		}
	}

	private static int read(String name, int fallback) {
		var value = System.getProperty("tunelad.seed." + name);
		if (value == null || value.isBlank()) {
			value = System.getenv("TUNELAD_SEED_" + name.toUpperCase());
		}
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			var parsed = Integer.parseInt(value.trim());
			if (parsed < 0) {
				throw new NumberFormatException();
			}
			return parsed;
		}
		catch (NumberFormatException e) {
			throw new IllegalArgumentException("tunelad.seed." + name + " must be a non-negative integer, got '" + value + "'");
		}
	}
}
