package org.tunelad.explore;

import io.swagger.v3.oas.annotations.media.Schema;

/** A Dashboard with its program; the browser runs the queries the program names. */
@Schema(description = "A dashboard: an OpenUI Lang program whose figures come from Query calls to the queries endpoint")
public record DashboardDTO(String id, String title, String description,
		@Schema(description = "OpenUI Lang source text, written in the fixed component library") String program) {}
