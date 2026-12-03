package org.tunelad.search.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.tunelad.track.TrackDTO;
import org.tunelad.track.TrackPage;
import reactor.core.publisher.Mono;

import java.util.Arrays;
import java.util.List;

/** Queries the search read model. */
@Component
@RequiredArgsConstructor
public class TrackSearch {

    private final SearchTracks searchTracks;

    /**
     * A page of at most {@code limit} tracks after the cursor {@code after} (the first page when null or blank): the
     * tracks with at least one word of the query in their title or description, best matches first, addressed by
     * offset; every track, newest first, when the query is blank. Fails with {@code BadRequestException} when
     * {@code after} is not a cursor of that kind of list.
     */
    public Mono<TrackPage> search(String q, String after, int limit) {
        var first = after == null || after.isBlank();
        if (q.isBlank()) {
            return Mono.fromSupplier(() -> first ? null : SearchCursor.decodeKeyset(after))
                    .map(java.util.Optional::of).defaultIfEmpty(java.util.Optional.empty())
                    .flatMap(cursor -> searchTracks.findPage(cursor.orElse(null), limit + 1).collectList())
                    .map(found -> {
                        var page = found.subList(0, Math.min(limit, found.size()));
                        var last = page.isEmpty() ? null : page.get(page.size() - 1);
                        var next = found.size() > limit ? new SearchCursor.Keyset(last.createdAt(), last.track().id()).encode() : null;
                        return new TrackPage(page.stream().map(positioned -> toDto(positioned.track())).toList(), next);
                    });
        }
        // Words are matched whole, so the query's operators and punctuation are left to the parser to ignore
        var words = Arrays.stream(q.trim().split("\\s+"))
                .filter(word -> !word.equalsIgnoreCase("or"))
                .toList();
        return Mono.fromSupplier(() -> first ? 0 : SearchCursor.decodeOffset(after).offset())
                .flatMap(offset -> words.isEmpty() ? Mono.just(new TrackPage(List.of(), null))
                        : searchTracks.findByWords(words, offset, limit + 1).collectList().map(found -> {
                            var page = found.subList(0, Math.min(limit, found.size()));
                            var next = found.size() > limit ? new SearchCursor.Offset(offset + limit).encode() : null;
                            return new TrackPage(page.stream().map(TrackSearch::toDto).toList(), next);
                        }));
    }

    /** Search results do not carry the Set and the Performances: they are absent. */
    private static TrackDTO toDto(SearchTrack track) {
        return new TrackDTO(track.id(), track.title(), track.artist(), track.artistId(), track.album(), track.description(),
                track.format(), track.owner(), null, null, track.catalogue(), track.albumId(), track.albumPosition(), false,
                null, null);
    }
}
