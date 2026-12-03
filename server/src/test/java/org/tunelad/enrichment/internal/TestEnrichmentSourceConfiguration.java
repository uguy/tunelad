package org.tunelad.enrichment.internal;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.tunelad.track.ArtistKind;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@TestConfiguration(proxyBeanMethods = false)
public class TestEnrichmentSourceConfiguration {

    @Bean
    @Primary
    TestEnrichmentSource testEnrichmentSource() {
        return new TestEnrichmentSource();
    }

    public static final class TestEnrichmentSource implements EnrichmentSource {

        private volatile Mode mode = Mode.NONE;
        private volatile boolean unreachable;
        private final AtomicInteger externalAsked = new AtomicInteger();

        @Override
        public String id() {
            return "stub";
        }

        @Override
        public Mono<AlbumFinding> findAlbum(String artist, String title) {
            return Mono.defer(() -> {
                if (unreachable) {
                    return Mono.error(new IllegalStateException("unreachable"));
                }
                return mode == Mode.END_TO_END
                        ? Mono.just(new AlbumFinding(LocalDate.of(1999, 5, 1), null))
                        : Mono.empty();
            });
        }

        @Override
        public Mono<ArtistFinding> findArtist(String name) {
            return Mono.defer(() -> {
                if (unreachable) {
                    return Mono.error(new IllegalStateException("unreachable"));
                }
                if (mode == Mode.END_TO_END) {
                    return Mono.just(new ArtistFinding(ArtistKind.BAND, List.of("Cathy Jordan")));
                }
                if (mode == Mode.DECLARED_BANDS) {
                    externalAsked.incrementAndGet();
                    return Mono.just(new ArtistFinding(ArtistKind.BAND, List.of("External Member")));
                }
                return Mono.empty();
            });
        }

        @Override
        public Flux<TuneFinding> findTunes(String artist, String album, int position) {
            return mode == Mode.END_TO_END && !unreachable
                    ? Flux.just(new TuneFinding(27, "Someone Else", "X:1\nT:Cooley's\nK:Edor\nEBBA|"))
                    : Flux.empty();
        }

        public void enableEndToEnd() {
            mode = Mode.END_TO_END;
            unreachable = false;
        }

        public void enableDeclaredBands() {
            mode = Mode.DECLARED_BANDS;
        }

        public void unreachable(boolean value) {
            unreachable = value;
        }

        public int externalAsked() {
            return externalAsked.get();
        }

        public void reset() {
            mode = Mode.NONE;
            unreachable = false;
            externalAsked.set(0);
        }

        private enum Mode {
            NONE,
            END_TO_END,
            DECLARED_BANDS
        }
    }
}
