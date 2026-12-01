package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.tunelad.track.ArtistKind;
import org.tunelad.tune.DanceType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * irishtune.info (ADR 0005), whose pages are read strictly by {@link IrishtuneSearchPage}, {@link IrishtuneAlbumPage}
 * and {@link IrishtuneTunePage}: there is no API. An Album is found, never built, because the code of its page is
 * opaque: the site's album search by musician lists the Artist's albums, and the one row whose Artist and title equal
 * the Album's (ignoring case, accents, punctuation and a leading "The") is the Album; none or several count as unknown.
 * <p>
 * It knows an Album's release year (stored as 1 January) and cover, a Band's members (the musicians of an album, only
 * when there are several: one is no proof of a solo Artist, so it never answers a kind alone) and the Tunes of a
 * track, each matched to a thesession.org Tune by title and Dance type, with the usual key of its tune page. It gives
 * no author, ABC or Dance type. A page that is not the expected one counts as not known and is logged.
 * <p>
 * Requests are sequential, with a generic User-Agent, and never fetch audio or anything under {@code /my/}. Fails when
 * irishtune.info is unreachable, answers an error (except 404: not known) or does not answer within the timeout: the
 * pipeline then skips this source.
 */
@Slf4j
@Component
class IrishtuneSource implements EnrichmentSource {

    static final String ID = "irishtune";

    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9+._-]+");

    private final WebClient client;

    private final WebClient thesession;

    private final Duration timeout;

    @Autowired
    IrishtuneSource(WebClient.Builder builder,
                    @Value("${tunelad.enrichment.irishtune-url:https://www.irishtune.info}") String url,
                    @Value("${tunelad.enrichment.thesession-url:https://thesession.org}") String thesessionUrl,
                    EnrichmentProperties properties) {
        this(builder, url, thesessionUrl, properties.timeout());
    }

    IrishtuneSource(String url, String thesessionUrl, Duration timeout) {
        this(WebClient.builder(), url, thesessionUrl, timeout);
    }

    /** The builder is Spring Boot's when injected: it observes each call, which is how the source is monitored. */
    private IrishtuneSource(WebClient.Builder builder, String url, String thesessionUrl, Duration timeout) {
        this.client = builder.clone().baseUrl(url).defaultHeader(HttpHeaders.USER_AGENT, WikipediaSource.USER_AGENT).build();
        this.thesession = builder.clone().baseUrl(thesessionUrl).defaultHeader(HttpHeaders.USER_AGENT, WikipediaSource.USER_AGENT).build();
        this.timeout = timeout;
    }

    @Override
    public String id() {
        return ID;
    }

    /** The release year of the album page (else the year of the search row) as 1 January, and its cover. */
    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return found(artist, title)
                .map(album -> {
                    var year = album.page().year() != null ? album.page().year() : album.row().year();
                    return new AlbumFinding(LocalDate.of(year, 1, 1), album.page().cover());
                })
                .filter(finding -> !finding.isEmpty())
                .timeout(timeout);
    }

    /**
     * The musicians of the most recent album (by year) listed for this Artist, when there are several: a Band with
     * those members. Only the search is needed, no album page is fetched.
     */
    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        var wanted = WikipediaInfobox.normalize(name);
        return search(name)
                .flatMap(page -> Mono.justOrEmpty(page.rows().stream()
                        .filter(row -> WikipediaInfobox.normalize(row.artist()).equals(wanted))
                        .max(Comparator.comparingInt(IrishtuneSearchPage.Row::year))))
                .map(row -> IrishtuneAlbumPage.musicians(row.musicians().replaceFirst("\\.$", "")))
                .filter(members -> members.size() > 1)
                .map(members -> new ArtistFinding(ArtistKind.BAND, members))
                .timeout(timeout);
    }

    /**
     * The Tunes of the album's track at this place (from 1), in order, each as a thesession.org Tune matched by title
     * and Dance type with irishtune.info's usual key for it. A Tune with an unknown rhythm, no match or several matches
     * is skipped alone, and so is one whose lookup fails.
     */
    @Override
    public Flux<TuneFinding> findTunes(String artist, String album, int position) {
        return found(artist, album)
                .flatMapMany(found -> position < 1 || position > found.page().tracks().size()
                        ? Flux.empty() : Flux.fromIterable(found.page().tracks().get(position - 1).tunes()))
                .concatMap(tune -> match(tune)
                        .timeout(timeout)
                        .onErrorResume(error -> {
                            log.warn("irishtune.info Tune '{}' skipped: {}", tune.title(), error.toString());
                            return Mono.empty();
                        }));
    }

    /**
     * The track list of the album page: a track at the number the page gives it (on a multi-disc album counted on from
     * the discs before), titled by the names of its Tunes joined with " / " (the page has no track titles), with those
     * Tunes by their irishtune.info title and Dance type. A track with a rhythm that is no Dance type keeps the Tune
     * without a type. Empty when the album is not found or the labels of the track table cannot be trusted.
     */
    @Override
    public Flux<TrackFinding> findTrackList(String artist, String album) {
        return found(artist, album)
                .flatMapMany(found -> found.page().positions().map(positions -> Flux.range(0, positions.size())
                        .map(index -> TrackFinding.ofTunes(positions.get(index), found.page().tracks().get(index).tunes().stream()
                                .map(tune -> new TrackFinding.Tune(tune.title(), IrishtuneTunePage.danceType(tune.rhythm()).orElse(null), null))
                                .toList()))).orElseGet(Flux::empty))
                .timeout(timeout);
    }

    /** The instruments printed beside each musician of the album page, by name; empty when none is listed. */
    @Override
    public Mono<Map<String, List<String>>> findInstruments(String artist, String album) {
        return found(artist, album)
                .map(found -> found.page().instruments())
                .filter(instruments -> instruments.values().stream().anyMatch(list -> !list.isEmpty()))
                .timeout(timeout);
    }

    /**
     * The usual key of the one tune of this name and Dance type that irishtune.info's tune search lists; empty when none
     * or several do, the page is not the expected one or the mode is no key.
     */
    @Override
    public Mono<String> findKey(String name, DanceType type) {
        if (name == null || name.isBlank() || type == null) {
            return Mono.empty();
        }
        return html(uri -> uri.path("/search.php").queryParam("filtersopen", 0).queryParam("lookfor", "words")
                .queryParam("term", "{term}").queryParam("type", "any").build(IrishtuneTuneSearchPage.searchTerm(name)))
                .flatMap(html -> {
                    var page = IrishtuneTuneSearchPage.parse(html);
                    if (page.isEmpty()) {
                        log.warn("irishtune.info tune search is not in the expected layout or lists nothing");
                    }
                    return Mono.justOrEmpty(page);
                })
                .flatMap(page -> Mono.justOrEmpty(page.key(name, type)))
                .timeout(timeout);
    }

    private record Found(IrishtuneSearchPage.Row row, IrishtuneAlbumPage page) {
    }

    private Mono<Found> found(String artist, String title) {
        if (artist == null || artist.isBlank() || title == null || title.isBlank()) {
            return Mono.empty();
        }
        return search(artist)
                .flatMap(page -> Mono.justOrEmpty(page.find(artist, title)))
                .filter(row -> CODE.matcher(row.code()).matches())
                .flatMap(row -> html(uri -> uri.path("/album/" + row.code() + "/").build())
                        .flatMap(html -> {
                            var page = IrishtuneAlbumPage.parse(html);
                            if (page.isEmpty()) {
                                log.warn("irishtune.info album page {} is not in the expected layout", row.code());
                            }
                            return Mono.justOrEmpty(page);
                        })
                        .map(page -> new Found(row, page)));
    }

    private Mono<IrishtuneSearchPage> search(String artist) {
        return html(uri -> uri.path("/album-search.php").queryParam("form", "musician")
                .queryParam("value", "{value}").build(IrishtuneSearchPage.searchValue(artist)))
                .flatMap(html -> {
                    var page = IrishtuneSearchPage.parse(html);
                    if (page.isEmpty()) {
                        log.warn("irishtune.info album search is not in the expected layout");
                    }
                    return Mono.justOrEmpty(page);
                });
    }

    /** The one thesession.org Tune of this title and Dance type, with the usual key of its irishtune.info page. */
    private Mono<TuneFinding> match(IrishtuneAlbumPage.Tune tune) {
        var type = IrishtuneTunePage.danceType(tune.rhythm());
        if (type.isEmpty()) {
            return Mono.empty();
        }
        var wanted = WikipediaInfobox.normalize(tune.title());
        return thesession.get().uri(uri -> uri.path("/tunes/search").queryParam("q", "{q}").queryParam("format", "json")
                        .queryParam("perpage", 50).build(tune.title()))
                .retrieve().bodyToMono(JsonNode.class)
                .flatMapMany(json -> Flux.fromIterable(json.path("tunes")))
                .filter(found -> found.path("id").canConvertToInt() && WikipediaInfobox.normalize(found.path("name").asText("")).equals(wanted)
                        && DanceType.fromValue(found.path("type").asText(null)).filter(type.get()::equals).isPresent())
                .map(found -> found.path("id").asInt())
                .distinct()
                .collectList()
                .filter(ids -> ids.size() == 1)
                .flatMap(ids -> key(tune.tuneId()).map(key -> new TuneFinding(ids.get(0), null, null, key))
                        .defaultIfEmpty(new TuneFinding(ids.get(0), null, null, null)));
    }

    /** The usual key of the tune page; empty when the page is unknown, unreadable or fails: the Tune is kept without it. */
    private Mono<String> key(int tuneId) {
        return html(uri -> uri.path("/tune/" + tuneId + "/").build())
                .flatMap(html -> Mono.justOrEmpty(IrishtuneTunePage.parse(html)))
                .map(IrishtuneTunePage::key)
                .onErrorResume(error -> {
                    log.warn("irishtune.info tune page {} skipped: {}", tuneId, error.toString());
                    return Mono.empty();
                });
    }

    /** The body of a page; empty when the site answers 404. */
    private Mono<String> html(java.util.function.Function<org.springframework.web.util.UriBuilder, java.net.URI> uri) {
        return client.get().uri(uri).retrieve().bodyToMono(String.class)
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error));
    }
}
