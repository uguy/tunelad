package org.tunelad.live.internal;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.tunelad.AbstractApiTest;
import org.tunelad.RedisContainerDefinition;
import org.tunelad.track.TrackDTO;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

/**
 * Live updates are best effort: with Valkey unreachable the application starts and works, and live events flow again,
 * without a restart, once Valkey is there, and again after it is stopped and started once more. Valkey is started by
 * the test, on a port that nothing listens on at first and that stays the same across restarts.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "tunelad.test.valkey-container=false")
@TestPropertySource(properties = "tunelad.test.stub.ffmpeg=false")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LiveResilienceTest extends AbstractApiTest {

    private static final int VALKEY_PORT = freePort();
    private static GenericContainer<?> valkey;

    @DynamicPropertySource
    static void valkeyNobodyListensOn(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", () -> "localhost");
        registry.add("spring.data.redis.port", () -> VALKEY_PORT);
    }

    @Autowired LiveBus bus;

    @Test
    @Order(1)
    void the_application_starts_and_publishing_returns_while_valkey_is_down() {
        assertThatCode(() -> bus.publish(LiveSubjects.library("track.indexed"), "{\"type\":\"track.indexed\",\"id\":\"1\"}"))
                .doesNotThrowAnyException();
    }

    @Test
    @Order(2)
    void an_upload_still_succeeds_and_the_track_is_searchable_while_valkey_is_down() {
        var id = uploadOk("Rainfall", "Rain on tin", KNEES_UP_MP3).id();

        await().atMost(Duration.ofSeconds(15)).until(() -> searchTitles("rain").contains("Rainfall"));
        assertThat(id).isNotBlank();
    }

    @Test
    @Order(3)
    void live_events_flow_again_once_valkey_is_back() {
        valkey = new GenericContainer<>(RedisContainerDefinition.IMAGE)
                .withExposedPorts(RedisContainerDefinition.PORT)
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));
        valkey.setPortBindings(List.of(VALKEY_PORT + ":" + RedisContainerDefinition.PORT));
        valkey.start();
        var stream = LiveStream.open(client, null);

        // The listener subscribes again by itself, within a few seconds; events published meanwhile are dropped, so keep trying
        probeUntilReceived(stream, "probe");

        // And the real path works too
        var id = uploadOk("Downpour", "Rain on tin, louder", MOSSY_BANKS_MP3).id();
        await().atMost(Duration.ofSeconds(20)).until(() ->
                stream.dataOf("waveform.computed").stream().anyMatch(data -> data.contains(id)));
        stream.close();
    }

    @Test
    @Order(4)
    void live_events_flow_again_after_valkey_is_stopped_and_started() {
        var stream = LiveStream.open(client, null);
        probeUntilReceived(stream, "before");

        valkey.stop();
        valkey.start();

        probeUntilReceived(stream, "after");
        stream.close();
    }

    private void probeUntilReceived(LiveStream stream, String id) {
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).until(() -> {
            bus.publish(LiveSubjects.library("track.indexed"), "{\"type\":\"track.indexed\",\"id\":\"" + id + "\"}");
            return stream.dataOf("track.indexed").stream().anyMatch(data -> data.contains(id));
        });
    }

    @AfterAll
    static void stopValkey() {
        if (valkey != null) {
            valkey.stop();
        }
    }

    private List<String> searchTitles(String query) {
        return client.get().uri("/api/tracks/search?q={q}", query).exchange()
                .expectStatus().isOk()
                .expectBody(org.tunelad.track.TrackPage.class).returnResult().getResponseBody().items().stream().map(TrackDTO::title).toList();
    }

    private static int freePort() {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
