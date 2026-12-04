package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.enrichment.internal.TestEnrichmentSourceConfiguration.TestEnrichmentSource;
import org.tunelad.media.TestAudio;
import org.tunelad.track.ArtistService;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.command.ClassifyArtist;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The enrichment spec's "Bands are discovered from declared Bands first", through the whole application. */
class EnrichmentDeclaredBandsIT extends AbstractApiTest {

    @Autowired
    ArtistService artistService;

    @Autowired
    TestEnrichmentSource stubSource;

    @BeforeEach
    void resetCount() {
        stubSource.enableDeclaredBands();
    }

    private void putJson(String uri, Object body, Object... vars) {
        client.put().uri(uri, vars).headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isOk();
    }

    private void declare(String name, String kind, String... members) {
        var artist = artistService.execute(new ClassifyArtist(name, null, null, "stub", Set.of())).block();
        putJson("/api/artists/{id}", Map.of("kind", kind), artist.id());
        if (members.length > 0) {
            putJson("/api/artists/{id}/members", Map.of("members", List.of(members)), artist.id());
        }
    }

    private void upload(String artist) {
        var parts = new HashMap<String, String>();
        parts.put("title", "Reels");
        parts.put("artist", artist);
        parts.put("setId", null);
        uploadFile(parts, named("a.mp3", TestAudio.tagged("mp3", Map.of()))).expectStatus().isCreated();
        // The enrichment runs in the background: wait for it to finish
        await().atMost(Duration.ofSeconds(30)).until(() -> count("event_publication", "completion_date IS NULL") == 0);
    }

    private ArtistDTO artist(String name) {
        var id = db.sql("SELECT id FROM track_artists WHERE lower(name) = lower(:name)").bind("name", name)
                .map(row -> row.get("id", String.class)).one().block(Duration.ofSeconds(10));
        return client.get().uri("/api/artists/{id}", id).exchange().expectStatus().isOk()
                .expectBody(ArtistDTO.class).returnResult().getResponseBody();
    }

    @Test
    void the_same_band_under_another_spelling_gets_its_members() {
        declare("The Bothy Band", "band", "Matt Molloy", "Paddy Keenan");

        upload("bothy band");

        var band = artist("bothy band");
        assertThat(band.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(band.kindSource()).isEqualTo("declared-bands");
        assertThat(band.members()).extracting(ArtistDTO.Ref::name).containsExactly("Matt Molloy", "Paddy Keenan");
        assertThat(stubSource.externalAsked()).isZero();
    }

    @Test
    void a_declared_band_without_members_leaves_the_next_source_to_answer() {
        declare("Dervish", "band");

        upload("Dervish");

        // The external source was asked, and only it knows members
        assertThat(stubSource.externalAsked()).isPositive();
        assertThat(artist("Dervish").kindSource()).isEqualTo("declared");
        assertThat(artist("Dervish").members()).extracting(ArtistDTO.Ref::name).containsExactly("External Member");
    }

    @Test
    void a_declared_kind_is_kept() {
        declare("The Bothy Band", "band", "Matt Molloy");
        declare("Bothy Band", "musician");

        upload("Bothy Band");

        var kept = artist("Bothy Band");
        assertThat(kept.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(kept.kindSource()).isEqualTo("declared");
        assertThat(kept.members()).isEmpty();
    }

    @Test
    void declared_members_are_kept() {
        declare("The Bothy Band", "band", "Matt Molloy");
        declare("Bothy Band", "band", "Paddy Keenan");

        upload("Bothy Band");

        assertThat(artist("Bothy Band").members()).extracting(ArtistDTO.Ref::name).containsExactly("Paddy Keenan");
        // A Band with members is not asked about at all
        assertThat(stubSource.externalAsked()).isZero();
    }
}
