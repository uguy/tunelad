package org.tunelad.infrastructure;

/**
 * Where a change to an Album, an Artist or a Tune came from, carried by its change event so that listeners can tell an
 * Account's work from the system's: enrichment reacts to what an Account or an upload adds or edits, and never to what it
 * stored itself or to a bulk import.
 */
public enum Origin {

	/** An Account created or edited it. */
	ACCOUNT,

	/** An upload, or the tags read from its audio, created or changed it. */
	UPLOAD,

	/** Enrichment stored what a source found. */
	ENRICHMENT,

	/** A bulk import (the thesession.org Albums and Tunes dumps) created it. */
	IMPORT;

	/** Whether the change is one an Account or an upload made, the only ones that start an automatic enrichment. */
	public boolean startsEnrichment() {
		return this == ACCOUNT || this == UPLOAD;
	}
}
