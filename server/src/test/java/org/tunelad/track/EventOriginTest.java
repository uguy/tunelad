package org.tunelad.track;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.infrastructure.Origin;
import org.tunelad.track.command.AddCatalogueTrack;
import org.tunelad.track.command.AddCatalogueTracks;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillAlbum;
import org.tunelad.track.command.FillArtistPhoto;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.track.event.ArtistChanged;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Where a change came from": the origin that Albums' and Artists' change events carry, so that enrichment can tell an
 * Account's or an upload's work from its own. Recorded by a plain listener, as {@code TrackEventsTest} explains.
 */
@Import(EventOriginTest.Recorder.class)
class EventOriginTest extends AbstractApiTest {

    static final List<AlbumChanged> albums = new CopyOnWriteArrayList<>();
    static final List<ArtistChanged> artists = new CopyOnWriteArrayList<>();

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3};

    @Autowired
    TrackService tracks;

    @BeforeEach
    void forgetEvents() {
        albums.clear();
        artists.clear();
    }

    private static List<Origin> origins(List<AlbumChanged> events) {
        return events.stream().map(AlbumChanged::origin).toList();
    }

    private static List<Origin> artistOrigins() {
        return artists.stream().map(ArtistChanged::origin).toList();
    }

    private AlbumDTO album(String title, String artist) {
        return client.post().uri("/api/albums").headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", title, "artist", artist)).exchange()
                .expectStatus().isCreated().expectBody(AlbumDTO.class).returnResult().getResponseBody();
    }

    @Test
    void an_album_and_artist_an_account_creates_are_announced_as_the_accounts() {
        album("Arc", "Michael McGoldrick");

        assertThat(origins(albums)).containsExactly(Origin.ACCOUNT);
        assertThat(artistOrigins()).containsExactly(Origin.ACCOUNT);
        assertThat(artists.get(0).artist().name()).isEqualTo("Michael McGoldrick");
    }

    @Test
    void an_artist_that_exists_is_not_announced_again() {
        album("Arc", "Michael McGoldrick");
        artists.clear();

        album("Wired", "Michael McGoldrick");

        assertThat(artists).isEmpty();
    }

    @Test
    void an_upload_that_creates_an_artist_and_an_album_announces_them_as_an_upload() {
        upload(Map.of("title", "Knees Up", "description", "A reel", "artist", "Breabach", "album", "Frenzy of the Meeting"), KNEES_UP_MP3)
                .expectStatus().isCreated();

        assertThat(origins(albums)).containsExactly(Origin.UPLOAD);
        assertThat(artistOrigins()).containsExactly(Origin.UPLOAD);
    }

    @Test
    void editing_a_track_onto_a_new_album_is_the_accounts_change() {
        var track = uploadOk("Knees Up", "A reel", KNEES_UP_MP3);
        albums.clear();

        edit(track.id(), Map.of("title", "Knees Up", "artist", "Breabach", "album", "Frenzy of the Meeting"), UPLOADER_TOKEN).expectStatus().isOk();

        assertThat(origins(albums)).containsExactly(Origin.ACCOUNT);
        assertThat(artistOrigins()).containsExactly(Origin.ACCOUNT);
    }

    @Test
    void editing_an_artist_or_an_album_is_the_accounts_change() {
        var album = album("Arc", "Michael McGoldrick");
        albums.clear();
        artists.clear();

        client.put().uri("/api/artists/{id}/profile", album.artistId()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("origin", "Manchester")).exchange().expectStatus().isOk();
        client.put().uri("/api/albums/{id}", album.id()).headers(h -> h.setBearerAuth(UPLOADER_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("title", "Arc 2", "artist", "Michael McGoldrick")).exchange().expectStatus().isOk();

        assertThat(artistOrigins()).containsExactly(Origin.ACCOUNT);
        assertThat(origins(albums)).containsExactly(Origin.ACCOUNT);
    }

    @Test
    void what_a_source_found_is_announced_as_enrichment() {
        // Created by the command, found or filled: never the Account's or an upload's
        var created = tracks.execute(new FillAlbum(null, "Altan", "Harvest Storm", null, null, "A 1992 album", "wikipedia", Set.of()))
                .block(Duration.ofSeconds(30));
        var artist = tracks.findArtist("Altan").block(Duration.ofSeconds(30));
        tracks.execute(new ClassifyArtist("Altan", ArtistKind.BAND, List.of(), "Donegal", 1987, null, null, null, "wikipedia", Set.of()))
                .block(Duration.ofSeconds(30));
        tracks.execute(new FillArtistPhoto("Altan", PNG, "wikipedia", Set.of())).block(Duration.ofSeconds(30));
        tracks.execute(new AddCatalogueTrack(created.id(), "Humours of Lissadell", 1, List.of(), accountOf(UPLOADER_TOKEN)))
                .block(Duration.ofSeconds(30));
        tracks.execute(new AddCatalogueTracks(created.id(), List.of(new AddCatalogueTracks.Entry(2, "Donegal Set", List.of())), List.of(), false,
                accountOf(UPLOADER_TOKEN))).block(Duration.ofSeconds(30));

        assertThat(artist).isNotNull();
        assertThat(albums).isNotEmpty().allSatisfy(event -> assertThat(event.origin()).isEqualTo(Origin.ENRICHMENT));
        assertThat(artists).isNotEmpty().allSatisfy(event -> assertThat(event.origin()).isEqualTo(Origin.ENRICHMENT));
        // Each command announced something: the Album found or created, the track added, the Artist's kind, details and photo
        assertThat(albums.size()).isGreaterThanOrEqualTo(3);
        assertThat(artists.size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void a_catalogue_track_added_for_an_import_is_announced_as_an_import() {
        var album = tracks.execute(new FillAlbum(null, "Altan", "Harvest Storm", null, null, "wikipedia", Set.of())).block(Duration.ofSeconds(30));
        albums.clear();

        tracks.execute(new AddCatalogueTrack(album.id(), "Humours of Lissadell", 1, List.of(), accountOf(UPLOADER_TOKEN), Origin.IMPORT))
                .block(Duration.ofSeconds(30));

        assertThat(origins(albums)).containsExactly(Origin.IMPORT);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Recorder {
        @Bean
        RecordingListener originRecordingListener() {
            return new RecordingListener();
        }
    }

    static class RecordingListener {
        @EventListener
        void on(AlbumChanged event) {
            albums.add(event);
        }

        @EventListener
        void on(ArtistChanged event) {
            artists.add(event);
        }
    }
}
