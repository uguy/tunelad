package org.tunelad.enrichment.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Downloads the image a source gives for a cover. It takes only http and https, only JPEG, PNG, WebP or GIF, up to a
 * size, within a time, and never from (or through a redirect to) a private, loopback or link-local address, so a
 * source cannot make the app read its own network. Completes empty, logging why, for anything else.
 */
@Slf4j
@Component
class CoverFetcher {

    static final Set<String> TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");

    private static final int MAX_REDIRECTS = 3;

    /** The image and its content type. */
    record Image(byte[] bytes, String contentType) {
    }

    private sealed interface Hop {
    }

    private record Done(Image image) implements Hop {
    }

    private record Redirect(URI to) implements Hop {
    }

    private record Rejected(String why) implements Hop {
    }

    private final WebClient client;
    private final long maxBytes;
    private final java.time.Duration timeout;
    private final boolean allowPrivate;

    CoverFetcher(WebClient.Builder builder, EnrichmentProperties properties) {
        var cover = properties.cover();
        this.maxBytes = cover.maxSize().toBytes();
        this.timeout = cover.timeout();
        this.allowPrivate = cover.allowPrivate();
        this.client = builder
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize((int) Math.min(maxBytes, Integer.MAX_VALUE)))
                .build();
    }

    Mono<Image> fetch(URI uri) {
        return follow(uri, 0)
                .timeout(timeout)
                .flatMap(hop -> {
                    if (hop instanceof Done done) {
                        return Mono.just(done.image());
                    }
                    log.info("Cover {} not copied: {}", uri, hop instanceof Rejected rejected ? rejected.why() : "too many redirects");
                    return Mono.<Image>empty();
                })
                .onErrorResume(error -> {
                    log.info("Cover {} not copied: {}", uri, error.toString());
                    return Mono.empty();
                });
    }

    private Mono<Hop> follow(URI uri, int redirects) {
        if (redirects > MAX_REDIRECTS) {
            return Mono.just(new Rejected("too many redirects"));
        }
        return checkAddress(uri).flatMap(why -> why.isEmpty()
                ? client.get().uri(uri).accept(MediaType.parseMediaType("image/*")).exchangeToMono(response -> read(uri, response))
                : Mono.just((Hop) new Rejected(why)))
                .flatMap(hop -> hop instanceof Redirect redirect ? follow(redirect.to(), redirects + 1) : Mono.just(hop));
    }

    /** Empty string when the address may be fetched, else why not. Resolves off the event loop. */
    private Mono<String> checkAddress(URI uri) {
        var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
            return Mono.just("not an http(s) URL");
        }
        if (allowPrivate) {
            return Mono.just("");
        }
        return Mono.fromCallable(() -> {
            for (var address : InetAddress.getAllByName(uri.getHost())) {
                if (isPrivate(address)) {
                    return "a private address";
                }
            }
            return "";
        }).subscribeOn(Schedulers.boundedElastic());
    }

    static boolean isPrivate(InetAddress address) {
        return address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()
                // Unique local addresses, fc00::/7
                || (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc);
    }

    private Mono<Hop> read(URI uri, ClientResponse response) {
        var status = response.statusCode();
        if (status.is3xxRedirection()) {
            var location = response.headers().asHttpHeaders().getLocation();
            return response.releaseBody().then(Mono.just(location == null
                    ? new Rejected("a redirect without a location") : new Redirect(uri.resolve(location))));
        }
        if (!status.is2xxSuccessful()) {
            return response.releaseBody().then(Mono.just(new Rejected("answered " + status)));
        }
        // Read by hand: a parameter MediaType does not understand (charset=binary) must not make the image unreadable
        var declared = response.headers().asHttpHeaders().getFirst(HttpHeaders.CONTENT_TYPE);
        var contentType = declared == null ? "" : declared.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        if (!TYPES.contains(contentType)) {
            return response.releaseBody().then(Mono.just(new Rejected("content type '" + contentType + "'")));
        }
        var length = response.headers().asHttpHeaders().getFirst(HttpHeaders.CONTENT_LENGTH);
        if (length != null && length.chars().allMatch(Character::isDigit) && length.length() < 18 && Long.parseLong(length) > maxBytes) {
            return response.releaseBody().then(Mono.just(new Rejected("larger than " + maxBytes + " bytes")));
        }
        return response.mutate().headers(headers -> headers.set(HttpHeaders.CONTENT_TYPE, contentType)).build()
                .bodyToMono(byte[].class)
                .map(bytes -> (Hop) new Done(new Image(bytes, contentType)))
                .defaultIfEmpty(new Rejected("no content"))
                .onErrorResume(error -> Mono.just(new Rejected("unreadable or larger than " + maxBytes + " bytes")));
    }
}
