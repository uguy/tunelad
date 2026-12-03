package org.tunelad.enrichment.internal;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * At most one run per entity at a time on this instance: a second request for the same Album, Artist or Tune while one
 * runs is answered with 409. Best effort, in memory: what the runs store is idempotent, so two replicas that both run
 * end with the same result.
 */
@Component
class InFlight {

    private final Set<String> running = ConcurrentHashMap.newKeySet();

    /** The run, unless one is running for this key (then 409); the key is free again when the run ends, however it ends. */
    <T> Mono<T> guard(String key, Supplier<Mono<T>> run) {
        return Mono.defer(() -> {
            if (!running.add(key)) {
                return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "A search for this is running already."));
            }
            return Mono.defer(run).doFinally(signal -> running.remove(key));
        });
    }
}
