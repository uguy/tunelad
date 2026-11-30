package org.tunelad.track.internal;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The audio is the audio of a Track already stored: 409 Conflict, naming that Track. */
class DuplicateAudioException extends ResponseStatusException {

    DuplicateAudioException(String existingTrackId) {
        super(HttpStatus.CONFLICT, "The same audio is already stored by track " + existingTrackId + ".");
    }
}
