package org.tunelad.enrichment.internal;

import org.tunelad.tune.DanceType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A source whose answers a test sets, and that records what it was asked and how many lookups ran at the same time.
 * Everything is empty until set; {@link #reset()} puts it back so one instance serves every test of a cached context.
 */
class StubSource implements EnrichmentSource {

    private final String id;

    volatile AlbumFinding album;
    volatile ArtistFinding artist;
    volatile List<TrackFinding> trackList = List.of();
    volatile Map<Integer, List<TuneFinding>> tunesByPlace = Map.of();
    volatile Map<String, List<String>> instruments = Map.of();
    volatile ArtistBio bio;
    volatile TuneFinding tune;
    volatile String key;
    /** Fails every lookup with this error as an unreachable source does. */
    final AtomicBoolean unreachable = new AtomicBoolean();
    /** Delays every lookup, for the deadline and the in-flight guard. */
    volatile Duration delay = Duration.ZERO;
    final List<String> calls = new CopyOnWriteArrayList<>();
    /** Lookups of this source running now, and the most that ever ran at once: background enrichment must never exceed one. */
    private final AtomicInteger running = new AtomicInteger();
    final AtomicInteger maxRunning = new AtomicInteger();

    StubSource(String id) {
        this.id = id;
    }

    void reset() {
        album = null;
        artist = null;
        trackList = List.of();
        tunesByPlace = Map.of();
        instruments = Map.of();
        bio = null;
        tune = null;
        key = null;
        unreachable.set(false);
        delay = Duration.ZERO;
        calls.clear();
        maxRunning.set(running.get());
    }

    @Override
    public String id() {
        return id;
    }

    private <T> Mono<T> answer(String call, T value) {
        var lookup = Mono.defer(() -> {
            calls.add(call);
            if (unreachable.get()) {
                return Mono.<T>error(new IllegalStateException(id + " is unreachable"));
            }
            return Mono.justOrEmpty(value);
        }).delaySubscription(delay);
        return Mono.defer(() -> {
            maxRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            return lookup.doFinally(signal -> running.decrementAndGet());
        });
    }

    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return answer("album " + artist + "/" + title, album);
    }

    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        return answer("artist " + name, artist);
    }

    @Override
    public Flux<TrackFinding> findTrackList(String artist, String album) {
        return answer("tracklist " + artist + "/" + album, trackList).flatMapMany(Flux::fromIterable);
    }

    @Override
    public Flux<TuneFinding> findTunes(String artist, String album, int position) {
        return answer("tunes " + position, tunesByPlace.get(position)).flatMapMany(Flux::fromIterable);
    }

    @Override
    public Mono<Map<String, List<String>>> findInstruments(String artist, String album) {
        return answer("instruments " + artist + "/" + album, instruments.isEmpty() ? null : instruments);
    }

    @Override
    public Mono<ArtistBio> findBio(String name, String articleTitle) {
        return answer("bio " + name + "/" + articleTitle, bio);
    }

    @Override
    public Mono<TuneFinding> findTune(Integer sourceId, String name, DanceType type) {
        return answer("tune " + sourceId + "/" + name + "/" + type, tune);
    }

    @Override
    public Mono<String> findKey(String name, DanceType type) {
        return answer("key " + name + "/" + type, key);
    }
}
