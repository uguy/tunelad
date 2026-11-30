package org.tunelad.infrastructure;

import org.springframework.http.codec.json.JacksonJsonDecoder;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON files of a data dump (adactio/TheSession-data on GitHub): each a top-level array of flat objects, streamed
 * element by element when an import runs; nothing is stored. Field names are read in snake_case, unknown fields ignored.
 */
public final class JsonDump {

	/** The GitHub raw base of adactio/TheSession-data's JSON files. */
	public static final String DEFAULT_URL = "https://raw.githubusercontent.com/adactio/TheSession-data/main/json";

	private final WebClient client;

	public JsonDump(String url) {
		var mapper = JsonMapper.builder()
				.propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
				.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
				.build();
		// GitHub serves .json files as text/plain, so the decoder must accept any content type
		var decoder = new JacksonJsonDecoder(mapper, MimeTypeUtils.ALL);
		this.client = WebClient.builder().baseUrl(url).codecs(codecs -> codecs.defaultCodecs().jacksonJsonDecoder(decoder)).build();
	}

	/** The elements of the file's array, decoded one by one as {@code type}. */
	public <T> Flux<T> rows(String file, Class<T> type) {
		return client.get().uri("/{file}", file).retrieve().bodyToFlux(type);
	}
}
