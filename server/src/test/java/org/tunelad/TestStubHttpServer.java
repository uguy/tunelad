package org.tunelad;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** One local stand-in for the external services used by API integration tests. */
public final class TestStubHttpServer {

    public static final int PORT = 18087;
    private static final byte[] WIKIPEDIA_IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3, 4};
    private static final byte[] IRISHTUNE_IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 5, 6, 7, 8};
    private static final String TUNES = """
            [
            {"tune_id":"27","setting_id":"1","name":"Cooley's","type":"reel","meter":"4/4","mode":"Edorian","abc":"EBBA B2 EB|\\r\\nB2 AB dBAG|","date":"2001","username":"someone","composer":"Unknown"},
            {"tune_id":"27","setting_id":"2","name":"Cooley's","type":"reel","meter":"4/4","mode":"Gmajor","abc":"SECOND SETTING","date":"2002","username":"other","composer":""},
            {"tune_id":"28","setting_id":"3","name":"Odd One","type":"foxtrot","meter":"4/4","mode":"Gmajor","abc":"abc","date":"2002","username":"other","composer":""},
            {"tune_id":"29","setting_id":"4","name":"The Kesh","type":"jig","meter":"6/8","mode":"Gmajor","abc":"GAB c2A|","date":"2003","username":"other","composer":""}
            ]
            """;
    private static final String ALIASES = "[{\"tune_id\":\"27\",\"alias\":\"Cooley's Reel\",\"name\":\"Cooley's\"}]";
    private static final TestStubHttpServer INSTANCE = new TestStubHttpServer();

    private final IdentificationSidecar sidecar = new IdentificationSidecar();
    private volatile boolean tuneDumpDown;
    private volatile String tuneDump = TUNES;
    private volatile String aliasesDump = ALIASES;
    private volatile boolean wikipediaEnabled;
    private volatile boolean irishtuneEnabled;

    private TestStubHttpServer() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            server.createContext("/identify", this::identify);
            server.createContext("/tunes.json", exchange -> dump(exchange, tuneDump));
            server.createContext("/aliases.json", exchange -> dump(exchange, aliasesDump));
            server.createContext("/w/api.php", this::wikipedia);
            server.createContext("/cover.jpg", this::cover);
            server.createContext("/album-search.php", this::irishtuneSearch);
            server.createContext("/album/Drv+3/", this::irishtuneAlbum);
            server.createContext("/recordings/search", exchange -> reply(exchange, 200, "application/json", "{\"recordings\":[]}"));
            server.createContext("/tunes/search", exchange -> reply(exchange, 200, "application/json", "{\"tunes\":[]}"));
            server.start();
        } catch (IOException e) {
            throw new IllegalStateException("Could not start shared API-test stub server on port " + PORT, e);
        }
    }

    public static TestStubHttpServer instance() {
        return INSTANCE;
    }

    public IdentificationSidecar sidecar() {
        return sidecar;
    }

    public void reset() {
        sidecar.reset();
        tuneDumpDown = false;
        tuneDump = TUNES;
        aliasesDump = ALIASES;
        wikipediaEnabled = false;
        irishtuneEnabled = false;
    }

    public void tuneDumpDown(boolean down) {
        tuneDumpDown = down;
    }

    public void enableWikipedia() {
        wikipediaEnabled = true;
    }

    public void enableIrishtune() {
        irishtuneEnabled = true;
    }

    private void identify(HttpExchange exchange) throws IOException {
        var audio = exchange.getRequestBody().readAllBytes();
        var query = exchange.getRequestURI().getRawQuery();
        sidecar.tunesAsked.add(query == null ? IdentificationSidecar.ANY
                : URLDecoder.decode(query.substring(query.indexOf('=') + 1), StandardCharsets.UTF_8));
        sidecar.audioBytes.add(audio.length);
        sidecar.calls.incrementAndGet();
        try {
            Thread.sleep(sidecar.delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        reply(exchange, sidecar.status, "application/json", sidecar.body);
    }

    private void dump(HttpExchange exchange, String body) throws IOException {
        if (tuneDumpDown) {
            reply(exchange, 503, "application/json", "");
        } else {
            reply(exchange, 200, "application/json", body);
        }
    }

    private void wikipedia(HttpExchange exchange) throws IOException {
        if (!wikipediaEnabled) {
            reply(exchange, 200, "application/json", "{\"query\":{\"search\":[]}}");
            return;
        }
        var query = URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8).toLowerCase();
        if (query.contains("list=search")) {
            reply(exchange, 200, "application/json", query.contains("album")
                    ? "{\"query\":{\"search\":[{\"title\":\"Live in Palma\"}]}}"
                    : "{\"query\":{\"search\":[{\"title\":\"Dervish (band)\"}]}}");
        } else if (query.contains("action=parse")) {
            var fixture = query.contains("dervish") ? "dervish-lead.wikitext" : "album-palma.wikitext";
            reply(exchange, 200, "application/json", "{\"parse\":{\"wikitext\":" + json(read("wikipedia/" + fixture)) + "}}");
        } else {
            reply(exchange, 200, "application/json", "{\"query\":{\"pages\":[{\"imageinfo\":[{\"url\":\"http://127.0.0.1:"
                    + PORT + "/cover.jpg\"}]}]}}");
        }
    }

    private void cover(HttpExchange exchange) throws IOException {
        var bytes = irishtuneEnabled ? IRISHTUNE_IMAGE : WIKIPEDIA_IMAGE;
        exchange.getResponseHeaders().add("Content-Type", "image/jpeg");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private void irishtuneSearch(HttpExchange exchange) throws IOException {
        if (!irishtuneEnabled) {
            reply(exchange, 404, "text/html", "");
            return;
        }
        reply(exchange, 200, "text/html; charset=utf-8", read("irishtune/search-dervish.html"));
    }

    private void irishtuneAlbum(HttpExchange exchange) throws IOException {
        if (!irishtuneEnabled) {
            reply(exchange, 404, "text/html", "");
            return;
        }
        var html = read("irishtune/album-drv3.html").replace(
                "https://m.media-amazon.com/images/I/41M57Z1EQDL._SX1200_QL90_.jpg",
                "http://127.0.0.1:" + PORT + "/cover.jpg");
        reply(exchange, 200, "text/html; charset=utf-8", html);
    }

    private static String read(String name) throws IOException {
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static String json(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private static void reply(HttpExchange exchange, int status, String type, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    public static final class IdentificationSidecar {

        public static final String ANY = "<any>";
        public volatile int status = 200;
        public volatile String body = "[]";
        public volatile long delayMillis;
        public final List<String> tunesAsked = new CopyOnWriteArrayList<>();
        public final List<Integer> audioBytes = new CopyOnWriteArrayList<>();
        public final AtomicInteger calls = new AtomicInteger();

        public void reset() {
            status = 200;
            body = "[]";
            delayMillis = 0;
            tunesAsked.clear();
            audioBytes.clear();
            calls.set(0);
        }

        public void hears(String json) {
            body = json;
        }
    }
}
