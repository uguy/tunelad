package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.tunelad.track.ArtistKind;
import org.tunelad.tune.DanceType;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The irishtune.info source against a local server answering with the recorded pages and thesession.org's tune search. */
class IrishtuneSourceTest {

    HttpServer server;
    IrishtuneSource source;
    final List<String> requests = new CopyOnWriteArrayList<>();
    final List<String> userAgents = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/album-search.php", this::search);
        server.createContext("/album/", this::album);
        server.createContext("/tune/", this::tune);
        server.createContext("/tunes/search", this::tunes);
        server.createContext("/search.php", this::tuneSearch);
        server.start();
        var url = "http://localhost:" + server.getAddress().getPort();
        source = new IrishtuneSource(url, url, Duration.ofSeconds(1));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static String value(String query, String name) {
        for (var pair : query.split("&")) {
            var kv = pair.split("=", 2);
            if (kv[0].equals(name)) {
                return URLDecoder.decode(kv.length > 1 ? kv[1] : "", StandardCharsets.UTF_8);
            }
        }
        return "";
    }

    private static String row(String code, int year, String artist, String title, String musicians) {
        return "<tr><td class=\"button\"><a href=\"album/" + code + "/\">Album&nbsp;contents</a></td><td>" + year + "</td><td>"
                + artist + ". <i>" + title + "</i>. " + musicians + "</td></tr>";
    }

    private static String results(String... rows) {
        return "<h2>Album Search Results <img alt=\"cd\"></h2><table class=\"datatable\"><thead><tr><th>Link</th><th>Year</th><th>Album</th></tr></thead><tbody>"
                + String.join("", rows) + "</tbody></table>";
    }

    private void search(HttpExchange exchange) throws IOException {
        requests.add(exchange.getRequestURI().getRawPath() + "?" + exchange.getRequestURI().getRawQuery());
        userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        var artist = value(exchange.getRequestURI().getRawQuery(), "value");
        switch (artist) {
            case "Dervish" -> reply(exchange, 200, "text/html", fixture("irishtune/search-dervish.html"));
            case "Twin" -> reply(exchange, 200, "text/html", results(
                    row("Tw+1", 1990, "Twin", "Same", "A One (fiddle), B Two (flute)."),
                    row("Tw+2", 1991, "Twin", "Same", "A One (fiddle), B Two (flute).")));
            case "Solo" -> reply(exchange, 200, "text/html", results(row("Sol+1", 2001, "Solo", "Alone", "Sam Solo (fiddle).")));
            case "Gone" -> reply(exchange, 200, "text/html", results(row("Gone+1", 2001, "Gone", "Missing", "A One (fiddle), B Two (flute).")));
            case "Odd" -> reply(exchange, 200, "text/html", results(row("Odd+1", 2001, "Odd", "Layout", "A One (fiddle), B Two (flute).")));
            case "Nobody" -> reply(exchange, 200, "text/html", results());
            case "Broken" -> reply(exchange, 503, "text/html", "");
            case "Slow" -> {
                sleep(3000);
                reply(exchange, 200, "text/html", results());
            }
            case "Garbled" -> reply(exchange, 200, "text/html", "<html><body>Maintenance</body></html>");
            default -> reply(exchange, 200, "text/html", results());
        }
    }

    private void album(HttpExchange exchange) throws IOException {
        var path = exchange.getRequestURI().getRawPath();
        requests.add(path);
        switch (path) {
            case "/album/Drv+3/" -> reply(exchange, 200, "text/html", fixture("irishtune/album-drv3.html"));
            case "/album/Drv+4/" -> reply(exchange, 200, "text/html", fixture("irishtune/album-drv4.html"));
            case "/album/Odd+1/" -> reply(exchange, 200, "text/html", "<html><body><h1>Something else</h1></body></html>");
            default -> reply(exchange, 404, "text/html", "");
        }
    }

    private void tune(HttpExchange exchange) throws IOException {
        var path = exchange.getRequestURI().getRawPath();
        requests.add(path);
        if (path.equals("/tune/1701/")) {
            reply(exchange, 200, "text/html", fixture("irishtune/tune-1701.html"));
        } else if (path.equals("/tune/918/")) {
            // A mode that is no key: ignored, the Tune is still found
            reply(exchange, 200, "text/html", fixture("irishtune/tune-1701.html").replace("<td>E Dorian</td>", "<td>E Aeolian</td>"));
        } else {
            reply(exchange, 404, "text/html", "");
        }
    }

    private void tunes(HttpExchange exchange) throws IOException {
        var title = value(exchange.getRequestURI().getRawQuery(), "q");
        requests.add("tunes:" + title);
        switch (title) {
            case "Roscommon Reel" -> reply(exchange, 200, "application/json", tunes(tune(1, "Roscommon Reel", "reel"),
                    tune(9, "Roscommon Reel", "jig"), tune(8, "Roscommon Reels", "reel")));
            case "Eddie Duffy's Favourite" -> reply(exchange, 200, "application/json", tunes(tune(2, "Eddie Duffy's Favourite", "reel"),
                    tune(3, "Eddie Duffy's Favourite", "reel")));
            case "Touching Cloth" -> reply(exchange, 200, "application/json", tunes(tune(4, "The Touching Cloth", "reel")));
            case "Miss Johnstone's Mazurka" -> reply(exchange, 200, "application/json", tunes(tune(10, "Miss Johnstone's Mazurka", "mazurka")));
            case "Youghal Quay" -> reply(exchange, 503, "application/json", "");
            case "Jim Coleman's" -> reply(exchange, 200, "application/json", tunes(tune(11, "Jim Coleman's", "reel")));
            default -> reply(exchange, 200, "application/json", tunes());
        }
    }

    private void tuneSearch(HttpExchange exchange) throws IOException {
        requests.add(exchange.getRequestURI().getRawPath() + "?" + exchange.getRequestURI().getRawQuery());
        userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        switch (value(exchange.getRequestURI().getRawQuery(), "term")) {
            case "Cooley's" -> reply(exchange, 200, "text/html", fixture("irishtune/tune-search-cooley.html"));
            case "Odd" -> reply(exchange, 200, "text/html", "<html><body>Maintenance</body></html>");
            case "Broken" -> reply(exchange, 503, "text/html", "");
            default -> reply(exchange, 200, "text/html", "<html><body><p>Tunes found: <b>0</b></p></body></html>");
        }
    }

    private static String tune(int id, String name, String type) {
        return "{\"id\":" + id + ",\"name\":\"" + name.replace("\"", "\\\"") + "\",\"type\":\"" + type + "\"}";
    }

    private static String tunes(String... tunes) {
        return "{\"format\":\"json\",\"tunes\":[" + String.join(",", tunes) + "]}";
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void reply(HttpExchange exchange, int status, String type, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type + "; charset=utf-8");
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
    void is_the_irishtune_source() {
        assertThat(source.id()).isEqualTo("irishtune");
    }

    @Test
    void an_album_is_found_with_its_year_as_1_january_and_its_cover() {
        var finding = source.findAlbum("Dervish", "At the End of the Day").block();

        assertThat(finding.releaseDate()).isEqualTo(LocalDate.of(1996, 1, 1));
        assertThat(finding.cover()).isEqualTo(URI.create("https://m.media-amazon.com/images/I/41M57Z1EQDL._SX1200_QL90_.jpg"));
        // The page code is requested as the site gives it: the plus is not encoded again
        assertThat(requests).contains("/album/Drv+3/");
        assertThat(requests).anyMatch(request -> request.equals("/album-search.php?form=musician&value=Dervish"));
        assertThat(userAgents).containsOnly(WikipediaSource.USER_AGENT);
    }

    @Test
    void the_album_is_matched_ignoring_case_punctuation_and_a_leading_the() {
        assertThat(source.findAlbum("Dervish", "The LIVE in palma!").block().releaseDate()).isEqualTo(LocalDate.of(1997, 1, 1));
    }

    @Test
    void an_unknown_album_is_not_known() {
        assertThat(source.findAlbum("Dervish", "No Such Album").block()).isNull();
        assertThat(source.findAlbum("Nobody", "Anything").block()).isNull();
        assertThat(source.findAlbum(" ", "Anything").block()).isNull();
        assertThat(source.findAlbum("Dervish", null).block()).isNull();
    }

    @Test
    void two_albums_for_the_same_artist_and_title_are_not_known() {
        assertThat(source.findAlbum("Twin", "Same").block()).isNull();
        assertThat(requests).noneMatch(request -> request.startsWith("/album/"));
    }

    @Test
    void an_album_page_that_is_gone_is_not_known() {
        assertThat(source.findAlbum("Gone", "Missing").block()).isNull();
    }

    @Test
    void a_page_in_an_unrecognised_layout_is_not_known() {
        assertThat(source.findAlbum("Odd", "Layout").block()).isNull();
        assertThat(source.findAlbum("Garbled", "Anything").block()).isNull();
    }

    @Test
    void a_server_error_fails_the_lookup() {
        assertThatThrownBy(() -> source.findAlbum("Broken", "Anything").block()).hasMessageContaining("503");
        assertThatThrownBy(() -> source.findArtist("Broken").block()).hasMessageContaining("503");
    }

    @Test
    void a_slow_server_fails_the_lookup() {
        assertThatThrownBy(() -> source.findAlbum("Slow", "Anything").block()).hasRootCauseInstanceOf(java.util.concurrent.TimeoutException.class);
    }

    @Test
    void a_band_has_the_musicians_of_its_most_recent_album() {
        var finding = source.findArtist("Dervish").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.members()).containsExactly("Cathy Jordan", "Tom Morrow", "Shane Mitchell", "Liam Kelly",
                "Séamus O'Dowd", "Michael Holmes", "Brian McDonagh");
        assertThat(requests).noneMatch(request -> request.startsWith("/album/"));
    }

    @Test
    void a_single_musician_is_not_a_band_and_gives_no_kind() {
        assertThat(source.findArtist("Solo").block()).isNull();
        assertThat(source.findArtist("Nobody").block()).isNull();
        assertThat(source.findArtist("Garbled").block()).isNull();
        assertThat(source.findArtist(" ").block()).isNull();
    }

    @Test
    void the_tunes_of_a_track_are_matched_by_title_and_dance_type_in_set_order() {
        var tunes = source.findTunes("Dervish", "At the End of the Day", 1).collectList().block();

        // Place 1 lists Roscommon Reel, Eddie Duffy's Favourite (two matches, skipped) and Touching Cloth (a mode without a key)
        assertThat(tunes).containsExactly(new TuneFinding(1, null, null, "Edorian"), new TuneFinding(4, null, null, null));
    }

    @Test
    void a_tune_with_several_matches_is_skipped_alone() {
        var ids = source.findTunes("Dervish", "At the End of the Day", 1).map(TuneFinding::sourceId).collectList().block();

        assertThat(ids).containsExactly(1, 4);
    }

    @Test
    void a_tune_with_no_match_or_no_dance_type_is_skipped() {
        // Track 2 is an Air: no Dance type, so thesession.org is not even asked
        assertThat(source.findTunes("Dervish", "At the End of the Day", 2).collectList().block()).isEmpty();
        assertThat(requests).doesNotContain("tunes:Ar Éirinn ní Neosfainn Cé Hí");
    }

    @Test
    void a_failing_tune_lookup_skips_that_tune_only() {
        // Track 3: a mazurka, then Youghal Quay (thesession.org answers 503), then Jim Coleman's and Controversial Reel
        var ids = source.findTunes("Dervish", "At the End of the Day", 3).map(TuneFinding::sourceId).collectList().block();

        assertThat(ids).containsExactly(10, 11);
    }

    @Test
    void the_tune_page_is_read_only_for_a_matched_tune() {
        source.findTunes("Dervish", "At the End of the Day", 1).collectList().block();

        assertThat(requests).contains("/tune/1701/", "/tune/918/").doesNotContain("/tune/3567/");
    }

    @Test
    void a_place_that_does_not_exist_or_an_unknown_album_has_no_tunes() {
        assertThat(source.findTunes("Dervish", "At the End of the Day", 0).collectList().block()).isEmpty();
        assertThat(source.findTunes("Dervish", "At the End of the Day", 99).collectList().block()).isEmpty();
        assertThat(source.findTunes("Dervish", "No Such Album", 1).collectList().block()).isEmpty();
        assertThat(source.findTunes("Odd", "Layout", 1).collectList().block()).isEmpty();
    }

    @Test
    void the_track_list_has_the_tracks_of_the_album_page_titled_by_their_tunes() {
        var tracks = source.findTrackList("Dervish", "At the End of the Day").collectList().block();

        assertThat(tracks).hasSize(IrishtuneAlbumPage.parse(albumPage()).orElseThrow().tracks().size());
        assertThat(tracks.get(0)).isEqualTo(new TrackFinding(1, "Roscommon Reel / Eddie Duffy's Favourite / Touching Cloth", List.of(
                new TrackFinding.Tune("Roscommon Reel", DanceType.REEL, null),
                new TrackFinding.Tune("Eddie Duffy's Favourite", DanceType.REEL, null),
                new TrackFinding.Tune("Touching Cloth", DanceType.REEL, null))));
        // An air has no Dance type but is still a Tune of its track
        assertThat(tracks.get(1).tunes()).containsExactly(new TrackFinding.Tune("Ar Éirinn ní Neosfainn Cé Hí", null, null));
        assertThat(tracks).extracting(TrackFinding::position).isSorted().startsWith(1, 2, 3);
        // The tunes are not matched to thesession.org for a list: only the search and the album page are asked
        assertThat(requests).noneMatch(request -> request.startsWith("tunes:") || request.startsWith("/tune/"));
        assertThat(userAgents).containsOnly(WikipediaSource.USER_AGENT);
    }

    @Test
    void a_multi_disc_album_numbers_its_tracks_on_across_the_discs() {
        var tracks = source.findTrackList("Dervish", "Live in Palma").collectList().block();

        assertThat(tracks).isNotEmpty();
        assertThat(tracks.get(0).position()).isEqualTo(1);
        assertThat(tracks).extracting(TrackFinding::position).isSorted().doesNotHaveDuplicates();
    }

    @Test
    void no_match_several_matches_or_an_unrecognised_page_have_no_track_list() {
        assertThat(source.findTrackList("Dervish", "No Such Album").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Twin", "Same").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Gone", "Missing").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Odd", "Layout").collectList().block()).isEmpty();
        assertThat(source.findTrackList("Garbled", "Anything").collectList().block()).isEmpty();
        assertThat(source.findTrackList(" ", "Anything").collectList().block()).isEmpty();
    }

    @Test
    void a_failing_search_fails_the_track_list() {
        assertThatThrownBy(() -> source.findTrackList("Broken", "Anything").collectList().block()).hasMessageContaining("503");
    }

    @Test
    void the_instruments_printed_beside_the_musicians_of_the_album_are_given_by_name() {
        var instruments = source.findInstruments("Dervish", "At the End of the Day").block();

        assertThat(instruments).containsEntry("Cathy Jordan", List.of("vocals", "bodhrán", "bones"))
                .containsEntry("Liam Kelly", List.of("flute", "whistle", "vocals"));
    }

    @Test
    void an_unknown_album_or_a_page_with_no_instruments_has_none() {
        assertThat(source.findInstruments("Dervish", "No Such Album").block()).isNull();
        assertThat(source.findInstruments("Odd", "Layout").block()).isNull();
        assertThat(source.findInstruments("Gone", "Missing").block()).isNull();
        assertThat(source.findInstruments(null, "Anything").block()).isNull();
    }

    @Test
    void the_usual_key_of_a_tune_comes_from_the_tune_search() {
        assertThat(source.findKey("Cooley's", DanceType.REEL).block()).isEqualTo("Edorian");
        assertThat(source.findKey("Cooley's", DanceType.HORNPIPE).block()).isNull();
        assertThat(requests).first().isEqualTo("/search.php?filtersopen=0&lookfor=words&term=Cooley%27s&type=any");
        assertThat(userAgents).containsOnly(WikipediaSource.USER_AGENT);
    }

    @Test
    void a_tune_search_with_no_single_match_or_another_layout_gives_no_key() {
        assertThat(source.findKey("Nothing Known", DanceType.REEL).block()).isNull();
        assertThat(source.findKey("Odd", DanceType.REEL).block()).isNull();
        assertThat(source.findKey("Cooley's", null).block()).isNull();
        assertThat(source.findKey(" ", DanceType.REEL).block()).isNull();
        assertThatThrownBy(() -> source.findKey("Broken", DanceType.REEL).block()).hasMessageContaining("503");
    }

    private static String albumPage() {
        try {
            return fixture("irishtune/album-drv3.html");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
