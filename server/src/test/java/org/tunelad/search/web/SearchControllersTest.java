package org.tunelad.search.web;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.search.internal.AlbumSearch;
import org.tunelad.search.internal.TrackSearch;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class SearchControllersTest {

    private final TrackSearch tracks = mock(TrackSearch.class);
    private final AlbumSearch albums = mock(AlbumSearch.class);
    private final SearchController trackController = new SearchController(tracks);
    private final AlbumSearchController albumController = new AlbumSearchController(albums);

    @Test
    void rejects_track_search_page_limits_before_searching() {
        StepVerifier.create(trackController.search("reel", 0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(trackController.search("reel", 101, null))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(tracks);
    }

    @Test
    void rejects_album_search_page_limits_before_searching() {
        StepVerifier.create(albumController.search("reel", 0, null))
                .expectError(BadRequestException.class)
                .verify();
        StepVerifier.create(albumController.search("reel", 101, null))
                .expectError(BadRequestException.class)
                .verify();

        verifyNoInteractions(albums);
    }
}
