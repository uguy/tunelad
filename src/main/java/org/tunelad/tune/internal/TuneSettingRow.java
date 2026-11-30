package org.tunelad.tune.internal;

/** One element of the dump's tunes.json: one setting of a tune. Every value is a string, as the dump writes them. */
record TuneSettingRow(String tuneId, String settingId, String name, String type, String meter, String mode, String abc,
		String composer) {}
