package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.infrastructure.Origin;
import org.tunelad.track.ArtistService;
import org.tunelad.track.AlbumDTO;
import org.tunelad.track.TrackService;
import org.tunelad.track.event.AlbumChanged;
import org.tunelad.tune.TuneCatalog;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** "Queue full": the bound of the lane drops the entities beyond it, and the change that caused them never fails. */
class AutomaticEnrichmentQueueTest {

    private static final int CAPACITY = 2;

    private final AlbumEnrichment albums = mock(AlbumEnrichment.class);

    private final TrackService tracks = mock(TrackService.class);

    private final ArtistService artistService = mock(ArtistService.class);

    private final EnrichmentAttempts attempts = mock(EnrichmentAttempts.class);

    private final List<String> searched = Collections.synchronizedList(new ArrayList<>());

    private final Sinks.Empty<Void> release = Sinks.empty();

    private AutomaticEnrichment automatic() {
        when(tracks.findAlbum(anyString())).thenAnswer(call -> {
            var id = call.<String>getArgument(0);
            return Mono.just(new AlbumDTO(id, "Album " + id, "Dervish", "artist", null, null, null, null, null, java.util.Map.of(), List.of()));
        });
        when(attempts.claim(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(Mono.just(true));
        // The first lookup waits until the test lets it go, so the others queue behind it
        when(albums.enrich(anyString(), any())).thenAnswer(call -> {
            searched.add(call.getArgument(0));
            return release.asMono().then(Mono.empty());
        });
        var properties = new EnrichmentProperties(List.of("stub"), Duration.ofSeconds(10), new EnrichmentProperties.Cover(null, null, false),
                new EnrichmentProperties.MusicBrainz("https://example.org"), Duration.ofSeconds(30), true, Duration.ofDays(7));
        return new AutomaticEnrichment(albums, mock(ArtistEnrichment.class), mock(TuneEnrichment.class), tracks, mock(ArtistService.class), mock(TuneCatalog.class), attempts,
                properties, CAPACITY);
    }

    private static AlbumChanged changed(int i) {
        return new AlbumChanged(new AlbumDTO("a" + i, "Album", "Dervish", "artist", null, null, null, null, null, java.util.Map.of(), List.of()), Origin.UPLOAD);
    }

    @Test
    void entities_beyond_the_bound_are_dropped_without_failing_and_the_others_run_in_order() {
        var automatic = automatic();

        assertThatCode(() -> {
            for (var i = 1; i <= 12; i++) {
                automatic.on(changed(i));
            }
        }).doesNotThrowAnyException();
        await().atMost(Duration.ofSeconds(5)).until(() -> !searched.isEmpty());
        release.tryEmitEmpty();
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(10)).until(() -> searched.size() >= 3);

        // One running, one prefetched by the lane, CAPACITY waiting: the rest of the twelve were dropped
        assertThat(searched).hasSizeLessThan(12).hasSizeGreaterThanOrEqualTo(CAPACITY + 1);
        assertThat(searched).startsWith("a1", "a2", "a3");
        var expectedPrefix = new ArrayList<String>();
        for (var i = 1; i <= searched.size(); i++) {
            expectedPrefix.add("a" + i);
        }
        assertThat(searched).containsExactlyElementsOf(expectedPrefix);
        automatic.stop();
    }

    @Test
    void an_entity_already_waiting_is_not_queued_twice() {
        var automatic = automatic();

        automatic.on(changed(1));
        await().atMost(Duration.ofSeconds(5)).until(() -> !searched.isEmpty());
        // The first is running; the second waits behind it however many events name it
        for (var i = 0; i < 20; i++) {
            automatic.on(changed(2));
        }
        release.tryEmitEmpty();
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(10)).until(() -> searched.size() >= 2);

        assertThat(searched).containsExactly("a1", "a2");
        automatic.stop();
    }

    @Test
    void with_the_switch_off_nothing_is_queued() {
        var calls = new AtomicInteger();
        when(tracks.findAlbum(anyString())).thenAnswer(call -> {
            calls.incrementAndGet();
            return Mono.empty();
        });
        var properties = new EnrichmentProperties(List.of("stub"), Duration.ofSeconds(10), new EnrichmentProperties.Cover(null, null, false),
                new EnrichmentProperties.MusicBrainz("https://example.org"), Duration.ofSeconds(30), false, Duration.ofDays(7));
        var automatic = new AutomaticEnrichment(albums, mock(ArtistEnrichment.class), mock(TuneEnrichment.class), tracks, mock(ArtistService.class), mock(TuneCatalog.class),
                attempts, properties, CAPACITY);

        automatic.on(changed(1));
        await().pollDelay(Duration.ofMillis(500)).atMost(Duration.ofSeconds(5)).until(() -> true);

        assertThat(calls).hasValue(0);
        automatic.stop();
    }
}
