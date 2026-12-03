package org.tunelad.track.command;

import jakarta.validation.constraints.NotBlank;

/**
 * Says whether the last Identification of a Track could be done. Identification sets it when the analysis fails
 * (service unreachable, timed out or answering with an error) and clears it when a re-run starts; an analysis that heard
 * nothing is not a failure. Like {@link ProposePerformances} it carries no account: it is the system's, and it never
 * changes the Track's Performances.
 */
public record MarkIdentificationFailed(@NotBlank String trackId, boolean failed) implements TrackCommand {
}
