package org.tunelad.tune.command;

/**
 * What a source found about a Tune. Like {@code track}'s fill commands it carries no account: it is the system's, so it
 * can never take back what an Account chose. The author, the Reference transcription (ABC) and the usual key are set
 * only when the Tune has none (empty or blank); one that is there, whoever provided it, is never replaced. A null or
 * blank value is unknown and changes nothing.
 *
 * @param tuneId the Tune's id
 * @param author the composer found; null when unknown
 * @param abc    the complete ABC tune found; null when unknown
 * @param key    the usual key found, in the notation of the Tune's usual key (such as {@code Edorian}); null when unknown
 */
public record FillTune(String tuneId, String author, String abc, String key) {

    /** A finding without a key. */
    public FillTune(String tuneId, String author, String abc) {
        this(tuneId, author, abc, null);
    }
}
