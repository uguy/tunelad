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

/**
 * The MusicBrainz source against local servers answering like the web service and the Cover Art Archive, with responses
 * shaped like the real ones. The gate has a short spacing here; its own test checks the second.
 */
class MusicBrainzSourceTest {

    HttpServer server;
    MusicBrainzSource source;
    final List<String> requests = new CopyOnWriteArrayList<>();
    final List<String> userAgents = new CopyOnWriteArrayList<>();
    final List<String> coverRequests = new CopyOnWriteArrayList<>();
    final List<String> coverAgents = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/ws/2/", this::api);
        server.createContext("/release-group/", this::cover);
        server.start();
        var url = "http://localhost:" + server.getAddress().getPort();
        source = new MusicBrainzSource(url, url, Duration.ofSeconds(1), "https://example.org/contact", "1.2.3", new MusicBrainzGate(Duration.ofMillis(5)));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static String value(String query, String name) {
        for (var pair : query.split("&")) {
            var kv = pair.split("=", 2);
            if (kv[0].equals(name)) {
                return kv.length > 1 ? kv[1] : "";
            }
        }
        return "";
    }

    private void api(HttpExchange exchange) throws IOException {
        var path = exchange.getRequestURI().getRawPath();
        var query = exchange.getRequestURI().getRawQuery() == null ? "" : exchange.getRequestURI().getRawQuery();
        requests.add(path + "?" + query);
        userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        var search = URLDecoder.decode(value(query, "query"), StandardCharsets.UTF_8);
        switch (path) {
            case "/ws/2/artist" -> {
                if (search.contains("Slow")) {
                    sleep(3000);
                }
                switch (search) {
                    case "artist:\"Altan\"", "artist:\"Altán\"" -> reply(exchange, 200, "musicbrainz/artist-search-altan.json");
                    case "artist:\"Dervish\"" -> reply(exchange, 200, "musicbrainz/artist-search-dervish.json");
                    case "artist:\"Michael McGoldrick\"" -> reply(exchange, 200, "musicbrainz/artist-search-michael.json");
                    case "artist:\"Lookalike\"" -> reply(exchange, 200, "musicbrainz/artist-search-lookalike.json");
                    case "artist:\"Weakmatch\"" -> reply(exchange, 200, "musicbrainz/artist-search-weak.json");
                    case "artist:\"Bare\"" -> reply(exchange, 200, "musicbrainz/artist-search-bare.json");
                    case "artist:\"Throttled\"" -> reply(exchange, 503, null);
                    case "artist:\"Slow\"" -> reply(exchange, 200, "musicbrainz/artist-search-altan.json");
                    default -> reply(exchange, 200, null);
                }
            }
            case "/ws/2/artist/a1" -> reply(exchange, 200, "musicbrainz/artist-altan.json");
            case "/ws/2/artist/p1" -> reply(exchange, 200, "musicbrainz/artist-michael.json");
            case "/ws/2/artist/l1" -> reply(exchange, 200, "musicbrainz/artist-lookalike.json");
            case "/ws/2/artist/n1" -> reply(exchange, 200, "musicbrainz/artist-bare.json");
            case "/ws/2/release-group" -> {
                switch (search) {
                    case "releasegroup:\"Arc\" AND artist:\"Altan\"" -> reply(exchange, 200, "musicbrainz/rg-search-arc.json");
                    case "releasegroup:\"Twice\" AND artist:\"Altan\"" -> reply(exchange, 200, "musicbrainz/rg-search-twice.json");
                    case "releasegroup:\"No Cover\" AND artist:\"Altan\"" -> reply(exchange, 200, "musicbrainz/rg-search-nocover.json");
                    case "releasegroup:\"Throttled\" AND artist:\"Altan\"" -> reply(exchange, 503, null);
                    default -> reply(exchange, 200, null);
                }
            }
            case "/ws/2/release-group/g1" -> reply(exchange, 200, "musicbrainz/rg-g1.json");
            case "/ws/2/release-group/g4" -> reply(exchange, 200, "musicbrainz/rg-g4.json");
            case "/ws/2/release/r-early" -> reply(exchange, 200, "musicbrainz/release-early.json");
            case "/ws/2/release/r-nc" -> reply(exchange, 200, "musicbrainz/release-nc.json");
            default -> reply(exchange, 404, null);
        }
    }

    private void cover(HttpExchange exchange) throws IOException {
        coverRequests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath());
        coverAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
        if (exchange.getRequestURI().getRawPath().equals("/release-group/g1/front")) {
            exchange.getResponseHeaders().add("Location", "https://archive.example/image.jpg");
            exchange.sendResponseHeaders(307, -1);
        } else {
            exchange.sendResponseHeaders(404, -1);
        }
        exchange.close();
    }

    /** Answers with the fixture, or an empty result list when there is none (status 200) or an empty body (an error). */
    private static void reply(HttpExchange exchange, int status, String fixture) throws IOException {
        var body = fixture != null ? fixture(fixture) : status == 200 ? "{\"count\":0,\"offset\":0,\"artists\":[],\"release-groups\":[]}" : "{\"error\":\"x\"}";
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String fixture(String name) throws IOException {
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void is_the_musicbrainz_source() {
        assertThat(source.id()).isEqualTo("musicbrainz");
    }

    // MusicBrainz gives an Artist's details

    @Test
    void a_group_has_its_details_and_its_members() {
        var finding = source.findArtist("Altan").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.BAND);
        assertThat(finding.origin()).isEqualTo("Donegal");
        assertThat(finding.activeSince()).isEqualTo(1987);
        assertThat(finding.website()).isEqualTo(URI.create("https://www.altan.ie/"));
        assertThat(finding.wikipediaTitle()).isEqualTo("Altan (band)");
        assertThat(finding.members()).containsExactly("Mairéad Ní Mhaonaigh", "Ciarán Tourish", "Dermot Byrne", "Ciarán Curran", "Mark Kelly");
        assertThat(finding.photo()).isNull();
    }

    @Test
    void members_have_the_years_of_their_membership() {
        var finding = source.findArtist("Altan").block();

        assertThat(finding.memberYears()).containsEntry("Dermot Byrne", new ArtistFinding.MemberYears(2003, 2008))
                .containsEntry("Mark Kelly", new ArtistFinding.MemberYears(1990, null))
                .containsEntry("Ciarán Tourish", new ArtistFinding.MemberYears(1987, null))
                // A member with no dates in MusicBrainz is a member without years
                .doesNotContainKey("Ciarán Curran");
    }

    @Test
    void a_person_has_the_instruments_of_their_bands_without_the_attributes_that_are_none() {
        var finding = source.findArtist("Michael McGoldrick").block();

        assertThat(finding.kind()).isEqualTo(ArtistKind.MUSICIAN);
        assertThat(finding.origin()).isEqualTo("Manchester");
        assertThat(finding.activeSince()).isEqualTo(1971);
        assertThat(finding.instruments()).containsExactly("flute", "uilleann pipes", "whistle");
        assertThat(finding.members()).isEmpty();
    }

    @Test
    void the_artist_is_searched_by_exact_name_then_looked_up_with_its_relationships_and_aliases() {
        source.findArtist("Altan").block();

        assertThat(requests).hasSize(2);
        assertThat(requests.get(0)).startsWith("/ws/2/artist?").contains("fmt=json");
        assertThat(URLDecoder.decode(requests.get(0), StandardCharsets.UTF_8)).contains("query=artist:\"Altan\"");
        assertThat(requests.get(1)).isEqualTo("/ws/2/artist/a1?inc=url-rels+artist-rels+aliases&fmt=json");
    }

    @Test
    void a_name_may_be_matched_by_an_alias_of_the_result() {
        assertThat(source.findArtist("Altán").block()).isNotNull();
    }

    @Test
    void several_matches_count_as_unknown() {
        assertThat(source.findArtist("Dervish").block()).isNull();
        // No lookup is made for a guess
        assertThat(requests).hasSize(1);
    }

    @Test
    void a_result_below_the_score_threshold_or_not_of_that_name_is_unknown() {
        assertThat(source.findArtist("Weakmatch").block()).isNull();
        assertThat(source.findArtist("Altan Urag").block()).isNull();
        assertThat(source.findArtist("Nobody").block()).isNull();
        assertThat(source.findArtist(" ").block()).isNull();
    }

    @Test
    void a_page_that_is_not_about_the_artist_is_unknown() {
        assertThat(source.findArtist("Lookalike").block()).isNull();
    }

    @Test
    void an_artist_with_no_detail_is_unknown() {
        assertThat(source.findArtist("Bare").block()).isNull();
    }

    @Test
    void annotations_are_not_read_into_the_finding() {
        assertThat(source.findArtist("Altan").block().toString()).doesNotContain("annotation", "CC BY-NC-SA");
    }

    // MusicBrainz gives an Album's details

    @Test
    void an_album_has_the_date_of_its_earliest_release_and_the_front_cover_of_its_release_group() {
        var finding = source.findAlbum("Altan", "Arc").block();

        assertThat(finding.releaseDate()).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(finding.cover()).isEqualTo(URI.create(coverUrl() + "/release-group/g1/front"));
    }

    @Test
    void an_album_costs_three_requests_and_one_cover_check_and_its_track_list_costs_none_more() {
        source.findAlbum("Altan", "Arc").block();
        source.findTrackList("Altan", "Arc").collectList().block();

        assertThat(requests).hasSize(3);
        assertThat(requests.get(0)).startsWith("/ws/2/release-group?").contains("fmt=json");
        assertThat(requests.get(1)).isEqualTo("/ws/2/release-group/g1?inc=releases&fmt=json");
        assertThat(requests.get(2)).isEqualTo("/ws/2/release/r-early?inc=recordings&fmt=json");
        assertThat(coverRequests).containsExactly("HEAD /release-group/g1/front");
    }

    @Test
    void the_track_list_numbers_the_tracks_of_all_the_media_in_order() {
        var tracks = source.findTrackList("Altan", "Arc").collectList().block();

        assertThat(tracks).containsExactly(TrackFinding.titled(1, "Cooley's / The Kesh"), TrackFinding.titled(2, "An Chéad Mháirt"),
                TrackFinding.titled(3, "Five and Drive"));
    }

    @Test
    void an_album_whose_release_group_has_no_cover_has_a_date_alone() {
        var finding = source.findAlbum("Altan", "No Cover").block();

        assertThat(finding.releaseDate()).isEqualTo(LocalDate.of(2004, 1, 1));
        assertThat(finding.cover()).isNull();
    }

    @Test
    void the_artist_credit_and_the_title_must_match_and_one_release_group_only() {
        assertThat(source.findAlbum("Altan", "Twice").block()).isNull();
        assertThat(source.findAlbum("Planxty", "Arc").block()).isNull();
        assertThat(source.findAlbum("Altan", "Nothing").block()).isNull();
        assertThat(source.findTrackList("Altan", "Nothing").collectList().block()).isEmpty();
        assertThat(source.findAlbum(null, "Arc").block()).isNull();
        assertThat(source.findAlbum("Altan", " ").block()).isNull();
    }

    // MusicBrainz is a Source...

    @Test
    void a_tune_is_never_asked() {
        assertThat(source.findTunes("Altan", "Arc", 1).collectList().block()).isEmpty();
        assertThat(source.findKey("Cooley's", DanceType.REEL).block()).isNull();
        assertThat(requests).isEmpty();
    }

    @Test
    void a_throttled_answer_fails_so_that_the_source_is_skipped_and_is_not_retried() {
        assertThatThrownBy(() -> source.findArtist("Throttled").block()).hasMessageContaining("503");
        assertThatThrownBy(() -> source.findAlbum("Altan", "Throttled").block()).hasMessageContaining("503");

        assertThat(requests).hasSize(2);
    }

    @Test
    void a_slow_answer_fails_so_that_the_source_is_skipped() {
        assertThatThrownBy(() -> source.findArtist("Slow").block()).hasRootCauseInstanceOf(java.util.concurrent.TimeoutException.class);
    }

    @Test
    void an_unreachable_server_fails_so_that_the_source_is_skipped() {
        var port = server.getAddress().getPort();
        server.stop(0);
        var unreachable = new MusicBrainzSource("http://localhost:" + port, "http://localhost:" + port, Duration.ofSeconds(1),
                "https://example.org/contact", "1.2.3", new MusicBrainzGate(Duration.ofMillis(5)));

        assertThatThrownBy(() -> unreachable.findArtist("Altan").block()).isNotNull();
    }

    // MusicBrainz is asked politely

    @Test
    void requests_carry_the_application_name_its_version_and_the_configured_contact() {
        source.findArtist("Altan").block();
        source.findAlbum("Altan", "Arc").block();

        assertThat(userAgents).isNotEmpty().allSatisfy(agent -> assertThat(agent).isEqualTo("TuneLad/1.2.3 ( https://example.org/contact )"));
        assertThat(coverAgents).isNotEmpty().allSatisfy(agent -> assertThat(agent).isEqualTo("TuneLad/1.2.3 ( https://example.org/contact )"));
    }

    @Test
    void a_phrase_is_quoted_with_the_quote_and_the_backslash_escaped() {
        assertThat(MusicBrainzSource.quoted("Say \"Hi\" \\ there")).isEqualTo("\"Say \\\"Hi\\\" \\\\ there\"");
    }

    @Test
    void dates_may_be_a_year_or_a_month_and_are_otherwise_unknown() {
        assertThat(MusicBrainzSource.date("1999-05-01")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(MusicBrainzSource.date("1999-05")).isEqualTo(LocalDate.of(1999, 5, 1));
        assertThat(MusicBrainzSource.date("1999")).isEqualTo(LocalDate.of(1999, 1, 1));
        assertThat(MusicBrainzSource.date("1999-13-01")).isNull();
        assertThat(MusicBrainzSource.date("May 1999")).isNull();
        assertThat(MusicBrainzSource.date("")).isNull();
        assertThat(MusicBrainzSource.date(null)).isNull();
    }

    private String coverUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }
}
