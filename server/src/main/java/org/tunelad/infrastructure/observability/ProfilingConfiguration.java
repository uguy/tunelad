package org.tunelad.infrastructure.observability;

import io.opentelemetry.sdk.trace.SpanProcessor;
import io.otel.pyroscope.PyroscopeOtelConfiguration;
import io.otel.pyroscope.PyroscopeOtelSpanProcessor;
import io.pyroscope.http.Format;
import io.pyroscope.javaagent.EventType;
import io.pyroscope.javaagent.PyroscopeAgent;
import io.pyroscope.javaagent.config.Config;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


/**
 * Continuous profiling with Grafana Pyroscope, development only: off unless {@code tunelad.profiling.server-address}
 * (environment {@code TUNELAD_PROFILING_SERVER_ADDRESS}) names a Pyroscope server. The Pyroscope SDK runs inside the
 * application (async-profiler on its own thread, uploads on another), with no {@code -javaagent}.
 *
 * <p>Each span also tags the samples taken while it runs with its span id, so that Grafana opens the flame graph of one
 * span from its trace (Tempo's tracesToProfiles). Spring Boot adds every {@link SpanProcessor} bean to its OpenTelemetry
 * tracer provider, behind the Micrometer tracing bridge.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("tunelad.profiling.server-address")
@EnableConfigurationProperties(ProfilingConfiguration.Properties.class)
class ProfilingConfiguration {

    /**
     * @param serverAddress the Pyroscope server, for example {@code http://localhost:4040}
     * @param event         {@code itimer} (CPU time, the default), {@code cpu}, or {@code wall}: elapsed time, including
     *                      time blocked, which is how to spot a blocking call on an event-loop thread
     * @param alloc         the allocation sampling threshold, for example {@code 512k}; empty turns allocation profiles off
     */
    @ConfigurationProperties("tunelad.profiling")
    record Properties(String serverAddress, EventType event, String alloc) {

        Properties {
            event = event == null ? EventType.ITIMER : event;
            alloc = alloc == null ? "512k" : alloc;
        }
    }

    /** The profiler, named as the service is in its traces ({@code service.name}) so that Grafana ties the two together. */
    @Bean
    ProfilerLifecycle profiler(Properties properties,
                               @Value("${management.opentelemetry.resource-attributes.service.name:tunelad}") String service) {
        var config = new Config.Builder()
                .setApplicationName(service)
                .setServerAddress(properties.serverAddress())
                .setFormat(Format.JFR)
                .setProfilingEvent(properties.event())
                .setProfilingAlloc(properties.alloc())
                .build();
        return new ProfilerLifecycle(config);
    }

    /**
     * Every span is tagged, not only the first one of a request in this process: the spans of a request are short and
     * nested, and the span to open from a trace is rarely the root. The span's name goes to the profile as a label.
     * Taking the profiler as a parameter starts it before the first span.
     */
    @Bean
    SpanProcessor pyroscopeSpanProcessor(ProfilerLifecycle profiler) {
        return new PyroscopeOtelSpanProcessor(new PyroscopeOtelConfiguration.Builder()
                .setRootSpanOnly(false)
                .setAddSpanName(true)
                .build());
    }

    /** Starts the profiler with the context and stops it, sending what it holds, when the context closes. */
    static final class ProfilerLifecycle implements DisposableBean {

        ProfilerLifecycle(Config config) {
            PyroscopeAgent.start(config);
        }

        @Override
        public void destroy() {
            PyroscopeAgent.stop();
        }
    }
}
