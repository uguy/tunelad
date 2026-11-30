package org.tunelad.track.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.JsonDump;
import reactor.core.publisher.Flux;

/** adactio/TheSession-data on GitHub, streamed when an import runs; nothing is stored. */
@Component
class GithubAlbumDump implements AlbumDump {

	private final JsonDump dump;

	GithubAlbumDump(@Value("${tunelad.track.dump-url:" + JsonDump.DEFAULT_URL + "}") String url) {
		this.dump = new JsonDump(url);
	}

	@Override
	public Flux<RecordingRow> recordings() {
		return dump.rows("recordings.json", RecordingRow.class);
	}
}
