package org.tunelad.explore;

import io.swagger.v3.oas.annotations.media.Schema;

/** A Dashboard as listed. */
@Schema(description = "A dashboard, as listed")
public record DashboardSummary(String id, String title, String description) {}
