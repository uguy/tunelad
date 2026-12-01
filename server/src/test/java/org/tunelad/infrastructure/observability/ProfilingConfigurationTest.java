package org.tunelad.infrastructure.observability;

import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Span profiles are opt-in: without the property the application has no profiling bean, with it every span is tagged. */
class ProfilingConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ProfilingConfiguration.class);

    @Test
    void there_is_no_span_processor_unless_profiling_is_enabled() {
        runner.run(context -> assertThat(context).doesNotHaveBean(SpanProcessor.class));
    }

    @Test
    void the_span_processor_is_there_when_profiling_is_enabled() {
        runner.withPropertyValues("tunelad.profiling.server-address=http://localhost:1")
                .run(context -> assertThat(context).hasSingleBean(SpanProcessor.class));
    }

    @Test
    void the_processor_tags_a_span_and_its_children_with_the_profile_id() {
        var finished = new ArrayList<SpanData>();
        var exporter = new SpanExporter() {
            @Override
            public CompletableResultCode export(Collection<SpanData> spans) {
                finished.addAll(spans);
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public CompletableResultCode flush() {
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public CompletableResultCode shutdown() {
                return CompletableResultCode.ofSuccess();
            }
        };
        runner.withPropertyValues("tunelad.profiling.server-address=http://localhost:1").run(context -> {
            try (var provider = SdkTracerProvider.builder()
                    .addSpanProcessor(context.getBean(SpanProcessor.class))
                    .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                    .build()) {
                var tracer = provider.get("test");
                var parent = tracer.spanBuilder("request").startSpan();
                try (var ignored = parent.makeCurrent()) {
                    tracer.spanBuilder("query").startSpan().end();
                }
                parent.end();
            }
        });
        // Root span only is off: the child carries the id as well, which is what a trace's span opens
        assertThat(finished).hasSize(2).allSatisfy(span ->
                assertThat(span.getAttributes().asMap().keySet().stream().map(Object::toString))
                        .anyMatch(key -> key.contains("pyroscope.profile.id")));
    }
}
