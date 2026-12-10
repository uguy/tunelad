package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TrackStatisticsIT extends AbstractApiTest {

	@Autowired
	TrackStatistics statistics;

	private TrackDTO upload(String title, String artist) {
		return upload(Map.of("title", title, "description", "A reel", "artist", artist), KNEES_UP_MP3)
				.expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
	}

	private void createdAt(String id, String timestamp) {
		db.sql("UPDATE track_tracks SET created_at = CAST(:at AS timestamptz) WHERE id = :id")
				.bind("at", timestamp).bind("id", id).fetch().rowsUpdated().block();
	}

	@Test
	void ranks_the_artists_by_number_of_tracks_with_audio() {
		upload("Reels", "Dervish");
		upload("Jigs", "Dervish");
		upload("Slides", "Altan");
		db.sql("INSERT INTO track_artists (id, name) VALUES ('catalogue-only', 'Lunasa')").fetch().rowsUpdated().block();
		db.sql("INSERT INTO track_tracks (id, version, title, artist_id, catalogue) VALUES ('c1', 0, 'Catalogue', 'catalogue-only', TRUE)")
				.fetch().rowsUpdated().block();

		var ranking = statistics.artistsByTrackCount(10).collectList().block();

		assertThat(ranking).extracting(ArtistTrackCount::name, ArtistTrackCount::tracks)
				.containsExactly(org.assertj.core.groups.Tuple.tuple("Dervish", 2L), org.assertj.core.groups.Tuple.tuple("Altan", 1L));
		assertThat(statistics.artistsByTrackCount(0).collectList().block()).hasSize(1);
	}

	@Test
	void counts_the_tracks_added_per_month_and_year_oldest_first() {
		createdAt(upload("Reels", "Dervish").id(), "2024-01-31T23:30:00Z");
		createdAt(upload("Jigs", "Dervish").id(), "2024-01-02T10:00:00Z");
		createdAt(upload("Slides", "Altan").id(), "2025-03-15T10:00:00Z");

		assertThat(statistics.tracksAdded(TrackStatistics.Grain.MONTH).collectList().block()).containsExactly(
				new PeriodCount(LocalDate.of(2024, 1, 1), 2), new PeriodCount(LocalDate.of(2025, 3, 1), 1));
		assertThat(statistics.tracksAdded(TrackStatistics.Grain.YEAR).collectList().block()).containsExactly(
				new PeriodCount(LocalDate.of(2024, 1, 1), 2), new PeriodCount(LocalDate.of(2025, 1, 1), 1));
	}
}
