package org.tunelad.enrichment.internal;

import java.net.URI;

/**
 * A short bio of an Artist a source found.
 *
 * @param text the extract, at most {@value ArtistBios#MAX} characters, ending at the end of a sentence
 * @param url  the article it is an extract of, which credits it
 */
record ArtistBio(String text, URI url) {
}
