package org.tunelad.track.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestTokens;
import reactor.core.publisher.Flux;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** "Bulk import": with the background enrichment on, an Albums dump import causes no search (none is even claimed). */
@Import(AlbumDumpImportApiTest.FakeDump.class)
@TestPropertySource(properties = "tunelad.enrichment.automatic=true")
class AlbumDumpImportAutomaticTest extends AbstractApiTest {

	@Autowired
	AlbumDumpImport dumpImport;

	@BeforeEach
	void reset() {
		await().atMost(Duration.ofSeconds(10)).until(() -> dumpImport.last().state() != AlbumDumpImport.State.running);
	}

	@Test
	void the_albums_and_artists_a_dump_creates_are_not_searched() {
		AlbumDumpImportApiTest.DUMP.set(Flux.just(
				new RecordingRow("1", "Dervish", "At the End of the Day", "1", "1", "Cooley's", ""),
				new RecordingRow("2", "Altan", "Harvest Storm", "1", "1", "The Kesh", "")));

		client.post().uri("/api/albums/import-dump").headers(h -> h.setBearerAuth(TestTokens.admin())).exchange().expectStatus().isAccepted();
		await().atMost(Duration.ofSeconds(30)).until(() -> dumpImport.last().state() != AlbumDumpImport.State.running);
		await().pollDelay(Duration.ofMillis(1500)).atMost(Duration.ofSeconds(30))
				.until(() -> count("event_publication", "completion_date IS NULL") == 0);

		assertThat(dumpImport.last().albumsCreated()).isEqualTo(2);
		assertThat(count("track_artists", null)).isEqualTo(2);
		assertThat(count("enrichment_attempts", null)).isZero();
	}
}
