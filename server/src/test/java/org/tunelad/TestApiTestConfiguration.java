package org.tunelad;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.tunelad.enrichment.internal.TestEnrichmentSourceConfiguration;
import org.tunelad.track.internal.TestAlbumDumpConfiguration;

@TestConfiguration(proxyBeanMethods = false)
@Import({TestEnrichmentSourceConfiguration.class, TestAlbumDumpConfiguration.class})
public class TestApiTestConfiguration {

    @Bean
    @Primary
    TestTuneSource tuneSource() {
        return new TestTuneSource();
    }

    @Bean
    TestStubHttpServer testStubHttpServer() {
        return TestStubHttpServer.instance();
    }

    @Bean
    TestTuneChangedRecorder testTuneChangedRecorder() {
        return new TestTuneChangedRecorder();
    }
}
