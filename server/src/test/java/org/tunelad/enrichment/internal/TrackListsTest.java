package org.tunelad.enrichment.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.tune.DanceType;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The enrichment spec's "Track lists come from the first source that has one" and "The Tunes of a list from another
 * source", with stub sources.
 */
class TrackListsTest {

    private static class Stub implements EnrichmentSource {
        final String id;
        final Flux<TrackFinding> list;
        final AtomicInteger asked = new AtomicInteger();

        Stub(String id, Flux<TrackFinding> list) {
            this.id = id;
            this.list = list;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public reactor.core.publisher.Mono<AlbumFinding> findAlbum(String artist, String title) {
            return reactor.core.publisher.Mono.empty();
        }

        @Override
        public reactor.core.publisher.Mono<ArtistFinding> findArtist(String name) {
            return reactor.core.publisher.Mono.empty();
        }

        @Override
        public Flux<TrackFinding> findTrackList(String artist, String album) {
            return Flux.defer(() -> {
                asked.incrementAndGet();
                return list;
            });
        }
    }

    private static TrackFinding.Tune tune(String name) {
        return new TrackFinding.Tune(name, DanceType.REEL, null);
    }

    /** Titled tracks, as MusicBrainz or Wikipedia give them. */
    private static Flux<TrackFinding> titles(int count) {
        return Flux.range(1, count).map(position -> TrackFinding.titled(position, "Title " + position));
    }

    /** Tracks of Tunes named after the source, as thesession.org or irishtune.info give them. */
    private static Flux<TrackFinding> tunes(String prefix, int count) {
        return Flux.range(1, count).map(position -> TrackFinding.ofTunes(position, List.of(tune(prefix + position + "a"), tune(prefix + position + "b"))));
    }

    private static final Flux<TrackFinding> NONE = Flux.empty();

    private static TrackLists lists(Stub... sources) {
        return new TrackLists(List.of(sources), Duration.ofSeconds(1));
    }

    @Test
    void thesession_lists_tracks_and_tunes_when_musicbrainz_does_not_know_the_album() {
        var found = lists(new Stub("musicbrainz", NONE), new Stub("thesession", tunes("t", 2)), new Stub("irishtune", tunes("i", 3)))
                .find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("thesession");
        assertThat(found.tunesSource()).isEqualTo("thesession");
        assertThat(found.tracks()).hasSize(2);
        assertThat(found.tracks().get(0).title()).isEqualTo("t1a / t1b");
        assertThat(found.tracks().get(0).tunes()).extracting(TrackFinding.Tune::name).containsExactly("t1a", "t1b");
    }

    @Test
    void irishtune_lists_tracks_when_neither_musicbrainz_nor_thesession_knows_the_album() {
        var found = lists(new Stub("musicbrainz", NONE), new Stub("thesession", NONE), new Stub("irishtune", tunes("i", 3)),
                new Stub("wikipedia", titles(7))).find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("irishtune");
        assertThat(found.tunesSource()).isEqualTo("irishtune");
        assertThat(found.tracks()).hasSize(3);
    }

    @Test
    void wikipedia_gives_titles_only_when_no_other_source_knows_the_album() {
        var found = lists(new Stub("musicbrainz", NONE), new Stub("thesession", NONE), new Stub("irishtune", NONE),
                new Stub("wikipedia", titles(7))).find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("wikipedia");
        assertThat(found.tracks()).hasSize(7).allSatisfy(track -> assertThat(track.tunes()).isEmpty());
        assertThat(found.tunesSource()).isNull();
    }

    @Test
    void the_lists_are_not_merged_the_first_source_that_has_one_wins() {
        var irishtune = new Stub("irishtune", tunes("i", 3));
        var found = lists(new Stub("thesession", tunes("t", 2)), irishtune).find("Dervish", "Arc").block();

        assertThat(found.tracks()).hasSize(2);
        assertThat(irishtune.asked).hasValue(0);
    }

    @Test
    void musicbrainz_gives_the_titles_and_thesession_the_tunes_when_the_numbers_of_tracks_are_the_same() {
        var found = lists(new Stub("musicbrainz", titles(11)), new Stub("thesession", tunes("t", 11)), new Stub("irishtune", tunes("i", 11)))
                .find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("musicbrainz");
        assertThat(found.tunesSource()).isEqualTo("thesession");
        assertThat(found.tracks()).hasSize(11);
        assertThat(found.tracks().get(0).title()).isEqualTo("Title 1");
        assertThat(found.tracks().get(4).title()).isEqualTo("Title 5");
        assertThat(found.tracks().get(4).tunes()).extracting(TrackFinding.Tune::name).containsExactly("t5a", "t5b");
        assertThat(found.tracks()).extracting(TrackFinding::position).containsExactlyElementsOf(IntStream.rangeClosed(1, 11).boxed().toList());
    }

    @Test
    void the_tunes_are_matched_by_position_not_by_order() {
        var reversed = tunes("t", 3).collectList().map(list -> {
            var copy = new ArrayList<>(list);
            java.util.Collections.reverse(copy);
            return copy;
        }).flatMapMany(Flux::fromIterable);
        var found = lists(new Stub("musicbrainz", titles(3)), new Stub("thesession", reversed)).find("Dervish", "Arc").block();

        assertThat(found.tracks().get(0).tunes()).extracting(TrackFinding.Tune::name).containsExactly("t1a", "t1b");
        assertThat(found.tracks().get(2).tunes()).extracting(TrackFinding.Tune::name).containsExactly("t3a", "t3b");
    }

    @Test
    void a_different_number_of_tracks_gives_no_tunes_rather_than_a_guess() {
        var found = lists(new Stub("musicbrainz", titles(12)), new Stub("thesession", tunes("t", 11)), new Stub("irishtune", tunes("i", 13)))
                .find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("musicbrainz");
        assertThat(found.tracks()).hasSize(12).allSatisfy(track -> assertThat(track.tunes()).isEmpty());
        assertThat(found.tunesSource()).isNull();
    }

    @Test
    void the_first_of_thesession_and_irishtune_with_the_same_number_of_tracks_gives_the_tunes() {
        var found = lists(new Stub("musicbrainz", titles(11)), new Stub("thesession", tunes("t", 10)), new Stub("irishtune", tunes("i", 11)))
                .find("Dervish", "Arc").block();

        assertThat(found.tunesSource()).isEqualTo("irishtune");
        assertThat(found.tracks().get(0).tunes()).extracting(TrackFinding.Tune::name).containsExactly("i1a", "i1b");
    }

    @Test
    void a_source_that_fails_is_skipped_and_reported_and_the_next_one_answers() {
        var found = lists(new Stub("musicbrainz", Flux.error(new IllegalStateException("503"))), new Stub("thesession", tunes("t", 2)))
                .find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("thesession");
        assertThat(found.unreachable()).containsExactly("musicbrainz");
    }

    @Test
    void a_source_that_fails_is_reported_when_the_tunes_are_asked_for_too() {
        var found = lists(new Stub("musicbrainz", titles(3)), new Stub("thesession", Flux.error(new IllegalStateException("down"))),
                new Stub("irishtune", tunes("i", 3))).find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("musicbrainz");
        assertThat(found.tunesSource()).isEqualTo("irishtune");
        assertThat(found.unreachable()).containsExactly("thesession");
    }

    @Test
    void a_slow_source_is_skipped() {
        var found = lists(new Stub("musicbrainz", titles(2).delaySubscription(Duration.ofSeconds(5))), new Stub("thesession", tunes("t", 2)))
                .find("Dervish", "Arc").block();

        assertThat(found.source()).isEqualTo("thesession");
        assertThat(found.unreachable()).containsExactly("musicbrainz");
    }

    @Test
    void no_source_that_knows_the_album_gives_nothing() {
        assertThat(lists(new Stub("musicbrainz", NONE), new Stub("thesession", NONE)).find("Dervish", "Arc").blockOptional()).isEmpty();
        assertThat(lists().find("Dervish", "Arc").blockOptional()).isEmpty();
    }

    @Test
    void the_source_that_gave_the_titles_is_not_asked_again_for_the_tunes() {
        var thesession = new Stub("thesession", titles(2));
        var found = lists(thesession, new Stub("irishtune", NONE)).find("Dervish", "Arc").block();

        assertThat(found.tunesSource()).isNull();
        assertThat(thesession.asked).hasValue(1);
    }
}
