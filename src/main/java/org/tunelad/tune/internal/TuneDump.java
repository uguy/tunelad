package org.tunelad.tune.internal;

import reactor.core.publisher.Flux;

/** The thesession.org data dump: one record per element of its JSON arrays. */
interface TuneDump {

	/** tunes.json: one element per setting. */
	Flux<TuneSettingRow> tunes();

	/** aliases.json: one element per alias. */
	Flux<AliasRow> aliases();
}
