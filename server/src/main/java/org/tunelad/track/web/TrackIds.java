package org.tunelad.track.web;

import com.fasterxml.jackson.annotation.JsonCreator;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** Track ids in an order, sent as `{"trackIds": [...]}` or as the bare array. */
@Schema(title = "TrackIds", description = "Track ids; the request body may also be the bare array of ids")
public record TrackIds(
		@Schema(description = "The ids of the tracks, in order", example = "[\"c\", \"a\", \"b\"]")
		List<String> trackIds) {

	@JsonCreator(mode = JsonCreator.Mode.DELEGATING)
	public static TrackIds of(List<String> trackIds) {
		return new TrackIds(trackIds);
	}

	@JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
	public TrackIds {
	}
}
