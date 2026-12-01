package org.tunelad.live.internal;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.ReactiveRedisConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.ReactiveRedisMessageListenerContainer;
import org.tunelad.AbstractApiTest;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Base for tests of live updates: the application on a random port, a Valkey of its own, and a way to follow the stream. */
abstract class AbstractLiveTest extends AbstractApiTest {

    @Autowired ReactiveStringRedisTemplate redis;
    @Autowired ReactiveRedisConnectionFactory redisConnections;

    private final List<LiveStream> streams = new ArrayList<>();

    /** A message as it travelled on Redis, taken out of its envelope. */
    protected record Published(String subject, String body) {
    }

    /** Publishes on Redis as another instance would. */
    protected void publishRaw(String subject, String body) {
        redis.convertAndSend(subject, body).block(Duration.ofSeconds(5));
    }

    /** Runs the action once a listener of the test is subscribed to the pattern, and returns the first message that matches. */
    protected Published messageOn(String pattern, Runnable action) {
        var listeners = new ReactiveRedisMessageListenerContainer(redisConnections);
        try {
            var message = listeners.receiveLater(PatternTopic.of(pattern))
                    .flatMapMany(messages -> {
                        action.run();
                        return messages;
                    })
                    .next()
                    .block(Duration.ofSeconds(10));
            return message == null ? null : new Published(message.getChannel(), bodyOf(message.getMessage()));
        } finally {
            listeners.destroy();
        }
    }

    /** The live event inside the envelope a message travels in. */
    private String bodyOf(String message) {
        return JsonMapper.shared().readTree(message).path("body").asString();
    }

    /** Opens the live stream, anonymously when the token is null; closed after the test. */
    protected LiveStream follow(String token) {
        var stream = LiveStream.open(client, token);
        streams.add(stream);
        return stream;
    }

    protected LiveStream follow(String uri, String token) {
        var stream = LiveStream.open(client, uri, token);
        streams.add(stream);
        return stream;
    }

    @AfterEach
    void closeLive() {
        streams.forEach(LiveStream::close);
        streams.clear();
    }
}
