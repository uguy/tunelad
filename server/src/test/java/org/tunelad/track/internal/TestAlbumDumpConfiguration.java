package org.tunelad.track.internal;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import reactor.core.publisher.Flux;

import java.util.concurrent.atomic.AtomicReference;

@TestConfiguration(proxyBeanMethods = false)
public class TestAlbumDumpConfiguration {

    @Bean
    @Primary
    TestAlbumDump testAlbumDump() {
        return new TestAlbumDump();
    }

    public static final class TestAlbumDump implements AlbumDump {

        private final AtomicReference<Flux<RecordingRow>> rows = new AtomicReference<>(Flux.empty());

        @Override
        public Flux<RecordingRow> recordings() {
            return Flux.defer(rows::get);
        }

        public void set(Flux<RecordingRow> recordings) {
            rows.set(recordings);
        }
    }
}
