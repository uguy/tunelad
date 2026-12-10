package org.tunelad.load;

/**
 * Injection profile of {@link ExploreSimulation}: new visits per second, and for how many seconds. Each setting is read
 * from the system property {@code tunelad.explore.<name>}, then from the environment variable
 * {@code TUNELAD_EXPLORE_<NAME>}, then defaults.
 */
record ExploreConfig(int rate, int seconds) {

	static ExploreConfig load() {
		var config = new ExploreConfig(read("rate", 1), read("seconds", 30));
		config.validate();
		return config;
	}

	void validate() {
		if (rate < 1 || seconds < 1) {
			throw new IllegalArgumentException("tunelad.explore.rate and seconds must be at least 1");
		}
	}

	private static int read(String name, int fallback) {
		var value = System.getProperty("tunelad.explore." + name);
		if (value == null || value.isBlank()) {
			value = System.getenv("TUNELAD_EXPLORE_" + name.toUpperCase());
		}
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			return Integer.parseInt(value.trim());
		}
		catch (NumberFormatException e) {
			throw new IllegalArgumentException("tunelad.explore." + name + " must be an integer, got '" + value + "'");
		}
	}
}
