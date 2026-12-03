package org.tunelad.track.command;

import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.Origin;

import java.util.List;

/**
 * Puts a Catalogue Track (a Track with no audio yet) at a position of an Album, with the tunes listed for it in
 * order. A listed tune with no {@code tuneId} stays unresolved. The Track gets a Set only when every listed tune
 * resolves; {@code by} is the creator of that Set. The {@code AlbumChanged} it announces carries {@code origin}:
 * {@code IMPORT} for a bulk import, which starts no enrichment, {@code ENRICHMENT} (the default) for a track a source listed.
 */
public record AddCatalogueTrack(String albumId, String title, int position, List<Listed> tunes, AccountRef by,
								Origin origin) implements TrackCommand {

	public AddCatalogueTrack {
		origin = origin == null ? Origin.ENRICHMENT : origin;
	}

	/** A track a source listed. */
	public AddCatalogueTrack(String albumId, String title, int position, List<Listed> tunes, AccountRef by) {
		this(albumId, title, position, tunes, by, Origin.ENRICHMENT);
	}

	/** A tune as listed on the Album: its name, and its Tune id when known. */
	public record Listed(String name, String tuneId) {
	}
}
