package org.tunelad.identification.internal;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.net.InetAddress;
import java.net.URI;
import java.security.Security;
import java.util.Arrays;

/**
 * Finds the replicas of the analysis service behind one DNS name: every A record of the name is a replica (this is
 * what a Docker Compose service scaled to several containers publishes), and only those answering their health
 * endpoint are kept. Spring Cloud LoadBalancer then rotates over them. Used only for the {@code identification}
 * service id, so a {@code tunelad.identification.url} such as {@code lb://identification:8090} turns it on.
 * <p>
 * Not annotated {@code @Configuration}: it belongs to the load balancer client's own context and must stay out of
 * the application's component scan.
 */
public class IdentificationInstances {

    static final String SERVICE_ID = "identification";

    static {
        // The JVM keeps a resolved name for 30 s by default (forever under a security manager): replicas that come and
        // go would be noticed late, and requests would keep spreading over the old set.
        Security.setProperty("networkaddress.cache.ttl", "5");
        Security.setProperty("networkaddress.cache.negative.ttl", "1");
    }

    /** Resolves a service name to its replicas. */
    @FunctionalInterface
    public interface Resolver {
        Flux<ServiceInstance> resolve(String serviceId, int port);
    }

    /** Every address of the name, looked up off the event loop because the JDK resolver blocks. */
    static Resolver dns() {
        return (serviceId, port) -> Flux.defer(() -> {
            try {
                var addresses = InetAddress.getAllByName(serviceId);
                return Flux.fromStream(Arrays.stream(addresses).map(address -> (ServiceInstance) new DefaultServiceInstance(
                        address.getHostAddress() + ":" + port, serviceId, address.getHostAddress(), port, false)));
            } catch (java.net.UnknownHostException e) {
                // Not (yet) known: no replica, which the caller reports as an unavailable service
                return Flux.empty();
            }
        }).subscribeOn(Schedulers.boundedElastic());
    }

    /** The sidecar's port: the one in the configured URL, else its default. */
    static int port(IdentificationProperties properties) {
        var port = URI.create(properties.url()).getPort();
        return port > 0 ? port : 8090;
    }

    @Bean
    ServiceInstanceListSupplier replicas(ConfigurableApplicationContext context,
                                                        IdentificationProperties properties,
                                                        ObjectProvider<Resolver> resolver) {
        var resolve = resolver.getIfAvailable(IdentificationInstances::dns);
        var port = port(properties);
        var base = new ServiceInstanceListSupplier() {
            @Override
            public String getServiceId() {
                return SERVICE_ID;
            }

            @Override
            public Flux<java.util.List<ServiceInstance>> get() {
                return resolve.resolve(SERVICE_ID, port).collectList().flux();
            }
        };
        return ServiceInstanceListSupplier.builder().withBase(base).withHealthChecks().build(context);
    }
}
