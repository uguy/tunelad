package org.tunelad.enrichment.internal;

import org.tunelad.tune.DanceType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

/**
 * A place enrichment asks for found values. Every lookup completes empty when the source does not know; a source that
 * is unreachable may fail, and is then skipped. Never blocks: all I/O is reactive.
 */
interface EnrichmentSource {

    /** The id recorded as the Provenance of what this source finds, and used in {@code tunelad.enrichment.sources}. */
    String id();

    /** What the source knows of the Album of this Artist (null for none) with this title. */
    Mono<AlbumFinding> findAlbum(String artist, String title);

    /** What the source knows of the Artist of this name. */
    Mono<ArtistFinding> findArtist(String name);

    /**
     * What the source knows of the Tunes on the track of this place (from 1) of the Album of this Artist (null for
     * none) with this title, in order; empty when it does not know. A source that does not know Tunes keeps this default.
     */
    default Flux<TuneFinding> findTunes(String artist, String album, int position) {
        return Flux.empty();
    }

    /**
     * The track list of the Album of this Artist (null for none) with this title, in order; empty when the source has
     * none. A track has the source's title, or the names of its Tunes joined with " / ", and the Tunes when the source
     * lists them. A source that has no track lists keeps this default.
     */
    default Flux<TrackFinding> findTrackList(String artist, String album) {
        return Flux.empty();
    }

    /**
     * The instruments printed beside each musician of the Album of this Artist, by the musician's name as the source
     * spells it; empty when the source does not know. A source that does not list them keeps this default.
     */
    default Mono<Map<String, List<String>>> findInstruments(String artist, String album) {
        return Mono.empty();
    }

    /** The usual key (such as {@code Edorian}) of the one Tune of this name and Dance type; empty when unknown. */
    default Mono<String> findKey(String name, DanceType type) {
        return Mono.empty();
    }

    /**
     * A short bio of the Artist: an extract of the article of this title (the one a source linked), or else of the one the
     * source finds by a strict search for the name; empty when it has none. A source that has no bios keeps this default.
     */
    default Mono<ArtistBio> findBio(String name, String articleTitle) {
        return Mono.empty();
    }

    /**
     * The author, Reference transcription and usual key of the Tune with this thesession.org id, or else of the one Tune
     * that has this name and Dance type; empty when unknown or when several match. A source that does not know Tunes
     * keeps this default.
     */
    default Mono<TuneFinding> findTune(Integer sourceId, String name, DanceType type) {
        return Mono.empty();
    }
}
