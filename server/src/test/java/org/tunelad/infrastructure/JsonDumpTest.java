package org.tunelad.infrastructure;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class JsonDumpTest {

	record Row(String tuneId, String abc) {}

	static final HttpServer SERVER = serve();

	static HttpServer serve() {
		try {
			var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
			// served as text/plain, like raw.githubusercontent.com does
			server.createContext("/rows.json", exchange -> {
				var bytes = """
						[{"tune_id":"27","abc":"A\\r\\nB","date":"2001"},
						{"tune_id":"","abc":"C","unknown":{"x":1}}]
						""".getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
				exchange.sendResponseHeaders(200, bytes.length);
				exchange.getResponseBody().write(bytes);
				exchange.close();
			});
			server.start();
			return server;
		} catch (java.io.IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@AfterAll
	static void stop() {
		SERVER.stop(0);
	}

	@Test
	void streams_the_elements_of_an_array_served_as_text_plain() {
		var rows = new JsonDump("http://localhost:" + SERVER.getAddress().getPort()).rows("rows.json", Row.class).collectList().block();

		assertThat(rows).containsExactly(new Row("27", "A\r\nB"), new Row("", "C"));
	}
}
