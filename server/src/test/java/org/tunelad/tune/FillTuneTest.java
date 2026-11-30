package org.tunelad.tune;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.tunelad.AbstractApiTest;
import org.tunelad.tune.command.FillTune;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The FillTune command of enrichment: the tune spec's requirement "Found composer and Reference transcription fill gaps". */
class FillTuneTest extends AbstractApiTest {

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
    void empty_composer_filled() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig"));

        var filled = tunes.execute(new FillTune(tune.id(), "Trad.", ABC)).block();

        assertThat(filled.author()).isEqualTo("Trad.");
        assertThat(filled.abc()).isEqualTo(ABC);
        assertThat(get(tune.id()).author()).isEqualTo("Trad.");
    }

    @Test
    void declared_author_kept() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig", "author", "Alice", "abc", "X:1\nK:D\nD|"));

        var result = tunes.execute(new FillTune(tune.id(), "Someone Else", ABC)).block();

        assertThat(result.author()).isEqualTo("Alice");
        assertThat(result.abc()).isEqualTo("X:1\nK:D\nD|");
        assertThat(get(tune.id()).author()).isEqualTo("Alice");
    }

    @Test
    void only_the_empty_value_is_filled() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig", "author", "Alice"));

        tunes.execute(new FillTune(tune.id(), "Someone Else", ABC)).block();

        var stored = get(tune.id());
        assertThat(stored.author()).isEqualTo("Alice");
        assertThat(stored.abc()).isEqualTo(ABC);
    }

    @Test
    void unknown_values_change_nothing() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig"));

        assertThat(tunes.execute(new FillTune(tune.id(), " ", null)).block().author()).isNull();
        assertThat(tunes.execute(new FillTune("nope", "Trad.", ABC)).blockOptional()).isEmpty();
    }

    @Test
    void empty_usual_key_filled() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig"));

        var filled = tunes.execute(new FillTune(tune.id(), null, null, "Edorian")).block();

        assertThat(filled.key()).isEqualTo("Edorian");
        assertThat(get(tune.id()).key()).isEqualTo("Edorian");
    }

    @Test
    void declared_usual_key_kept() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig", "key", "Gmajor"));

        var result = tunes.execute(new FillTune(tune.id(), null, null, "Edorian")).block();

        assertThat(result.key()).isEqualTo("Gmajor");
        assertThat(get(tune.id()).key()).isEqualTo("Gmajor");
    }

    @Test
    void blank_usual_key_changes_nothing() {
        var tune = create(Map.of("name", "The Kesh", "danceType", "jig"));

        assertThat(tunes.execute(new FillTune(tune.id(), null, null, " ")).block().key()).isNull();
    }
}
