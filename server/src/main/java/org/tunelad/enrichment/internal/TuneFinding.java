package org.tunelad.enrichment.internal;

/**
 * What a source found about one Tune of a Track: the Tune's id at the source (a thesession.org tune id), and the author,
 * the complete ABC tune and the usual key when the source has them; a null part is unknown.
 *
 * @param key the usual key in the notation of the Tune's usual key (such as {@code Edorian})
 */
record TuneFinding(int sourceId, String author, String abc, String key) {

    /** A finding without a key. */
    TuneFinding(int sourceId, String author, String abc) {
        this(sourceId, author, abc, null);
    }
}
