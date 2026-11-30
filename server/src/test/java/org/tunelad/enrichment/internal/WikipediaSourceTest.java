package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.tunelad.track.ArtistKind;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The Wikipedia source against a local server answering like the MediaWiki Action API, with wikitext of realistic leads. */
class WikipediaSourceTest {

    HttpServer server;
    WikipediaSource source;
    final List<String> requests = new CopyOnWriteArrayList<>();
    final List<String> userAgents = new CopyOnWriteArrayList<>();

    /** The titles a search for these words finds, and the lead wikitext of each page. */
    static final Map<String, List<String>> SEARCHES = Map.of(
            "dervish band musician", List.of("Dervish (band)", "Dervish Tours"),
            "martin hayes band musician", List.of("Martin Hayes (disambiguation)", "Martin Hayes"),
            "whirling band musician", List.of("Whirling"),
            "dervish village band musician", List.of("Dervish Village"),
            "nobody known band musician", List.of(),
            "live in palma dervish album", List.of("Live in Palma (album)"),
            "date only dervish album", List.of("Date Only"),
            "rock palma dervish album", List.of("Rock Palma"),
            "whirling dervish album", List.of("Whirling"),
            "nothing dervish album", List.of());
    static final Map<String, String> PAGES = Map.of(
            "Dervish (band)", "dervish-lead.wikitext",
            "Martin Hayes", "solo-lead.wikitext",
            "Whirling", "disambiguation.wikitext",
            "Dervish Village", "other-infobox.wikitext",
            "Live in Palma (album)", "album-palma.wikitext",
            "Date Only", "album-date-only.wikitext",
            "Rock Palma", "album-other-artist.wikitext");

    static final String COVER_URL = "https://upload.wikimedia.org/wikipedia/en/a/ab/Dervish_-_Live_in_Palma.jpg";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/w/api.php", this::api);
        server.start();
        source = new WikipediaSource("http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(1));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void api(HttpExchange exchange) throws IOException {
        var query = exchange.getRequestURI().getRawQuery();
        requests.add(query);
        userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        var params = new HashMap<String, String>();
        Arrays.stream(query.split("&")).forEach(pair -> {
            var kv = pair.split("=", 2);
            params.put(kv[0], URLDecoder.decode(kv.length > 1 ? kv[1] : "", StandardCharsets.UTF_8));
        });
        var search = params.getOrDefault("srsearch", "").toLowerCase();
        if (search.contains("slow")) {
            sleep(3000);
        }
        if (search.contains("broken")) {
            reply(exchange, 503, "");
        } else if ("search".equals(params.get("list"))) {
            reply(exchange, 200, search(SEARCHES.getOrDefault(search, List.of())));
        } else if ("parse".equals(params.get("action"))) {
            var fixture = PAGES.get(params.get("page"));
            reply(exchange, 200, fixture == null
                    ? "{\"error\":{\"code\":\"missingtitle\",\"info\":\"The page you specified doesn't exist.\"}}"
                    : "{\"parse\":{\"title\":\"" + params.get("page") + "\",\"pageid\":1,\"wikitext\":" + json(fixture(fixture)) + "}}");
        } else {
            var known = "File:Dervish - Live in Palma.jpg".equals(params.get("titles"));
            reply(exchange, 200, known
                    ? "{\"batchcomplete\":true,\"query\":{\"pages\":[{\"pageid\":2,\"ns\":6,\"title\":\"File:Dervish - Live in Palma.jpg\","
                    + "\"imageinfo\":[{\"url\":\"" + COVER_URL + "\"}]}]}}"
                    : "{\"batchcomplete\":true,\"query\":{\"pages\":[{\"ns\":6,\"title\":\"" + params.get("titles") + "\",\"missing\":true}]}}");
        }
    }

    private static String search(List<String> titles) {
        var hits = new ArrayList<String>();
        titles.forEach(title -> hits.add("{\"ns\":0,\"title\":" + json(title) + ",\"pageid\":1,\"snippet\":\"...\"}"));
        return "{\"batchcomplete\":true,\"query\":{\"searchinfo\":{\"totalhits\":" + hits.size() + "},\"search\":[" + String.join(",", hits) + "]}}";
    }

    private static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private static String fixture(String name) {
        try {
            return new ClassPathResource("wikipedia/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void is_the_wikipedia_source() {
        assertThat(source.id()).isEqualTo("wikipedia");
    }

    @Test
    void a_band_is_found_with_its_current_and_past_members() {
        var finding = source.findArtist("Dervish").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.members()).containsExactly("Cathy Jordan", "Shane Mitchell", "Liam Kelly", "Brian McDonagh",
                "Michael Holmes", "Martin McGinley");
    }

    @Test
    void a_solo_performer_is_a_musician_without_members() {
        var finding = source.findArtist("Martin Hayes").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(finding.members()).isEmpty();
    }

    @Test
    void a_disambiguation_page_is_not_known() {
        assertThat(source.findArtist("Whirling").block()).isNull();
    }

    @Test
    void a_page_that_is_not_about_a_musician_is_not_known() {
        assertThat(source.findArtist("Dervish Village").block()).isNull();
    }

    @Test
    void an_artist_without_an_article_is_not_known() {
        assertThat(source.findArtist("Nobody Known").block()).isNull();
    }

    @Test
    void a_search_result_with_another_title_is_not_taken() {
        // The search finds "Dervish Tours" too, but only a page titled like the Artist counts
        source.findArtist("Dervish").block();

        assertThat(requests).noneMatch(request -> request.contains("Tours"));
    }

    @Test
    void a_blank_name_is_not_asked() {
        assertThat(source.findArtist(" ").block()).isNull();
        assertThat(requests).isEmpty();
    }

    @Test
    void requests_name_a_generic_client_without_any_personal_contact() {
        source.findArtist("Dervish").block();

        assertThat(userAgents).isNotEmpty().allSatisfy(agent -> assertThat(agent).startsWith("MusicCollectionEnricher/").doesNotContain("@", "tunelad", "uguy"));
    }

    @Test
    void a_server_error_fails_so_that_the_source_is_skipped() {
        assertThatThrownBy(() -> source.findArtist("Broken").block()).isNotNull();
    }

    @Test
    void a_slow_answer_fails_so_that_the_source_is_skipped() {
        assertThatThrownBy(() -> source.findArtist("Slow").block()).hasMessageContaining("Timeout");
    }

    @Test
    void an_album_has_its_release_date_and_cover() {
        var finding = source.findAlbum("Dervish", "Live in Palma").block();

        assertThat(finding.releaseDate()).isEqualTo(java.time.LocalDate.of(1999, 5, 1));
        assertThat(finding.cover()).isEqualTo(java.net.URI.create(COVER_URL));
    }

    @Test
    void an_album_article_with_only_a_date_gives_no_cover() {
        var finding = source.findAlbum("Dervish", "Date Only").block();

        assertThat(finding.releaseDate()).isEqualTo(java.time.LocalDate.of(1999, 5, 1));
        assertThat(finding.cover()).isNull();
        // No file is looked up when the infobox names none
        assertThat(requests).noneMatch(request -> request.contains("imageinfo"));
    }

    @Test
    void an_album_of_another_artist_is_not_known() {
        assertThat(source.findAlbum("Dervish", "Rock Palma").block()).isNull();
    }

    @Test
    void a_disambiguation_page_or_no_article_is_not_an_album() {
        assertThat(source.findAlbum("Dervish", "Whirling").block()).isNull();
        assertThat(source.findAlbum("Dervish", "Nothing").block()).isNull();
    }

    @Test
    void an_album_lookup_that_fails_fails_so_that_the_source_is_skipped() {
        assertThatThrownBy(() -> source.findAlbum("Dervish", "Broken").block()).isNotNull();
        assertThatThrownBy(() -> source.findAlbum("Dervish", "Slow").block()).hasMessageContaining("Timeout");
    }

    @Test
    void a_tune_is_never_asked() {
        assertThat(source.findTunes("Dervish", "Live in Palma", 1).collectList().block()).isEmpty();
        assertThat(requests).isEmpty();
    }
}
