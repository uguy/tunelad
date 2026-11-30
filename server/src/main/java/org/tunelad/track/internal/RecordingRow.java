package org.tunelad.track.internal;

/** One element of the dump's recordings.json: one tune on a track of a recording. {@code tuneId} is empty when unresolved. */
record RecordingRow(String id, String artist, String recording, String track, String number, String tune, String tuneId) {}
