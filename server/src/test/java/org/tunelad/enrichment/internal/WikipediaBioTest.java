package org.tunelad.enrichment.internal;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** The short bio of the Wikipedia source ("An Artist has a short bio"): the extract of the linked article, else of a strictly searched one. */
class WikipediaBioTest {

    HttpServer server;
    WikipediaSource source;
    final List<String> requests = new CopyOnWriteArrayList<>();

    static final String LONG = "Dervish are an Irish folk band from Sligo that formed in 1989. ".repeat(10);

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
        var params = new HashMap<String, String>();
        Arrays.stream(query.split("&")).forEach(pair -> {
            var kv = pair.split("=", 2);
            params.put(kv[0], URLDecoder.decode(kv.length > 1 ? kv[1] : "", StandardCharsets.UTF_8));
        });
        if ("search".equals(params.get("list"))) {
            var title = params.get("srsearch").equalsIgnoreCase("dervish band musician") ? "Dervish (band)"
                    : params.get("srsearch").equalsIgnoreCase("dervish village band musician") ? "Dervish Village" : null;
            reply(exchange, "{\"query\":{\"search\":[" + (title == null ? "" : "{\"ns\":0,\"title\":\"" + title + "\"}") + "]}}");
        } else if ("parse".equals(params.get("action"))) {
            var page = params.get("page");
            var file = page.equals("Dervish (band)") ? "dervish-lead.wikitext" : "other-infobox.wikitext";
            reply(exchange, "{\"parse\":{\"title\":\"" + page + "\",\"wikitext\":\"" + wikitext(file) + "\"}}");
        } else {
            var title = params.get("titles");
            var extract = switch (title) {
                case "Dervish (band)" -> LONG;
                case "Short Band" -> "Short Band is a band.\n\nIt plays reels.";
                case "Mixed Up" -> "Mixed Up may refer to:";
                default -> null;
            };
            reply(exchange, extract == null
                    ? "{\"query\":{\"pages\":[{\"title\":\"" + title + "\",\"missing\":true}]}}"
                    : "{\"query\":{\"pages\":[{\"pageid\":1,\"title\":\"" + title + "\",\"extract\":\"" + extract.replace("\n", "\\n") + "\"}]}}");
        }
    }

    private static String wikitext(String name) throws IOException {
        return new ClassPathResource("wikipedia/" + name).getContentAsString(StandardCharsets.UTF_8)
                .replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private static void reply(HttpExchange exchange, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Test
    void the_article_a_source_linked_gives_its_extract_credited_to_the_article() {
        var bio = source.findBio("Dervish", "Dervish (band)").block();

        assertThat(bio.text()).isEqualTo(ArtistBios.shorten(LONG).orElseThrow());
        assertThat(bio.text().length()).isLessThanOrEqualTo(400);
        assertThat(bio.url().toString()).isEqualTo("https://en.wikipedia.org/wiki/Dervish_(band)");
        assertThat(requests).anyMatch(request -> request.contains("prop=extracts") && request.contains("explaintext=1") && request.contains("exintro=1"));
        assertThat(requests).noneMatch(request -> request.contains("list=search"));
    }

    @Test
    void a_strict_search_finds_the_article_when_none_was_linked() {
        var bio = source.findBio("Dervish", null).block();

        assertThat(bio).isNotNull();
        assertThat(bio.url().toString()).endsWith("/Dervish_(band)");
    }

    @Test
    void a_page_that_is_not_about_an_artist_gives_no_bio() {
        assertThat(source.findBio("Dervish Village", null).block()).isNull();
        assertThat(source.findBio("Nobody Known", null).block()).isNull();
    }

    @Test
    void a_missing_article_and_a_disambiguation_page_give_no_bio() {
        assertThat(source.findBio("Gone", "Gone").block()).isNull();
        assertThat(source.findBio("Mixed Up", "Mixed Up").block()).isNull();
    }

    @Test
    void a_short_extract_is_kept_in_one_paragraph() {
        assertThat(source.findBio("Short Band", "Short Band").block().text()).isEqualTo("Short Band is a band. It plays reels.");
    }
}
