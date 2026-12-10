package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DashboardsTest {

	@Test
	void are_the_six_in_order() {
		assertThat(Dashboards.all()).extracting(Dashboards.Definition::id).containsExactly("dance-types", "top-tunes",
				"tune-pairs", "top-artists", "tracks-over-time", "keys");
	}

	@Test
	void each_has_a_title_a_description_and_a_program_with_a_root_and_a_query() {
		for (var dashboard : Dashboards.all()) {
			assertThat(dashboard.title()).as(dashboard.id()).isNotBlank();
			assertThat(dashboard.description()).as(dashboard.id()).isNotBlank();
			assertThat(dashboard.program()).as(dashboard.id()).startsWith("root = Stack(").contains("Query(\"");
		}
	}

	@Test
	void a_missing_program_fails_with_the_dashboard_and_the_path() {
		assertThatThrownBy(() -> Dashboards.program("nope")).isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("nope").hasMessageContaining("/explore/dashboards/nope.openui");
	}

	@Test
	void an_unknown_id_is_not_found() {
		assertThat(Dashboards.find("nope")).isEmpty();
		assertThat(Dashboards.find("keys")).isPresent();
	}
}
