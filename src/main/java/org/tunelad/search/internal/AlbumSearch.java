package org.tunelad.search.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Queries the Albums of the search read model. */
@Component
@RequiredArgsConstructor
public class AlbumSearch {

    /** One page of results; {@code nextCursor} is null on the last page. */
    public record Page(List<SearchAlbum> items, String nextCursor) {}

    private final SearchAlbums searchAlbums;

    /**
     * A page of at most {@code limit} albums after the cursor {@code after} (the first page when null or blank): the
     * albums with at least one word of the query in their title or Artist, best matches first, addressed by offset;
     * every album by title when the query is blank. Fails with {@code BadRequestException} when {@code after} is not a
     * cursor of that kind of list.
     */
    public Mono<Page> search(String q, String after, int limit) {
        var first = after == null || after.isBlank();
        if (q.isBlank()) {
            return Mono.fromSupplier(() -> first ? Optional.<AlbumSearchCursor.Keyset>empty()
                            : Optional.of(AlbumSearchCursor.decodeKeyset(after)))
                    .flatMap(cursor -> searchAlbums.findPage(cursor.orElse(null), limit + 1).collectList())
                    .map(found -> {
                        var page = found.subList(0, Math.min(limit, found.size()));
                        var last = page.isEmpty() ? null : page.get(page.size() - 1);
                        var next = found.size() > limit
                                ? new AlbumSearchCursor.Keyset(last.sortTitle(), last.album().id()).encode() : null;
                        return new Page(page.stream().map(SearchAlbums.Positioned::album).toList(), next);
                    });
        }
        var words = Arrays.stream(q.trim().split("\\s+")).filter(word -> !word.equalsIgnoreCase("or")).toList();
        return Mono.fromSupplier(() -> first ? 0 : AlbumSearchCursor.decodeOffset(after).offset())
                .flatMap(offset -> words.isEmpty() ? Mono.just(new Page(List.of(), null))
                        : searchAlbums.findByWords(words, offset, limit + 1).collectList().map(found -> {
                            var page = found.subList(0, Math.min(limit, found.size()));
                            var next = found.size() > limit ? new AlbumSearchCursor.Offset(offset + limit).encode() : null;
                            return new Page(page, next);
                        }));
    }
}
