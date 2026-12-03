package org.tunelad.tune;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.tune.command.FillTune;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The FillTune command of enrichment: the tune spec's requirement "Found composer and Reference transcription fill gaps". */
class FillTuneIT extends AbstractApiTest {

    private static final String ABC = "X:1\nT:The Kesh\nM:6/8\nL:1/8\nK:G\nGAB|";

    @Autowired
    TuneCatalog tunes;

    private TuneDTO create(Map<String, ?> body) {
        return client.post().uri("/api/tunes").headers(h -> h.setBearerAuth(UPLOADER_TOKEN)).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body).exchange().expectStatus().isCreated().expectBody(TuneDTO.class).returnResult().getResponseBody();
    }

    private TuneDTO get(String id) {
        return client.get().uri("/api/tunes/{id}", id).exchange().expectStatus().isOk()
                .expectBody(TuneDTO.class).returnResult().getResponseBody();
    }

    @Test
    void fills_missing_reference_fields() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig"));

        var filled = tunes.execute(new FillTune(tune.id(), "Trad.", ABC, "Edorian")).block();

        assertThat(filled.author()).isEqualTo("Trad.");
        assertThat(filled.abc()).isEqualTo(ABC);
        assertThat(filled.key()).isEqualTo("Edorian");
        assertThat(get(tune.id()).author()).isEqualTo("Trad.");
        assertThat(get(tune.id()).key()).isEqualTo("Edorian");
    }

    @Test
    void keeps_declared_values_and_ignores_empty_or_unknown_findings() {
        var originalAbc = "X:1\nK:D\nD|";
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig", "author", "Alice",
                "abc", originalAbc, "key", "Gmajor"));

        var result = tunes.execute(new FillTune(tune.id(), "Someone Else", ABC, "Edorian")).block();

        assertThat(result.key()).isEqualTo("Gmajor");
        assertThat(result.author()).isEqualTo("Alice");
        assertThat(result.abc()).isEqualTo(originalAbc);

        var unchanged = tunes.execute(new FillTune(tune.id(), " ", " ", " ")).block();
        assertThat(unchanged).isEqualTo(result);
        assertThat(tunes.execute(new FillTune("nope", "Trad.", ABC)).blockOptional()).isEmpty();
    }
}
