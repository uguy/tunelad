package org.tunelad.track.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.track.ArtistKind;

import static org.assertj.core.api.Assertions.assertThat;

class TrackMapperTest {

    private final TrackMapper mapper = new TrackMapper();

    @Test
    void a_track_with_an_artist_carries_its_name_and_id() {
        var track = new Track();
        track.setId("t1");
        track.setArtist(new Artist("a1", "Altan", ArtistKind.values()[0]));

        var dto = mapper.toDto(track);

        assertThat(dto.artist()).isEqualTo("Altan");
        assertThat(dto.artistId()).isEqualTo("a1");
    }

    @Test
    void a_track_without_an_artist_has_neither() {
        var track = new Track();
        track.setId("t1");

        var dto = mapper.toDto(track);

        assertThat(dto.artist()).isNull();
        assertThat(dto.artistId()).isNull();
    }
}
