package org.tunelad.tune.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.JsonDump;
import reactor.core.publisher.Flux;

/** adactio/TheSession-data on GitHub, streamed when an import runs; nothing is stored. */
@Component
class GithubTuneDump implements TuneDump {

	private final JsonDump dump;

	GithubTuneDump(@Value("${tunelad.tune.dump-url:" + JsonDump.DEFAULT_URL + "}") String url) {
		this.dump = new JsonDump(url);
	}

	@Override
	public Flux<TuneSettingRow> tunes() {
		return dump.rows("tunes.json", TuneSettingRow.class);
	}

	@Override
	public Flux<AliasRow> aliases() {
		return dump.rows("aliases.json", AliasRow.class);
	}
}
