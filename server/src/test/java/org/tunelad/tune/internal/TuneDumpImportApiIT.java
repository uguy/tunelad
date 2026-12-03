package org.tunelad.tune.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;
import org.tunelad.TestStubHttpServer;
import org.tunelad.TestTuneChangedRecorder;
import org.tunelad.TestTokens;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Tests for openspec/specs/tune (the bulk import), against a local server answering like the dump's host. */
class TuneDumpImportApiIT extends AbstractApiTest {

	@Autowired
	TuneDumpImport dumpImport;

	@Autowired
	TestStubHttpServer stubHttpServer;

	@Autowired
	TestTuneChangedRecorder changedRecorder;

	String admin = TestTokens.admin();

	@BeforeEach
	void reset() {
		stubHttpServer.tuneDumpDown(false);
		changedRecorder.clear();
		await().atMost(Duration.ofSeconds(10)).until(() -> dumpImport.last().state() != TuneDumpImport.State.running);
	}

	private void importDump() {
		client.post().uri("/api/tunes/import-dump").headers(h -> h.setBearerAuth(admin)).exchange().expectStatus().isAccepted();
		await().atMost(Duration.ofSeconds(20)).until(() -> dumpImport.last().state() != TuneDumpImport.State.running);
	}

	@Test
	void import_the_dump() {
		importDump();

		assertThat(dumpImport.last().state()).isEqualTo(TuneDumpImport.State.done);
		assertThat(count("tune_tunes", "name = 'Cooley''s' AND dance_type = 'reel' AND author = 'Unknown' "
				+ "AND aliases = ARRAY['Cooley''s Reel'] AND reference_abc LIKE '%EBBA B2 EB|%' AND reference_abc NOT LIKE '%SECOND%'")).isEqualTo(1);
		assertThat(count("tune_tunes", null)).isEqualTo(2);
		assertThat(dumpImport.last().created()).isEqualTo(2);
		assertThat(dumpImport.last().skipped()).isEqualTo(1);
	}

	@Test
	void the_dump_publishes_one_tune_changed_without_id_when_it_created_tunes() {
		importDump();
		assertThat(changedRecorder.events()).containsExactly(new org.tunelad.tune.event.TuneChanged(null, org.tunelad.infrastructure.Origin.IMPORT));

		changedRecorder.clear();
		importDump();
		assertThat(changedRecorder.events()).isEmpty();
	}

	@Test
	void run_again() {
		importDump();
		importDump();

		assertThat(count("tune_tunes", null)).isEqualTo(2);
		assertThat(dumpImport.last().created()).isZero();
	}

	@Test
	void resume_after_an_interruption() {
		importDump();
		db.sql("DELETE FROM tune_tunes WHERE source_id = 29").fetch().rowsUpdated().block();
		db.sql("UPDATE tune_tunes SET author = 'Edited' WHERE source_id = 27").fetch().rowsUpdated().block();

		importDump();

		assertThat(count("tune_tunes", "source_id = 29")).isEqualTo(1);
		assertThat(count("tune_tunes", "source_id = 27 AND author = 'Edited'")).isEqualTo(1);
	}

	@Test
	void not_an_administrator() {
		client.post().uri("/api/tunes/import-dump").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).exchange().expectStatus().isForbidden();
		client.get().uri("/api/tunes/import-dump").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).exchange().expectStatus().isForbidden();
		client.post().uri("/api/tunes/import-dump").exchange().expectStatus().isUnauthorized();
	}

	@Test
	void read_the_progress() {
		importDump();

		client.get().uri("/api/tunes/import-dump").headers(h -> h.setBearerAuth(admin)).exchange().expectStatus().isOk()
				.expectBody().jsonPath("$.state").isEqualTo("done").jsonPath("$.created").isEqualTo(2);
	}

	@Test
	void download_fails() {
		stubHttpServer.tuneDumpDown(true);

		importDump();

		assertThat(dumpImport.last().state()).isEqualTo(TuneDumpImport.State.failed);
		assertThat(dumpImport.last().reason()).isNotBlank();
	}

}
