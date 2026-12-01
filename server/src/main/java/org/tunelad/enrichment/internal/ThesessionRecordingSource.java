package org.tunelad.enrichment.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.tunelad.tune.DanceType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * thesession.org, through its JSON API: {@code GET /recordings/search?q=&format=json} then
 * {@code GET /recordings/{id}?format=json}.
 * <p>
 * What it exposes is a recording's name, its Artist's name and the tunes of its tracks. It exposes no cover, no release
 * date (the {@code date} of a recording is when a member added it to the site), no Artist kind and no band members, so
 * {@link #findAlbum} and {@link #findArtist} answer empty without asking: missing details stay empty. The recording
 * lookup itself ({@link #findRecording}) is what the Tune finding builds on.
 */
@Component
class ThesessionRecordingSource implements EnrichmentSource {

    static final String ID = "thesession";

    private final WebClient client;

    private final Duration timeout;

    @Autowired
    ThesessionRecordingSource(WebClient.Builder builder,
                              @Value("${tunelad.enrichment.thesession-url:https://thesession.org}") String url,
                              EnrichmentProperties properties) {
        this(builder, url, properties.timeout());
    }

    ThesessionRecordingSource(String url, Duration timeout) {
        this(WebClient.builder(), url, timeout);
    }

    /** The builder is Spring Boot's when injected: it observes each call, which is how the source is monitored. */
    private ThesessionRecordingSource(WebClient.Builder builder, String url, Duration timeout) {
        this.client = builder.baseUrl(url).build();
        this.timeout = timeout;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return Mono.empty();
    }

    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        return Mono.empty();
    }

    /**
     * The tunes of the recording's track at this place: each with the Reference transcription thesession.org gives it.
     * thesession.org publishes no composer for a tune, so the author stays unknown. Fails like {@link #findRecording},
     * and when thesession.org fails on a tune.
     */
    @Override
    public Flux<TuneFinding> findTunes(String artist, String album, int position) {
        return findRecording(artist, album)
                .flatMapMany(recording -> position < 1 || position > recording.tracks().size()
                        ? Flux.empty() : Flux.fromIterable(recording.tracks().get(position - 1)))
                .concatMap(this::tune);
    }

    /**
     * The track list of the recording: each track titled by the names of its tunes joined with " / " (thesession.org
     * gives a track no title of its own), with those tunes. A tune that thesession.org does not know or does not name
     * makes the whole list unknown, since a title built without it would be wrong. Fails like {@link #findRecording},
     * and when thesession.org fails on a tune.
     */
    @Override
    public Flux<TrackFinding> findTrackList(String artist, String album) {
        return findRecording(artist, album)
                .flatMapMany(recording -> Flux.range(0, recording.tracks().size())
                        .concatMap(index -> Flux.fromIterable(recording.tracks().get(index))
                                .concatMap(this::listed)
                                .collectList()
                                .map(tunes -> tunes.size() == recording.tracks().get(index).size()
                                        ? Optional.of(TrackFinding.ofTunes(index + 1, tunes)) : Optional.<TrackFinding>empty())))
                .collectList()
                .flatMapMany(tracks -> tracks.stream().allMatch(Optional::isPresent)
                        ? Flux.fromStream(tracks.stream().map(Optional::get)) : Flux.empty());
    }

    /**
     * The Reference transcription and usual key of the Tune with this id, or else of the one Tune whose name and Dance
     * type are these (several, or none, count as unknown). thesession.org publishes no composer, so the author stays
     * unknown. Fails when thesession.org is unreachable or answers an error other than 404.
     */
    @Override
    public Mono<TuneFinding> findTune(Integer sourceId, String name, DanceType type) {
        Mono<Integer> id;
        if (sourceId != null) {
            id = Mono.just(sourceId);
        } else if (name == null || name.isBlank() || type == null) {
            return Mono.empty();
        } else {
            id = client.get().uri(uri -> uri.path("/tunes/search").queryParam("q", name.strip()).queryParam("format", "json").queryParam("perpage", 50).build())
                    .retrieve().bodyToMono(JsonNode.class)
                    .flatMapMany(json -> Flux.fromIterable(json.path("tunes")))
                    .filter(found -> found.path("id").canConvertToInt() && same(found.path("name").asText(null), name)
                            && DanceType.fromValue(found.path("type").asText(null)).filter(type::equals).isPresent())
                    .map(found -> found.path("id").asInt())
                    .distinct().collectList()
                    .filter(ids -> ids.size() == 1)
                    .map(ids -> ids.get(0));
        }
        return id.flatMap(found -> client.get().uri("/tunes/{id}?format=json", found).retrieve().bodyToMono(JsonNode.class)
                        .flatMap(json -> {
                            var tune = toTune(found, json);
                            var key = json.path("settings").path(0).path("key").asText(null);
                            return Mono.just(new TuneFinding(found, null, tune.abc(), key == null || key.isBlank() ? null : key));
                        }))
                .timeout(timeout)
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error));
    }

    private Mono<TrackFinding.Tune> listed(int sourceId) {
        return client.get().uri("/tunes/{id}?format=json", sourceId).retrieve().bodyToMono(JsonNode.class)
                .timeout(timeout)
                .flatMap(json -> {
                    var name = json.path("name").asText("").trim();
                    return name.isEmpty() ? Mono.empty()
                            : Mono.just(new TrackFinding.Tune(name, DanceType.fromValue(json.path("type").asText(null)).orElse(null), sourceId));
                })
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error));
    }

    private Mono<TuneFinding> tune(int sourceId) {
        return client.get().uri("/tunes/{id}?format=json", sourceId).retrieve().bodyToMono(JsonNode.class)
                .timeout(timeout)
                .flatMap(json -> Mono.justOrEmpty(toTune(sourceId, json)))
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error));
    }

    static TuneFinding toTune(int sourceId, JsonNode json) {
        var name = json.path("name").asText("").trim();
        var type = DanceType.fromValue(json.path("type").asText(null));
        var setting = json.path("settings").path(0);
        var body = setting.path("abc").asText(null);
        if (name.isEmpty() || type.isEmpty() || body == null) {
            return new TuneFinding(sourceId, null, null);
        }
        return new TuneFinding(sourceId, null, abc(name, type.get(), setting.path("key").asText(null), body));
    }

    /** A complete ABC tune: thesession.org settings are only the notes (as the Tune import builds it). */
    static String abc(String name, DanceType type, String key, String body) {
        var abcKey = key == null || key.isBlank() ? "C" : key.replace("major", "").replace("minor", "m")
                .replace("dorian", "dor").replace("mixolydian", "mix").replace("lydian", "lyd").replace("phrygian", "phr");
        return "X:1\nT:" + name + "\nM:" + type.meter() + "\nL:1/8\nK:" + abcKey + "\n" + body.replace("\r\n", "\n").replace("!", "\n");
    }

    /**
     * The recording with this name, by this Artist when one is given, ignoring case and surrounding whitespace; empty
     * when thesession.org does not list it. Fails when thesession.org is unreachable, answers an error, or does not
     * answer within the timeout.
     */
    Mono<ThesessionRecording> findRecording(String artist, String name) {
        if (name == null || name.isBlank()) {
            return Mono.empty();
        }
        return client.get().uri(uri -> uri.path("/recordings/search").queryParam("q", name.strip()).queryParam("format", "json").build())
                .retrieve().bodyToMono(JsonNode.class)
                .flatMapMany(json -> Flux.fromIterable(json.path("recordings")))
                .filter(found -> same(found.path("name").asText(null), name) && (artist == null || artist.isBlank()
                        || same(found.path("artist").path("name").asText(null), artist)))
                .next()
                .flatMap(found -> client.get().uri("/recordings/{id}?format=json", found.path("id").asInt())
                        .retrieve().bodyToMono(JsonNode.class))
                .map(ThesessionRecordingSource::toRecording)
                .timeout(timeout)
                .onErrorResume(WebClientResponseException.class,
                        error -> error.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) ? Mono.empty() : Mono.error(error));
    }

    static ThesessionRecording toRecording(JsonNode json) {
        var tracks = new ArrayList<List<Integer>>();
        json.path("tracks").forEach(track -> {
            var tunes = new ArrayList<Integer>();
            track.path("tunes").forEach(tune -> tunes.add(tune.path("id").asInt()));
            tracks.add(tunes);
        });
        return new ThesessionRecording(json.path("id").asInt(), json.path("name").asText(""),
                json.path("artist").path("name").asText(null), tracks);
    }

    private static boolean same(String a, String b) {
        return a != null && b != null && a.strip().toLowerCase(Locale.ROOT).equals(b.strip().toLowerCase(Locale.ROOT));
    }
}
