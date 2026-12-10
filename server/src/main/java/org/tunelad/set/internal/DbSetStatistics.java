package org.tunelad.set.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.StatisticsLimit;
import org.tunelad.set.SetCatalog;
import org.tunelad.set.SetDTO;
import org.tunelad.set.SetStatistics;
import org.tunelad.set.TunePairCount;
import org.tunelad.set.TuneSetCount;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads the aggregates straight from set_sets and set_set_tunes. */
@Component
class DbSetStatistics implements SetStatistics {

	private final DatabaseClient client;
	private final SetCatalog sets;

	DbSetStatistics(DatabaseClient client, SetCatalog sets) {
		this.client = client;
		this.sets = sets;
	}

	@Override
	public Flux<TuneSetCount> mostPlayedTunes(int limit) {
		return client.sql("""
						SELECT tune_id, count(DISTINCT set_id) AS sets FROM set_set_tunes
						GROUP BY tune_id ORDER BY sets DESC, tune_id LIMIT :limit""")
				.bind("limit", StatisticsLimit.clamp(limit))
				.map(row -> new TuneSetCount(row.get("tune_id", String.class), row.get("sets", Long.class))).all();
	}

	@Override
	public Flux<TunePairCount> tunePairs(int limit) {
		return client.sql("""
						SELECT a.tune_id AS first_id, b.tune_id AS second_id, count(DISTINCT a.set_id) AS sets
						FROM set_set_tunes a JOIN set_set_tunes b ON b.set_id = a.set_id AND b.position = a.position + 1
						GROUP BY a.tune_id, b.tune_id ORDER BY sets DESC, first_id, second_id LIMIT :limit""")
				.bind("limit", StatisticsLimit.clamp(limit))
				.map(row -> new TunePairCount(row.get("first_id", String.class), row.get("second_id", String.class),
						row.get("sets", Long.class))).all();
	}

	@Override
	public Flux<SetDTO> setsContaining(Collection<String> tuneIds, int limit) {
		var wanted = tuneIds.stream().distinct().toList();
		if (wanted.isEmpty()) {
			return Flux.empty();
		}
		return client.sql("""
						SELECT s.id FROM set_sets s
						WHERE (SELECT count(DISTINCT i.tune_id) FROM set_set_tunes i WHERE i.set_id = s.id AND i.tune_id IN (:ids)) = :wanted
						ORDER BY s.created_at DESC, s.id LIMIT :limit""")
				.bind("ids", wanted).bind("wanted", (long) wanted.size()).bind("limit", StatisticsLimit.clamp(limit))
				.map(row -> row.get("id", String.class)).all().collectList()
				// findAllById answers oldest first: put the newest first again
				.flatMapMany(ids -> sets.findAllById(ids).collect(Collectors.toMap(SetDTO::id, Function.identity()))
						.flatMapMany(byId -> Flux.fromIterable(ids).flatMap(id -> Mono.justOrEmpty(byId.get(id)), 1)));
	}
}
