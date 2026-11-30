package org.tunelad.infrastructure.observability;

import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Keeps the spans the application ends, for tests that look at what a request traced. Nothing is exported. */
@TestConfiguration
public class CollectedSpans {

    private final List<SpanData> spans = new CopyOnWriteArrayList<>();

    @Bean
    CollectedSpans.Collector collector() {
        return new Collector(spans);
    }

    public List<SpanData> spans() {
        return List.copyOf(spans);
    }

    static final class Collector implements SpanProcessor {

        private final List<SpanData> spans;

        Collector(List<SpanData> spans) {
            this.spans = spans;
        }

        @Override
        public void onStart(Context parentContext, ReadWriteSpan span) {
        }

        @Override
        public boolean isStartRequired() {
            return false;
        }

        @Override
        public void onEnd(ReadableSpan span) {
            spans.add(span.toSpanData());
        }

        @Override
        public boolean isEndRequired() {
            return true;
        }
    }
}
