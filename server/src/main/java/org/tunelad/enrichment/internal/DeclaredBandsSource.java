package org.tunelad.enrichment.internal;

import org.springframework.stereotype.Component;
import org.tunelad.track.ArtistDTO;
import org.tunelad.track.ArtistKind;
import org.tunelad.track.ArtistService;
import reactor.core.publisher.Mono;

/**
 * Declared data first (ADR 0003): a Band an Account declared is the same Band under another spelling of its name
 * (case, whitespace, punctuation and a leading "The" ignored), so its kind and members are reused instead of looked up
 * again. The first such Band that has members answers; none answers empty so the next source is asked. It knows no
 * Album and no Tune.
 */
@Component
class DeclaredBandsSource implements EnrichmentSource {

    static final String ID = "declared-bands";

    private final ArtistService artistService;

    DeclaredBandsSource(ArtistService artistService) {
        this.artistService = artistService;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Mono<AlbumFinding> findAlbum(String artist, String title) {
        return Mono.empty();
    }

    @Override
    public Mono<ArtistFinding> findArtist(String name) {
        return artistService.findDeclaredBands(name)
                .filter(band -> !band.members().isEmpty())
                .next()
                .map(band -> new ArtistFinding(ArtistKind.BAND, band.members().stream().map(ArtistDTO.Ref::name).toList()));
    }
}
