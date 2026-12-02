package org.tunelad.tune;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.tunelad.tune.internal.TuneSource;
import reactor.core.publisher.Mono;

import java.util.List;

@TestConfiguration(proxyBeanMethods = false)
public class TuneSourceStubConfiguration {

    /** thesession.org knows tune 27, Cooley's, and fails for 500. */
    @Bean
    @Primary
    TuneSource tuneSource() {
        return id -> switch (id) {
            case 27 -> Mono.just(new TuneSource.SourceTune(27, "Cooley's", List.of("Cooley's Reel"), null, DanceType.REEL, "Edorian",
                    "X:1\nT:Cooley's\nM:4/4\nL:1/8\nK:Edor\nEBBA B2 EB|"));
            case 500 -> Mono.error(new TuneSource.SourceUnavailableException("down", null));
            default -> Mono.empty();
        };
    }
}
