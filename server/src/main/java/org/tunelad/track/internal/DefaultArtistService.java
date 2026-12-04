package org.tunelad.track.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.infrastructure.NotFoundException;
import org.tunelad.infrastructure.Origin;
import org.tunelad.infrastructure.ReactiveTransactional;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistService;
import org.tunelad.track.command.ClassifyArtist;
import org.tunelad.track.command.FillArtistPhoto;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import static org.tunelad.track.internal.ArtistRules.blankToNull;
import static org.tunelad.track.internal.ArtistRules.conflict;
import static org.tunelad.track.internal.ArtistRules.isYear;

/**
 * The published Artist port: it renames, sets the details of and classifies Artists, and hands the rest to the
 * piece that owns it: {@link ArtistQueries}, {@link ArtistMembership} and {@link ArtistPhotos}.
 */
@Service
@RequiredArgsConstructor
public class DefaultArtistService implements ArtistService {

    private final Artists artists;

    private final ArtistViews views;

    private final ArtistQueries queries;

    private final ArtistMembership membership;

    private final ArtistPhotos photos;

    @Override
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findArtist(String name) {
        return queries.findByName(name);
    }

    @Override
    @ReactiveTransactional(readOnly = true)
    public Mono<ArtistDTO> findArtistById(String id) {
        return queries.find(id).onErrorResume(NotFoundException.class, error -> Mono.empty());
    }

    @Override
    @ReactiveTransactional
    public Mono<ArtistDTO> execute(ClassifyArtist command) {
        return classify(command);
    }

    @Override
    @ReactiveTransactional
    public Mono<ArtistDTO> execute(FillArtistPhoto command) {
        return photos.fillPhoto(command);
    }

    @Override
    @ReactiveTransactional(readOnly = true)
    public Flux<ArtistDTO> findDeclaredBands(String name) {
        return queries.findDeclaredBands(name);
    }

    /**
     * Renames the Artist, as an Account declares it: the name is trimmed. Fails with 400 for a blank name or one longer
     * than {@value #MAX_NAME} characters, and with 409 when another Artist has that name ignoring case and surrounding
     * whitespace (the rule of {@link Artists#findOrCreate}); the Artist may keep its own name or change only its case.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> rename(String id, String name) {
        return views.existing(id).flatMap(artist -> Mono.fromSupplier(() -> artistName(name))
                .flatMap(valid -> artists.findByName(valid)
                        .filter(other -> !other.id().equals(id))
                        .flatMap(other -> Mono.<Void>error(nameTaken()))
                        .then(Mono.defer(() -> artists.rename(id, valid)))
                        // Another Account took the name between the check and the write
                        .onErrorMap(DataIntegrityViolationException.class, e -> nameTaken()))
                .then(Mono.defer(() -> views.toDto(artist)))
                .flatMap(dto -> views.announce(dto, Origin.ACCOUNT)));
    }

    private static String artistName(String name) {
        var trimmed = blankToNull(name);
        if (trimmed == null) {
            throw new BadRequestException("An artist needs a name.");
        }
        if (trimmed.length() > MAX_NAME) {
            throw new BadRequestException("The name is longer than " + MAX_NAME + " characters.");
        }
        return trimmed;
    }

    private static ResponseStatusException nameTaken() {
        return conflict("Another artist already has this name.");
    }

    /**
     * Replaces the details of the Artist by these, all declared by an Account; a blank or absent one clears it. Fails
     * with 400 for a year out of range or a website that is not an http or https URL.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> setDetails(String id, String origin, Integer activeSince, List<String> instruments, String bio, String website) {
        return views.existing(id).flatMap(artist -> {
            var details = Mono.fromSupplier(() -> new ArtistDetails(text("origin", origin, MAX_ORIGIN), year("activeSince", activeSince),
                    instruments(instruments), text("bio", bio, MAX_BIO), website(website)));
            return details.flatMap(valid -> artists.setDetails(id, valid))
                    .then(Mono.defer(() -> views.toDto(artist)))
                    .flatMap(dto -> views.announce(dto, Origin.ACCOUNT));
        });
    }

    /**
     * Stores what a source found: the Artist is created when absent; its kind is set when it has none or one found by a
     * lower-priority source, unless Members or Bands would stop that kind; the Members of a Band are replaced when none
     * or all found by a lower-priority source. Declared values stay.
     */
    @ReactiveTransactional
    public Mono<ArtistDTO> classify(ClassifyArtist command) {
        if (command.source() == null || command.source().isBlank()) {
            return Mono.error(new BadRequestException("A found value needs its source."));
        }
        return artists.findOrCreate(command.name())
                .switchIfEmpty(Mono.error(() -> new BadRequestException("An artist needs a name.")))
                .flatMap(artist -> views.toDto(artist).flatMap(before -> membership.fillKind(artist, command)
                        .then(Mono.defer(() -> membership.fillMembers(artist, command)))
                        .then(Mono.defer(() -> fillDetails(artist, command)))
                        .then(Mono.defer(() -> views.existing(artist.id()).flatMap(views::toDto)))
                        // What the System found shows on open pages like what an Account sets
                        .flatMap(after -> after.equals(before) ? Mono.just(after) : views.announce(after, Origin.ENRICHMENT))));
    }


    private Mono<Void> fillDetails(Artist artist, ClassifyArtist command) {
        var id = artist.id();
        var origin = blankToNull(command.origin());
        var bio = text("bio", command.bio(), MAX_BIO);
        var bioUrl = blankToNull(command.bioUrl()) == null || !isWebsite(command.bioUrl().strip()) ? null : command.bioUrl().strip();
        var website = blankToNull(command.website());
        // A found value that would not be accepted from an Account is left out, like a kind that members would contradict
        var validWebsite = website == null || !isWebsite(website) ? null : website;
        var validYear = command.activeSince() != null && isYear(command.activeSince()) ? command.activeSince() : null;
        var instruments = distinct(command.instruments());
        return Mono.when(
                origin == null ? Mono.empty() : artists.fillDetail(id, "origin", origin, command.source(), command.outranks()),
                validYear == null ? Mono.empty() : artists.fillDetail(id, "activeSince", validYear, command.source(), command.outranks()),
                bio == null ? Mono.empty() : artists.fillBio(id, bio, bioUrl, command.source(), command.outranks()),
                validWebsite == null ? Mono.empty() : artists.fillDetail(id, "website", validWebsite, command.source(), command.outranks()),
                instruments.isEmpty() ? Mono.empty() : artists.fillInstruments(id, instruments, command.source(), command.outranks()));
    }


    static final int MAX_NAME = 200;
    private static final int MAX_ORIGIN = 200;
    private static final int MAX_BIO = 10_000;
    private static final int MAX_WEBSITE = 2_000;
    private static final int MAX_INSTRUMENT = 100;
    private static final int MAX_INSTRUMENTS = 50;


    private static String text(String field, String value, int max) {
        var text = blankToNull(value);
        if (text != null && text.length() > max) {
            throw new BadRequestException("The " + field + " is longer than " + max + " characters.");
        }
        return text;
    }

    private static Integer year(String field, Integer value) {
        if (value != null && !isYear(value)) {
            throw new BadRequestException("The " + field + " is not a year.");
        }
        return value;
    }

    private static boolean isWebsite(String value) {
        try {
            var uri = new URI(value);
            return uri.getHost() != null && uri.getScheme() != null
                    && (uri.getScheme().equalsIgnoreCase("http") || uri.getScheme().equalsIgnoreCase("https"));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static String website(String value) {
        var website = text("website", value, MAX_WEBSITE);
        if (website != null && !isWebsite(website)) {
            throw new BadRequestException("The website is not an http or https URL.");
        }
        return website;
    }

    /** The names without blanks and repeats (ignoring case), in order, trimmed. */
    private static List<String> distinct(List<String> names) {
        var distinct = new LinkedHashMap<String, String>();
        for (var name : names == null ? List.<String>of() : names) {
            if (name != null && !name.isBlank()) {
                distinct.putIfAbsent(name.strip().toLowerCase(Locale.ROOT), name.strip());
            }
        }
        return List.copyOf(distinct.values());
    }

    private static List<String> instruments(List<String> names) {
        var instruments = distinct(names);
        if (instruments.size() > MAX_INSTRUMENTS || instruments.stream().anyMatch(name -> name.length() > MAX_INSTRUMENT)) {
            throw new BadRequestException("Too many instruments, or one is too long.");
        }
        return instruments;
    }

}
