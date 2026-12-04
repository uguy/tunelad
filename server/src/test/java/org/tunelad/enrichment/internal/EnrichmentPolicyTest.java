package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneDTO;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EnrichmentPolicyTest {

    @Test
    void null_and_whitespace_are_blank() {
        assertThat(EnrichmentPolicy.blank(null)).isTrue();
        assertThat(EnrichmentPolicy.blank("")).isTrue();
        assertThat(EnrichmentPolicy.blank("  ")).isTrue();
        assertThat(EnrichmentPolicy.blank("x")).isFalse();
    }

    @Test
    void a_tune_is_incomplete_when_any_of_author_abc_or_key_is_blank() {
        assertThat(EnrichmentPolicy.incomplete(tune("Ed", "abc", "D"))).isFalse();
        assertThat(EnrichmentPolicy.incomplete(tune(null, "abc", "D"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(tune("Ed", " ", "D"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(tune("Ed", "abc", null))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(tune("Ed", "abc", ""))).isTrue();
    }

    @Test
    void an_album_is_incomplete_without_a_release_date_or_a_cover() {
        assertThat(EnrichmentPolicy.incomplete(album("Dervish", "Live", "d1", "/c", LocalDate.of(2000, 1, 1)))).isFalse();
        assertThat(EnrichmentPolicy.incomplete(album("Dervish", "Live", "d1", "/c", null))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(album("Dervish", "Live", "d1", " ", LocalDate.of(2000, 1, 1)))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(album("Dervish", "Live", "d1", null, LocalDate.of(2000, 1, 1)))).isTrue();
    }

    @Test
    void an_album_is_searchable_with_an_artist_a_title_and_an_artist_id() {
        assertThat(EnrichmentPolicy.searchable(album("Dervish", "Live", "d1", null, null))).isTrue();
        assertThat(EnrichmentPolicy.searchable(album(null, "Live", "d1", null, null))).isFalse();
        assertThat(EnrichmentPolicy.searchable(album(" ", "Live", "d1", null, null))).isFalse();
        assertThat(EnrichmentPolicy.searchable(album("Dervish", null, "d1", null, null))).isFalse();
        assertThat(EnrichmentPolicy.searchable(album("Dervish", " ", "d1", null, null))).isFalse();
        assertThat(EnrichmentPolicy.searchable(album("Dervish", "Live", null, null, null))).isFalse();
    }

    @Test
    void an_artist_is_incomplete_when_a_detail_worth_retrying_is_missing() {
        assertThat(EnrichmentPolicy.incomplete(artist(ArtistKind.BAND, "Cork", 1990, "bio", "/p"))).isFalse();
        assertThat(EnrichmentPolicy.incomplete(artist(null, "Cork", 1990, "bio", "/p"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(artist(ArtistKind.BAND, " ", 1990, "bio", "/p"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(artist(ArtistKind.BAND, "Cork", null, "bio", "/p"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(artist(ArtistKind.BAND, "Cork", 1990, null, "/p"))).isTrue();
        assertThat(EnrichmentPolicy.incomplete(artist(ArtistKind.BAND, "Cork", 1990, "bio", ""))).isTrue();
    }

    @Test
    void an_artist_is_complete_only_with_every_source_detail_and_members_for_a_band() {
        var members = List.of(new ArtistDTO.Ref("m1", "Liz", null, null));
        assertThat(EnrichmentPolicy.complete(full(ArtistKind.BAND, members))).isTrue();
        assertThat(EnrichmentPolicy.complete(full(ArtistKind.BAND, List.of()))).isFalse();
        assertThat(EnrichmentPolicy.complete(full(ArtistKind.MUSICIAN, List.of()))).isTrue();
        assertThat(EnrichmentPolicy.complete(full(null, List.of()))).isFalse();
    }

    private static TuneDTO tune(String author, String abc, String key) {
        return new TuneDTO("t1", "The Kesh", List.of(), author, DanceType.JIG, key, 27, abc);
    }

    private static AlbumDTO album(String artist, String title, String artistId, String coverUrl, LocalDate releaseDate) {
        return new AlbumDTO("a1", title, artist, artistId, coverUrl, releaseDate, null, null, null, Map.of(), List.of());
    }

    private static ArtistDTO artist(ArtistKind kind, String origin, Integer activeSince, String bio, String photoUrl) {
        return new ArtistDTO("a1", "Dervish", kind, null, List.of(), List.of(), origin, activeSince, List.of(), bio, null, photoUrl,
                Map.of(), 0, 0, 0);
    }

    private static ArtistDTO full(ArtistKind kind, List<ArtistDTO.Ref> members) {
        return new ArtistDTO("a1", "Dervish", kind, null, members, List.of(), "Sligo", 1990, List.of("flute"), null, "https://x.org", "/p",
                Map.of(), 0, 0, 0);
    }
}
