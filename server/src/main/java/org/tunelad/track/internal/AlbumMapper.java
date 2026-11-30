package org.tunelad.track.internal;

import org.springframework.stereotype.Component;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.TrackDTO;

import java.util.List;

/** Builds the API's view of an Album from the stored one. */
@Component
class AlbumMapper {

    AlbumDTO toDto(Album album, List<TrackDTO> tracks) {
        var artist = album.getArtist();
        return new AlbumDTO(album.getId(), album.getTitle(), artist == null ? null : artist.name(), album.getArtistId(),
                album.getCoverUrl(), album.getReleaseDate(), provenance(album.getCoverUrl(), album.getCoverSource()),
                provenance(album.getReleaseDate(), album.getReleaseDateSource()), tracks);
    }

    /** What the API says of a value's Provenance: absent without a value, `declared` when no source is recorded. */
    static String provenance(Object value, String source) {
        return value == null ? null : source == null ? "declared" : source;
    }
}
