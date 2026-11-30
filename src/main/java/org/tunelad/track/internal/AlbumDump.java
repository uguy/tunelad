package org.tunelad.track.internal;

import reactor.core.publisher.Flux;

/** The thesession.org data dump as the recordings import reads it: one record per element of its JSON array. */
interface AlbumDump {

	/** recordings.json: one element per tune on a track of a recording. */
	Flux<RecordingRow> recordings();
}
