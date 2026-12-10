package org.tunelad.explore;

import io.swagger.v3.oas.annotations.media.Schema;

/** A Dashboard with its layout, whose figures are already in it. */
@Schema(description = "A dashboard: a tree of components with the data they show")
public record DashboardDTO(String id, String title, String description, LayoutNode layout) {}
