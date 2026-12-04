package org.tunelad.track;

import io.swagger.v3.oas.annotations.media.Schema;
import org.tunelad.account.AccountRef;

/** The account that uploaded a track, with its display name at upload time. */
@Schema(description = "The account that uploaded the track, with its display name at upload time")
public record TrackOwner(String id, String displayName) {

	/** An uploader acts as a plain, non-admin account when Tune Lad stores on their behalf. */
	public AccountRef asAccount() {
		return new AccountRef(id, displayName, false);
	}
}
