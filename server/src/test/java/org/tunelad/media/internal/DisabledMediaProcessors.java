package org.tunelad.media.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.buffer.DataBuffer;
import org.tunelad.media.AudioTags;
import org.tunelad.media.MediaTags;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Function;

/** Keeps API tests focused on their endpoint behaviour unless they opt into real media processing. */
@TestConfiguration(proxyBeanMethods = false)
public class DisabledMediaProcessors {

    private static final FfmpegProperties DISABLED_FFMPEG =
            new FfmpegProperties("disabled-for-api-tests", Duration.ofSeconds(1), Duration.ofSeconds(1));

    @Bean
    @Primary
    @ConditionalOnProperty(name = "tunelad.test.stub.ffmpeg", havingValue = "true")
    FfmpegPeakExtractor disabledPeakExtractor() {
        return new FfmpegPeakExtractor(DISABLED_FFMPEG) {
            @Override
            public Mono<double[]> peaks(Flux<DataBuffer> audio) {
                return Mono.error(unavailable());
            }
        };
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "tunelad.test.stub.ffmpeg", havingValue = "true")
    RenditionMaker disabledRenditionMaker() {
        return new RenditionMaker(DISABLED_FFMPEG) {
            @Override
            public <T> Mono<T> using(Flux<DataBuffer> audio, Function<Flux<DataBuffer>, Mono<T>> use) {
                return Mono.error(unavailable());
            }
        };
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "tunelad.test.stub.ffprobe", havingValue = "true")
    MediaTags emptyMediaTags() {
        return key -> Mono.just(AudioTags.NONE);
    }

    private static FfmpegUnavailableException unavailable() {
        return new FfmpegUnavailableException("disabled for non-media API tests",
                new IOException("media processing is stubbed for this API test"));
    }
}
