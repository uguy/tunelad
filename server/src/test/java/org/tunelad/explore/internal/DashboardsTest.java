package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.set.SetStatistics;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneStatistics;

import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DashboardsTest {

	private final TuneStatistics tunes = mock(TuneStatistics.class);
	private final SetStatistics sets = mock(SetStatistics.class);
	private final TrackStatistics tracks = mock(TrackStatistics.class);
	private final TuneCatalog catalog = mock(TuneCatalog.class);
	private final QueryRegistry registry = new QueryRegistry(List.of(Queries.danceTypes(tunes), Queries.keys(tunes),
			Queries.topTunes(sets, catalog), Queries.tunePairs(sets, catalog), Queries.topArtists(tracks),
			Queries.tracksOverTime(tracks)));

	@Test
	void are_the_six_in_order() {
		assertThat(Dashboards.all()).extracting(Dashboards.Definition::id).containsExactly("dance-types", "top-tunes",
				"tune-pairs", "top-artists", "tracks-over-time", "keys");
	}

	@Test
	void every_dashboard_is_valid_against_the_library_and_the_columns_of_its_queries() {
		for (var dashboard : Dashboards.all()) {
			var columns = new HashMap<String, List<String>>();
			dashboard.queries().forEach((name, call) -> {
				columns.put(name, registry.columns(call.query()));
				Arg.validate(registry.arguments(call.query()), call.args());
			});

			assertThat(LayoutValidator.validate(dashboard.layout(), columns)).as(dashboard.id()).isEmpty();
			assertThat(dashboard.title()).isNotBlank();
			assertThat(dashboard.description()).isNotBlank();
		}
	}

	@Test
	void resolve_to_documents_without_refs() {
		for (var dashboard : Dashboards.all()) {
			var results = new HashMap<String, QueryResult>();
			dashboard.queries().forEach((name, call) -> {
				var columns = registry.columns(call.query());
				results.put(name, new QueryResult(columns, List.of(new QueryResult.Row(
						columns.stream().<Object>map(c -> "x").toList(), java.util.Optional.empty()))));
			});

			assertThat(LayoutResolver.resolve(dashboard.layout(), results).toString()).as(dashboard.id()).doesNotContain("ref=");
		}
	}

	@Test
	void an_unknown_id_is_not_found() {
		assertThat(Dashboards.find("nope")).isEmpty();
		assertThat(Dashboards.find("keys")).isPresent();
	}
}
