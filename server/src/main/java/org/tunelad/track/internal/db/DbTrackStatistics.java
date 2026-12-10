package org.tunelad.track.internal.db;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.tunelad.infrastructure.StatisticsLimit;
import org.tunelad.track.ArtistTrackCount;
import org.tunelad.track.PeriodCount;
import org.tunelad.track.TrackStatistics;
import reactor.core.publisher.Flux;

import java.time.LocalDate;

/** Reads the aggregates straight from track_tracks and track_artists. */
@Component
class DbTrackStatistics implements TrackStatistics {

	private final DatabaseClient client;

	DbTrackStatistics(DatabaseClient client) {
		this.client = client;
	}

	@Override
	public Flux<ArtistTrackCount> artistsByTrackCount(int limit) {
		return client.sql("""
						SELECT a.id, a.name, count(*) AS tracks FROM track_tracks t JOIN track_artists a ON a.id = t.artist_id
						WHERE NOT t.catalogue
						GROUP BY a.id, a.name ORDER BY tracks DESC, lower(a.name), a.id LIMIT :limit""")
				.bind("limit", StatisticsLimit.clamp(limit))
				.map(row -> new ArtistTrackCount(row.get("id", String.class), row.get("name", String.class),
						row.get("tracks", Long.class))).all();
	}

	@Override
	public Flux<PeriodCount> tracksAdded(Grain grain) {
		// the unit comes from the enum, never from the caller's text
		var unit = grain == Grain.YEAR ? "year" : "month";
		return client.sql("SELECT date_trunc('" + unit + "', created_at AT TIME ZONE 'UTC')::date AS period, count(*) AS tracks "
						+ "FROM track_tracks WHERE NOT catalogue GROUP BY period ORDER BY period")
				.map(row -> new PeriodCount(row.get("period", LocalDate.class), row.get("tracks", Long.class))).all();
	}
}
