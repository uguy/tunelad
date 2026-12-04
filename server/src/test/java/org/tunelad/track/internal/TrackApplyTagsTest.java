package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrackApplyTagsTest {

    private static Track track() {
        var track = new Track();
        track.setTitle("Old title");
        track.setDescription("Old description");
        track.setAlbum("Old album");
        return track;
    }

    @Test
    void aFoundFieldIsSet() {
        var track = track();

        var result = track.applyTags(new Tags("New title", "Band", "New album", "New description"));

        assertThat(track.getTitle()).isEqualTo("New title");
        assertThat(track.getDescription()).isEqualTo("New description");
        assertThat(track.getAlbum()).isEqualTo("New album");
        assertThat(result.changed()).isTrue();
        assertThat(result.artistName()).contains("Band");
    }

    @Test
    void aDeclaredFieldIsSkipped() {
        var track = track();
        track.setProvenance(Provenance.none().declare(TextField.TITLE, TextField.ALBUM));

        var result = track.applyTags(new Tags("New title", "Band", "New album", "New description"));

        assertThat(track.getTitle()).isEqualTo("Old title");
        assertThat(track.getAlbum()).isEqualTo("Old album");
        assertThat(track.getDescription()).isEqualTo("New description");
        assertThat(result.changed()).isTrue();
    }

    @Test
    void theTitleIsStrippedAndCutToEightyCharacters() {
        var track = track();

        track.applyTags(new Tags("  " + "a".repeat(100) + "  ", null, null, null));

        assertThat(track.getTitle()).isEqualTo("a".repeat(80));
    }

    @Test
    void nothingChangesWhenTheValuesAreEqualOrBlank() {
        var track = track();

        var result = track.applyTags(new Tags(" Old title ", null, "Old album", " "));

        assertThat(result.changed()).isFalse();
        assertThat(track.getDescription()).isEqualTo("Old description");
        assertThat(result.artistName()).isEmpty();
    }

    @Test
    void theArtistNameIsReturnedOnlyWhenTheArtistIsNotDeclared() {
        var declared = track();
        declared.setProvenance(Provenance.none().declare(TextField.ARTIST));

        assertThat(declared.applyTags(new Tags(null, "Band", null, null)).artistName()).isEmpty();
        assertThat(track().applyTags(new Tags(null, "Band", null, null)).artistName()).contains("Band");
        assertThat(track().applyTags(new Tags(null, "  ", null, null)).artistName()).isEmpty();
    }
}
