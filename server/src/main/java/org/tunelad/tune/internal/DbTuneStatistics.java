package org.tunelad.tune.internal;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.StatisticsLimit;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.DanceTypeCount;
import org.tunelad.tune.KeyCount;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.TuneStatistics;
import reactor.core.publisher.Flux;

/** Reads the aggregates straight from tune_tunes. */
@Component
class DbTuneStatistics implements TuneStatistics {

	private final DatabaseClient client;

	DbTuneStatistics(DatabaseClient client) {
		this.client = client;
	}

	@Override
	public Flux<DanceTypeCount> countByDanceType() {
		return client.sql("SELECT dance_type, count(*) AS tunes FROM tune_tunes GROUP BY dance_type ORDER BY tunes DESC, dance_type")
				.map(row -> new DanceTypeCount(DanceType.parse(row.get("dance_type", String.class)), row.get("tunes", Long.class)))
				.all();
	}

	@Override
	public Flux<KeyCount> keysDistribution() {
		return client.sql(KEYS.formatted("")).map(DbTuneStatistics::key).all();
	}

	@Override
	public Flux<KeyCount> keysDistribution(DanceType danceType) {
		return client.sql(KEYS.formatted("AND dance_type = :type")).bind("type", danceType.value()).map(DbTuneStatistics::key).all();
	}

	private static final String KEYS = """
			SELECT usual_key, count(*) AS tunes FROM tune_tunes
			WHERE usual_key IS NOT NULL AND btrim(usual_key) <> '' %s
			GROUP BY usual_key ORDER BY tunes DESC, usual_key""";

	private static KeyCount key(io.r2dbc.spi.Readable row) {
		return new KeyCount(row.get("usual_key", String.class), row.get("tunes", Long.class));
	}

	@Override
	public Flux<TuneDTO> findByName(String text, int limit) {
		if (text == null || text.isBlank()) {
			return Flux.empty();
		}
		var pattern = "%" + text.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return client.sql("SELECT " + Tunes.COLUMNS + """
						 FROM tune_tunes
						WHERE name ILIKE :q OR EXISTS (SELECT 1 FROM unnest(aliases) alias WHERE alias ILIKE :q)
						ORDER BY lower(name), id LIMIT :limit""")
				.bind("q", pattern).bind("limit", StatisticsLimit.clamp(limit)).map(Tunes::map).all();
	}
}
