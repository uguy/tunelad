package org.tunelad.enrichment.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Duration;

/**
 * English Wikipedia, through the MediaWiki Action API (ADR 0004): a search picks the article whose title is the
 * Artist's name or the Album's title, then the wikitext of its lead section gives the infobox, read strictly by
 * {@link WikipediaInfobox}. It knows an Artist's kind and a Band's members, and an Album's release date and cover;
 * it knows no Tune. A page that is not about that Artist or Album (disambiguation, another kind of infobox, another
 * title) counts as not known: the answer is empty.
 * <p>
 * One request chain per lookup, with a descriptive User-Agent and no personal contact. Fails when Wikipedia is
 * unreachable, answers an error or does not answer within the timeout: the pipeline then skips this source.
 */
@Component
class WikipediaSource implements EnrichmentSource {

    static final String ID = "wikipedia";

    static final String USER_AGENT = "MusicCollectionEnricher/1.0 (self-hosted music collection)";

    private static final String API = "/w/api.php?format=json&formatversion=2&";

    private final WebClient client;

    private final Duration timeout;

    @Autowired
    WikipediaSource(WebClient.Builder builder,
                    @Value("${tunelad.enrichment.wikipedia-url:https://en.wikipedia.org}") String url,
                    EnrichmentProperties properties) {
        this(builder, url, properties.timeout());
    }

    WikipediaSource(String url, Duration timeout) {
        this(WebClient.builder(), url, timeout);
    }

    /** The builder is Spring Boot's when injected: it observes each call, which is how the source is monitored. */
    private WikipediaSource(WebClient.Builder builder, String url, Duration timeout) {
        this.client = builder.baseUrl(url).defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT).build();
        this.timeout = timeout;
    }

    @Override
    public String id() {
        return ID;
    }

    /**
     * The Artist's kind, Band members, origin, active-since year, instruments, website and photo from its infobox, and the
     * title of its article, which a later lookup of the Artist's short bio can use.
     */
    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        return page(name.strip() + " band musician", name, true)
                .flatMap(page -> Mono.justOrEmpty(WikipediaInfobox.artist(page.wikitext()))
                        .map(finding -> finding.withWikipediaTitle(page.title()))
                        .flatMap(finding -> cover(WikipediaInfobox.artistImage(page.wikitext()))
                                .map(finding::withPhoto)
                                .defaultIfEmpty(finding)))
                .filter(finding -> !finding.isEmpty())
                .timeout(timeout);
    }

    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return album(artist, title)
                .flatMap(page -> Mono.justOrEmpty(WikipediaInfobox.album(page.wikitext())))
                .filter(album -> artist == null || artist.isBlank()
                        || WikipediaInfobox.normalize(album.artist()).equals(WikipediaInfobox.normalize(artist)))
                .flatMap(album -> cover(album.cover())
                        .map(cover -> new AlbumFinding(album.releaseDate(), cover))
                        .defaultIfEmpty(new AlbumFinding(album.releaseDate(), null)))
                .filter(finding -> !finding.isEmpty())
                .timeout(timeout);
    }

    /**
     * The titles of the {@code Track listing} of the Album's article, in order, with no Tunes. The whole article is read,
     * its infobox must be that of this Album by this Artist, and the listing is read strictly by
     * {@link WikipediaInfobox#trackListing}: any other layout counts as unknown.
     */
    @Override
    public Flux<TrackFinding> findTrackList(String artist, String album) {
        return album(artist, album, false)
                .filter(page -> {
                    var infobox = WikipediaInfobox.album(page.wikitext());
                    return infobox != null && (artist == null || artist.isBlank()
                            || WikipediaInfobox.normalize(infobox.artist()).equals(WikipediaInfobox.normalize(artist)));
                })
                .flatMapMany(page -> {
                    var titles = WikipediaInfobox.trackListing(page.wikitext());
                    return Flux.range(0, titles.size()).map(index -> TrackFinding.titled(index + 1, titles.get(index)));
                })
                .timeout(timeout);
    }

    private Mono<Page> album(String artist, String title) {
        return album(artist, title, true);
    }

    private Mono<Page> album(String artist, String title, boolean leadOnly) {
        if (title == null || title.isBlank()) {
            return Mono.empty();
        }
        var query = title.strip() + (artist == null || artist.isBlank() ? "" : " " + artist.strip()) + " album";
        return page(query, title, leadOnly);
    }

    private record Page(String title, String wikitext) {
    }

    /** The wikitext (of the lead section, or the whole article) of the first search result whose title is this name; empty when there is none. */
    private Mono<Page> page(String query, String name, boolean leadOnly) {
        var wanted = WikipediaInfobox.normalize(name);
        return client.get().uri(API + "action=query&list=search&srlimit=5&srsearch={q}", query)
                .retrieve().bodyToMono(JsonNode.class)
                .flatMapMany(json -> Flux.fromIterable(json.path("query").path("search")))
                .map(hit -> hit.path("title").asText(""))
                .filter(title -> !title.endsWith("(disambiguation)") && WikipediaInfobox.normalize(title).equals(wanted))
                .next()
                .flatMap(title -> client.get().uri(API + "action=parse&prop=wikitext&" + (leadOnly ? "section=0&" : "") + "redirects=1&page={title}", title)
                        .retrieve().bodyToMono(JsonNode.class)
                        .flatMap(json -> Mono.justOrEmpty(json.path("parse").path("wikitext").asText(null)))
                        .map(wikitext -> new Page(title, wikitext)));
    }

    /** Where Wikipedia serves this file from; empty when the file is unknown. */
    private Mono<URI> cover(String file) {
        if (file == null) {
            return Mono.empty();
        }
        return client.get().uri(API + "action=query&prop=imageinfo&iiprop=url&titles={title}", "File:" + file)
                .retrieve().bodyToMono(JsonNode.class)
                .flatMap(json -> Mono.justOrEmpty(json.path("query").path("pages").path(0).path("imageinfo").path(0).path("url").asText(null)))
                .flatMap(url -> Mono.fromCallable(() -> URI.create(url)).onErrorResume(IllegalArgumentException.class, e -> Mono.empty()));
    }
}
