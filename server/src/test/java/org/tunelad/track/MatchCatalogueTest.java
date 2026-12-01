package org.tunelad.track;

import org.junit.jupiter.api.Test;
import org.tunelad.track.command.AddCatalogueTracks;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Imported audio takes the place of a Catalogue Track": an upload sent with {@code matchCatalogue} attaches its audio to
 * the one Catalogue Track of its Album with its title, and a placeholder found after the file does not duplicate it.
 */
class MatchCatalogueTest extends AlbumTestSupport {

    private static final String ARTIST = "Michael McGoldrick";

    private org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec send(String title, String album, boolean match) {
        var parts = new HashMap<String, String>();
        parts.put("title", title);
        parts.put("description", "A reel");
        parts.put("artist", ARTIST);
        parts.put("album", album);
        if (match) parts.put("matchCatalogue", "true");
        return upload(parts, KNEES_UP_MP3);
    }

    @Test
    void the_audio_takes_the_place_of_the_catalogue_track_and_the_answer_is_that_track() {
        var arc = album("Arc", ARTIST);
        var placeholder = catalogue(arc.id(), "Five and Drive", 1);

        var created = send("01 Five and Drive", "Arc", true).expectStatus().isCreated()
                .expectHeader().valueEquals("Location", "/api/tracks/" + placeholder.id())
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.id()).isEqualTo(placeholder.id());
        assertThat(created.catalogue()).isFalse();
        assertThat(created.title()).isEqualTo("Five and Drive");
        assertThat(created.albumPosition()).isEqualTo(1);
        assertThat(created.owner().displayName()).isEqualTo("Alice Liddell");
        var stored = getAlbum(arc.id()).tracks();
        assertThat(stored).extracting(TrackDTO::id).containsExactly(placeholder.id());
        play(placeholder.id()).expectStatus().is2xxSuccessful();
    }

    @Test
    void the_title_ignores_case_punctuation_whitespace_and_a_leading_track_number() {
        var arc = album("Arc", ARTIST);
        var placeholder = catalogue(arc.id(), "Five & Drive!", 4);

        var created = send(" 4 - five   and drive", "Arc", true).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        // "&" is punctuation: "five  drive" is not "five and drive", so this one is a Track of its own
        assertThat(created.id()).isNotEqualTo(placeholder.id());

        var again = send("04. Five Drive", "Arc", true).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();
        assertThat(again.id()).isEqualTo(placeholder.id());
    }

    @Test
    void two_candidates_make_the_upload_a_track_of_its_own() {
        var arc = album("Arc", ARTIST);
        var first = catalogue(arc.id(), "Five and Drive", 1);
        var second = catalogue(arc.id(), "Five and Drive", 2);

        var created = send("Five and Drive", "Arc", true).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.id()).isNotIn(first.id(), second.id());
        assertThat(created.catalogue()).isFalse();
        assertThat(getTrack(first.id()).catalogue()).isTrue();
        assertThat(getTrack(second.id()).catalogue()).isTrue();
        assertThat(getAlbum(arc.id()).tracks()).hasSize(3);
    }

    @Test
    void without_matchCatalogue_the_upload_is_a_separate_track() {
        var arc = album("Arc", ARTIST);
        var placeholder = catalogue(arc.id(), "Five and Drive", 1);

        var created = send("Five and Drive", "Arc", false).expectStatus().isCreated()
                .expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.id()).isNotEqualTo(placeholder.id());
        assertThat(getTrack(placeholder.id()).catalogue()).isTrue();
        assertThat(getAlbum(arc.id()).tracks()).hasSize(2);
    }

    @Test
    void a_title_no_catalogue_track_has_or_an_unknown_album_is_a_track_of_its_own() {
        var arc = album("Arc", ARTIST);
        var placeholder = catalogue(arc.id(), "Five and Drive", 1);

        var other = send("Something Else", "Arc", true).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
        var elsewhere = send("Five and Drive", "Another Album", true).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(other.id()).isNotEqualTo(placeholder.id());
        assertThat(elsewhere.id()).isNotEqualTo(placeholder.id());
        assertThat(getTrack(placeholder.id()).catalogue()).isTrue();
    }

    @Test
    void a_catalogue_track_of_another_artists_album_is_not_taken() {
        var arc = album("Arc", "Dervish");
        var placeholder = catalogue(arc.id(), "Five and Drive", 1);

        var created = send("Five and Drive", "Arc", true).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();

        assertThat(created.id()).isNotEqualTo(placeholder.id());
        assertThat(getTrack(placeholder.id()).catalogue()).isTrue();
    }

    @Test
    void a_placeholder_found_after_the_file_does_not_duplicate_it() {
        var file = send("01 Five and Drive", "Arc", false).expectStatus().isCreated().expectBody(TrackDTO.class).returnResult().getResponseBody();
        var albumId = file.albumId();
        var by = accountOf(UPLOADER_TOKEN);

        var result = trackService.execute(new AddCatalogueTracks(albumId, List.of(
                new AddCatalogueTracks.Entry(1, "Five and Drive", List.of()),
                new AddCatalogueTracks.Entry(2, "Wired", List.of())), List.of(), false, by)).block(Duration.ofSeconds(30));

        assertThat(result.added()).extracting(TrackDTO::title).containsExactly("Wired");
        assertThat(getAlbum(albumId).tracks()).extracting(TrackDTO::title).containsExactlyInAnyOrder("01 Five and Drive", "Wired");
    }

    @Test
    void the_openapi_description_names_the_part_and_its_rule() throws Exception {
        var body = client.get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody(String.class).returnResult().getResponseBody();
        var post = tools.jackson.databind.json.JsonMapper.builder().build().readTree(body).get("paths").get("/api/tracks").get("post");

        assertThat(post.get("description").asString()).contains("`matchCatalogue`", "leading track number", "201 with that track");
        assertThat(post.get("requestBody").get("content").get("multipart/form-data").get("schema").get("properties").propertyNames())
                .contains("matchCatalogue", "catalogueTrackId", "albumHint");
    }
}
