package org.tunelad.track.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@Schema(title = "AlbumUpdate", description = "The new values of an album; the release date and description are cleared when absent")
public record AlbumUpdate(
		@NotBlank(message = "An album needs a title.")
		@Size(max = 200)
		@Schema(example = "Arc (2018)")
		String title,
		@NotBlank(message = "An album needs an artist.")
		@Size(max = 200)
		@Schema(description = "The artist's name; found ignoring case, or created", example = "Michael McGoldrick")
		String artist,
		@Schema(description = "ISO date", example = "2018-09-14", nullable = true)
		LocalDate releaseDate,
		@Schema(description = "A description of the album, at most 10,000 characters", example = "Recorded live in Dublin", nullable = true)
		@Size(max = 10_000)
		String description
) {
}
