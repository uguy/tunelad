package org.tunelad.load;

/**
 * Injection profile of {@link BrowseSimulation}: users per second at the peak, and the length of each phase. Each
 * setting is read from the system property {@code tunelad.browse.<name>}, then from the environment variable
 * {@code TUNELAD_BROWSE_<NAME>}, then defaults.
 */
record BrowseConfig(int peakRate, int rampSeconds, int holdSeconds) {

	static BrowseConfig load() {
		var config = new BrowseConfig(read("peakRate", 10), read("rampSeconds", 30), read("holdSeconds", 60));
		config.validate();
		return config;
	}

	void validate() {
		if (peakRate < 1) {
			throw new IllegalArgumentException("tunelad.browse.peakRate must be at least 1");
		}
		if (rampSeconds < 1 || holdSeconds < 1) {
			throw new IllegalArgumentException("tunelad.browse.rampSeconds and holdSeconds must be at least 1");
		}
	}

	private static int read(String name, int fallback) {
		var value = System.getProperty("tunelad.browse." + name);
		if (value == null || value.isBlank()) {
			value = System.getenv("TUNELAD_BROWSE_" + name.toUpperCase());
		}
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			return Integer.parseInt(value.trim());
		}
		catch (NumberFormatException e) {
			throw new IllegalArgumentException("tunelad.browse." + name + " must be an integer, got '" + value + "'");
		}
	}
}
