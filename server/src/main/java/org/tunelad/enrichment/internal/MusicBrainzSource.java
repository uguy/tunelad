package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriBuilder;
import org.tunelad.track.ArtistKind;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * MusicBrainz, through its JSON web service ({@code /ws/2}, {@code fmt=json}), asked first of the external sources. It
 * knows an Artist (kind, area, life-span, the instruments of a musician, official website, the members of a group with
 * the years of their membership, the English Wikipedia article it links) and an Album (release date, track list, cover);
 * it knows no Tune, so it never answers {@link #findTunes} or {@link #findKey}.
 * <p>
 * An Artist is found by a search on its name and one lookup of the single exact match; an Album by a release-group search
 * on its Artist and title, a lookup of that release group for its releases and a lookup of the earliest release for its
 * tracks. A search with no single exact match above the score threshold, or a page that is not about the Artist or
 * Album, counts as not known. Its cover is the front image the Cover Art Archive holds for the release group, which the
 * pipeline copies. Only public data is read: annotations (CC BY-NC-SA) are not read, let alone stored.
 * <p>
 * Every request goes through the {@link MusicBrainzGate}, carries the User-Agent MusicBrainz asks for (application name,
 * version and contact) and is never retried. Fails when MusicBrainz is unreachable, answers an error (a 503 when it
 * throttles; 404 is not known) or does not answer within the timeout: the pipeline then skips this source.
 */
@Slf4j
@Component
class MusicBrainzSource implements EnrichmentSource {

    static final String ID = "musicbrainz";

    /** The lowest search score of a result that may be the one asked for. */
    static final int MIN_SCORE = 90;

    /** The attributes of a "member of band" relationship that are no instrument. */
    private static final Set<String> NOT_INSTRUMENTS = Set.of("original", "additional", "guest", "minor", "task", "solo", "founder");

    private static final Pattern WIKIPEDIA = Pattern.compile("^https://en\\.wikipedia\\.org/wiki/([^?#/]+)$");

    private static final int CACHED_ALBUMS = 32;

    private final WebClient client;

    private final WebClient coverArt;

    private final String coverArtUrl;

    private final Duration timeout;

    private final MusicBrainzGate gate;

    /** The releases resolved lately, so that the Album's date, cover and track list cost one chain of requests. */
    private final Map<String, Mono<Optional<Release>>> releases = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Mono<Optional<Release>>> eldest) {
            return size() > CACHED_ALBUMS;
        }
    });

    @Autowired
    MusicBrainzSource(WebClient.Builder builder,
                      @Value("${tunelad.enrichment.musicbrainz-url:https://musicbrainz.org}") String url,
                      @Value("${tunelad.enrichment.coverart-url:https://coverartarchive.org}") String coverArtUrl,
                      EnrichmentProperties properties, MusicBrainzGate gate, ObjectProvider<BuildProperties> build) {
        this(builder, url, coverArtUrl, properties.timeout(), properties.musicbrainz().contact(),
                build.stream().findFirst().map(BuildProperties::getVersion).orElse("dev"), gate);
    }

    MusicBrainzSource(String url, String coverArtUrl, Duration timeout, String contact, String version, MusicBrainzGate gate) {
        this(WebClient.builder(), url, coverArtUrl, timeout, contact, version, gate);
    }

    /** The builder is Spring Boot's when injected: it observes each call, which is how the source is monitored. */
    private MusicBrainzSource(WebClient.Builder builder, String url, String coverArtUrl, Duration timeout, String contact,
                              String version, MusicBrainzGate gate) {
        var userAgent = userAgent(version, contact);
        this.client = builder.clone().baseUrl(url).defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE).build();
        this.coverArt = builder.clone().baseUrl(coverArtUrl).defaultHeader(HttpHeaders.USER_AGENT, userAgent).build();
        this.coverArtUrl = coverArtUrl.replaceFirst("/+$", "");
        this.timeout = timeout;
        this.gate = gate;
    }

    /** The application name, its version and the contact, as MusicBrainz asks: {@code Name/version ( contact )}. */
    static String userAgent(String version, String contact) {
        return "TuneLad/" + version + " ( " + contact + " )";
    }

    @Override
    public String id() {
        return ID;
    }

    // Artists

    /** The Artist's details when exactly one Artist of that name (or alias) scores above the threshold; empty otherwise. */
    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        var wanted = WikipediaInfobox.normalize(name);
        return get(uri -> uri.path("/ws/2/artist").queryParam("query", "{query}").queryParam("fmt", "json").queryParam("limit", 10)
                .build("artist:" + quoted(name.strip())))
                .map(json -> only(json.path("artists"), candidate -> named(candidate, wanted)))
                .flatMap(Mono::justOrEmpty)
                .flatMap(candidate -> get(uri -> uri.path("/ws/2/artist/" + candidate.path("id").asText())
                        .queryParam("inc", "url-rels+artist-rels+aliases").queryParam("fmt", "json").build())
                        .filter(artist -> artist.path("id").asText().equals(candidate.path("id").asText()) && named(artist, wanted)))
                .map(MusicBrainzSource::toArtist)
                .filter(finding -> !finding.isEmpty());
    }

    static ArtistFinding toArtist(JsonNode json) {
        var kind = switch (json.path("type").asText("")) {
            case "Group" -> ArtistKind.BAND;
            case "Person" -> ArtistKind.MUSICIAN;
            default -> null;
        };
        var origin = text(json.path("area").path("name"));
        if (origin == null) {
            origin = text(json.path("begin-area").path("name"));
        }
        var website = (URI) null;
        var wikipedia = (String) null;
        var members = new LinkedHashMap<String, ArtistFinding.MemberYears>();
        var instruments = new LinkedHashSet<String>();
        for (var relation : json.path("relations")) {
            var type = relation.path("type").asText("");
            switch (type) {
                case "official homepage" -> {
                    var uri = web(relation.path("url").path("resource").asText(null));
                    website = website == null ? uri : website;
                }
                case "wikipedia" -> {
                    var matcher = WIKIPEDIA.matcher(relation.path("url").path("resource").asText(""));
                    if (wikipedia == null && matcher.matches()) {
                        wikipedia = URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8).replace('_', ' ');
                    }
                }
                case "member of band" -> {
                    if (kind == ArtistKind.BAND && "backward".equals(relation.path("direction").asText())) {
                        member(members, relation);
                    } else if (kind == ArtistKind.MUSICIAN && "forward".equals(relation.path("direction").asText())) {
                        relation.path("attributes").forEach(attribute -> {
                            var instrument = attribute.asText("").strip().toLowerCase(Locale.ROOT);
                            if (!instrument.isEmpty() && !NOT_INSTRUMENTS.contains(instrument)) {
                                instruments.add(instrument);
                            }
                        });
                    }
                }
                default -> {
                }
            }
        }
        var memberYears = new LinkedHashMap<String, ArtistFinding.MemberYears>();
        members.forEach((name, years) -> {
            if (years.from() != null || years.until() != null) {
                memberYears.put(name, years);
            }
        });
        return new ArtistFinding(kind, new ArrayList<>(members.keySet()), origin, year(json.path("life-span").path("begin").asText(null)),
                new ArrayList<>(instruments), website, null, memberYears, wikipedia);
    }

    /** Adds the member of this "member of band" relationship, merging the periods of one who left and came back. */
    private static void member(Map<String, ArtistFinding.MemberYears> members, JsonNode relation) {
        var name = text(relation.path("artist").path("name"));
        if (name == null) {
            return;
        }
        var from = year(relation.path("begin").asText(null));
        var until = relation.path("ended").asBoolean(false) ? year(relation.path("end").asText(null)) : null;
        var before = members.get(name);
        if (before != null) {
            from = before.from() == null || from == null ? null : Math.min(before.from(), from);
            until = before.until() == null || until == null ? null : Math.max(before.until(), until);
        }
        members.put(name, new ArtistFinding.MemberYears(from, until));
    }

    // Albums

    /** The earliest release's date and the Cover Art Archive's front cover of the release group, when it has one. */
    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return release(artist, title)
                .flatMap(release -> cover(release.group())
                        .map(cover -> new AlbumFinding(release.date(), cover))
                        .defaultIfEmpty(new AlbumFinding(release.date(), null)))
                .filter(finding -> !finding.isEmpty());
    }

    /** The tracks of the earliest release, in order, by their titles. */
    @Override
    public Flux<TrackFinding> findTrackList(String artist, String album) {
        return release(artist, album).flatMapMany(release -> Flux.fromIterable(release.tracks()));
    }

    private record Release(String group, LocalDate date, List<TrackFinding> tracks) {
    }

    private Mono<Release> release(String artist, String title) {
        if (artist == null || artist.isBlank() || title == null || title.isBlank()) {
            return Mono.empty();
        }
        var key = WikipediaInfobox.normalize(artist) + "\n" + WikipediaInfobox.normalize(title);
        return releases.computeIfAbsent(key, k -> lookup(artist, title).map(Optional::of).defaultIfEmpty(Optional.empty())
                        .cache(value -> Duration.ofMinutes(5), error -> Duration.ZERO, () -> Duration.ofMinutes(5)))
                .flatMap(Mono::justOrEmpty);
    }

    private Mono<Release> lookup(String artist, String title) {
        var wantedTitle = WikipediaInfobox.normalize(title);
        var wantedArtist = WikipediaInfobox.normalize(artist);
        return get(uri -> uri.path("/ws/2/release-group").queryParam("query", "{query}").queryParam("fmt", "json").queryParam("limit", 10)
                .build("releasegroup:" + quoted(title.strip()) + " AND artist:" + quoted(artist.strip())))
                .map(json -> only(json.path("release-groups"), group -> WikipediaInfobox.normalize(group.path("title").asText("")).equals(wantedTitle)
                        && credited(group.path("artist-credit"), wantedArtist)))
                .flatMap(Mono::justOrEmpty)
                .flatMap(group -> get(uri -> uri.path("/ws/2/release-group/" + group.path("id").asText())
                        .queryParam("inc", "releases").queryParam("fmt", "json").build())
                        .flatMap(detail -> Mono.justOrEmpty(earliest(detail.path("releases")))
                                .flatMap(chosen -> get(uri -> uri.path("/ws/2/release/" + chosen.path("id").asText())
                                        .queryParam("inc", "recordings").queryParam("fmt", "json").build())
                                        .flatMap(release -> Mono.justOrEmpty(tracks(release)))
                                        .map(tracks -> new Release(group.path("id").asText(),
                                                orElse(date(chosen.path("date").asText(null)), date(detail.path("first-release-date").asText(null))),
                                                tracks)))));
    }

    /** The release with the earliest date; one with no date only when none has one. Empty for no release. */
    private static JsonNode earliest(JsonNode releases) {
        var all = new ArrayList<JsonNode>();
        releases.forEach(all::add);
        return all.stream().filter(release -> release.path("id").isString())
                .filter(release -> date(release.path("date").asText(null)) != null)
                .min(Comparator.comparing(release -> date(release.path("date").asText())))
                .orElseGet(() -> all.stream().filter(release -> release.path("id").isString()).findFirst().orElse(null));
    }

    /** The tracks of all the media of a release, numbered on in order; empty when one has no title, so the list is no longer to be trusted. */
    private static Optional<List<TrackFinding>> tracks(JsonNode release) {
        var tracks = new ArrayList<TrackFinding>();
        for (var medium : release.path("media")) {
            for (var track : medium.path("tracks")) {
                var title = track.path("title").asText("").strip();
                if (title.isEmpty()) {
                    return Optional.empty();
                }
                tracks.add(TrackFinding.titled(tracks.size() + 1, title));
            }
        }
        return tracks.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(tracks));
    }

    /** The URL of the release group's front cover when the Cover Art Archive holds one; empty when not or when it cannot be asked. */
    private Mono<URI> cover(String group) {
        return coverArt.head().uri("/release-group/{id}/front", group)
                .exchangeToMono(response -> response.releaseBody().thenReturn(response.statusCode()))
                .timeout(timeout)
                .filter(status -> status.is2xxSuccessful() || status.is3xxRedirection())
                .map(status -> URI.create(coverArtUrl + "/release-group/" + group + "/front"))
                .onErrorResume(error -> {
                    log.info("Cover Art Archive not asked for {}: {}", group, error.toString());
                    return Mono.empty();
                });
    }

    // Requests and reading

    /** One request in its turn at the gate; empty when MusicBrainz does not know (404), fails on any other error. */
    private Mono<JsonNode> get(Function<UriBuilder, URI> uri) {
        return gate.run(() -> client.get().uri(uri).retrieve().bodyToMono(JsonNode.class).timeout(timeout)
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error)));
    }

    /** The only result for which the test holds and whose score reaches the threshold; empty when none or several do. */
    private static Optional<JsonNode> only(JsonNode results, java.util.function.Predicate<JsonNode> matches) {
        var found = new LinkedHashMap<String, JsonNode>();
        for (var result : results) {
            if (result.path("score").asInt(0) >= MIN_SCORE && result.path("id").isString() && matches.test(result)) {
                found.putIfAbsent(result.path("id").asText(), result);
            }
        }
        return found.size() == 1 ? Optional.of(found.values().iterator().next()) : Optional.empty();
    }

    /** Whether the Artist's name or one of its aliases is the wanted one. */
    private static boolean named(JsonNode artist, String wanted) {
        if (WikipediaInfobox.normalize(artist.path("name").asText("")).equals(wanted)) {
            return true;
        }
        for (var alias : artist.path("aliases")) {
            if (WikipediaInfobox.normalize(alias.path("name").asText("")).equals(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the artist credit is the wanted Artist: its one name, or all its names joined as credited. */
    private static boolean credited(JsonNode credit, String wanted) {
        var joined = new StringBuilder();
        var single = credit.size() == 1;
        for (var part : credit) {
            joined.append(part.path("name").asText("")).append(part.path("joinphrase").asText(""));
            if (single && WikipediaInfobox.normalize(part.path("artist").path("name").asText("")).equals(wanted)) {
                return true;
            }
        }
        return WikipediaInfobox.normalize(joined.toString()).equals(wanted);
    }

    /** The text of a Lucene phrase: quoted, with the quote and the backslash escaped. */
    static String quoted(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String text(JsonNode node) {
        var text = node.asText("").strip();
        return text.isEmpty() ? null : text;
    }

    private static URI web(String address) {
        try {
            var uri = address == null ? null : URI.create(address.strip());
            return uri != null && uri.getHost() != null && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) ? uri : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Integer year(String date) {
        return date != null && date.matches("\\d{4}(-.*)?") ? Integer.valueOf(date.substring(0, 4)) : null;
    }

    /** A date of MusicBrainz, which may be only a year or a month: read as the first day of it; null when it is none. */
    static LocalDate date(String value) {
        if (value == null) {
            return null;
        }
        var parts = value.strip().split("-");
        try {
            if (parts.length == 0 || parts.length > 3 || !parts[0].matches("\\d{4}") || (parts.length > 1 && !parts[1].matches("\\d{2}"))
                    || (parts.length > 2 && !parts[2].matches("\\d{2}"))) {
                return null;
            }
            return LocalDate.of(Integer.parseInt(parts[0]), parts.length > 1 ? Integer.parseInt(parts[1]) : 1,
                    parts.length > 2 ? Integer.parseInt(parts[2]) : 1);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static LocalDate orElse(LocalDate date, LocalDate other) {
        return date != null ? date : other;
    }
}
