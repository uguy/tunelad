package org.tunelad.enrichment.internal;

/**
 * What a source found about one Tune of a Track: the Tune's id at the source (a thesession.org tune id), and the author
 * and complete ABC tune when the source has them; a null part is unknown.
 */
record TuneFinding(int sourceId, String author, String abc) {
}
