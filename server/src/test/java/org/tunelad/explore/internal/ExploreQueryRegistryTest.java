package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.BadRequestException;
import org.tunelad.set.SetStatistics;
import org.tunelad.set.TuneSetCount;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.TuneStatistics;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExploreQueryRegistryTest {

	private static final AccountRef ACCOUNT = new AccountRef("a", "Alice", false);

	private final TuneStatistics tunes = mock(TuneStatistics.class);
	private final SetStatistics sets = mock(SetStatistics.class);
	private final TrackStatistics tracks = mock(TrackStatistics.class);
	private final TuneCatalog catalog = mock(TuneCatalog.class);
	private final QueryRegistry registry = new QueryRegistry(Queries.all(tunes, sets, tracks, catalog));

	private static TuneDTO tune(String id, String name) {
		return new TuneDTO(id, name, List.of(), null, DanceType.REEL, null, null, null);
	}

	@Test
	void an_unknown_query_is_not_found() {
		assertThatThrownBy(() -> registry.run(ACCOUNT, "drop_tables", Map.of()).block())
				.isInstanceOf(org.tunelad.infrastructure.NotFoundException.class).hasMessageContaining("drop_tables");
	}

	@Test
	void rejects_an_unknown_argument() {
		assertThatThrownBy(() -> registry.run(ACCOUNT, "top_tunes", Map.of("offset", 3)).block())
				.isInstanceOf(BadRequestException.class).hasMessageContaining("offset");
	}

	@Test
	void rejects_a_limit_out_of_bounds_or_of_the_wrong_type() {
		for (Object bad : List.of(0, 51, "ten", 2.5)) {
			assertThatThrownBy(() -> registry.run(ACCOUNT, "top_tunes", Map.of("limit", bad)).block())
					.isInstanceOf(BadRequestException.class);
		}
	}

	@Test
	void rejects_a_choice_that_is_not_declared() {
		assertThatThrownBy(() -> registry.run(ACCOUNT, "keys", Map.of("danceType", "foxtrot")).block())
				.isInstanceOf(BadRequestException.class);
	}

	@Test
	void keys_of_one_dance_type_ask_for_that_type() {
		when(tunes.keysDistribution(DanceType.JIG)).thenReturn(Flux.empty());

		registry.run(ACCOUNT, "keys", Map.of("danceType", "jig")).block();

		verify(tunes).keysDistribution(DanceType.JIG);
	}

	@Test
	void passes_the_limit_to_the_port_and_shows_current_names_with_a_link_to_the_tune() {
		when(sets.mostPlayedTunes(2)).thenReturn(Flux.just(new TuneSetCount("t1", 5), new TuneSetCount("t2", 3)));
		when(catalog.findAllById(anyCollection())).thenReturn(Flux.just(tune("t1", "Cooley's"), tune("t2", "The Kesh")));

		var result = registry.run(ACCOUNT, "top_tunes", Map.of("limit", 2)).block();

		assertThat(result.columns()).containsExactly("Tune", "Sets");
		assertThat(result.rows()).extracting(QueryResult.Row::cells).containsExactly(List.of("Cooley's", 5L), List.of("The Kesh", 3L));
		assertThat(result.rows()).extracting(r -> r.href().orElseThrow()).containsExactly("/tunes/t1", "/tunes/t2");
	}

	@Test
	void asks_for_at_most_fifty_by_default_and_reads_all_names_in_one_call() {
		when(sets.mostPlayedTunes(50)).thenReturn(Flux.fromStream(IntStream.range(0, 50).mapToObj(i -> new TuneSetCount("t" + i, 50 - i))));
		when(catalog.findAllById(anyCollection())).thenReturn(Flux.fromStream(IntStream.range(0, 50).mapToObj(i -> tune("t" + i, "Tune " + i))));

		var result = registry.run(ACCOUNT, "top_tunes", Map.of()).block();

		assertThat(result.rows()).hasSize(50);
		verify(catalog).findAllById(anyCollection());
	}

	@Test
	void a_pair_shows_both_names_and_links_to_the_first_tune() {
		when(sets.tunePairs(50)).thenReturn(Flux.just(new org.tunelad.set.TunePairCount("t1", "t2", 2)));
		when(catalog.findAllById(anyCollection())).thenReturn(Flux.just(tune("t1", "Cooley's"), tune("t2", "The Kesh")));

		var result = registry.run(ACCOUNT, "tune_pairs", Map.of()).block();

		assertThat(result.rows()).singleElement().satisfies(row -> {
			assertThat(row.cells()).containsExactly("Cooley's", "The Kesh", 2L);
			assertThat(row.href()).contains("/tunes/t1");
		});
	}

	@Test
	void a_tune_that_is_gone_is_left_out() {
		when(sets.mostPlayedTunes(anyInt())).thenReturn(Flux.just(new TuneSetCount("gone", 1)));
		when(catalog.findAllById(anyCollection())).thenReturn(Flux.empty());

		assertThat(registry.run(ACCOUNT, "top_tunes", Map.of()).block().rows()).isEmpty();
	}

	@Test
	void artists_link_to_their_page_and_months_read_year_dash_month() {
		when(tracks.artistsByTrackCount(50)).thenReturn(Flux.just(new org.tunelad.track.ArtistTrackCount("ar1", "Dervish", 4)));
		when(tracks.tracksAdded(TrackStatistics.Grain.MONTH)).thenReturn(Flux.just(new org.tunelad.track.PeriodCount(java.time.LocalDate.of(2024, 1, 1), 2)));

		var artists = registry.run(ACCOUNT, "top_artists", Map.of()).block();
		var months = registry.run(ACCOUNT, "tracks_over_time", Map.of()).block();

		assertThat(artists.rows().get(0).href()).contains("/artists/ar1");
		assertThat(months.rows().get(0).cells()).containsExactly("2024-01", 2L);
		assertThat(months.rows().get(0).href()).isEmpty();
	}

	@Test
	void caps_a_long_distribution_at_fifty_rows() {
		when(tunes.countByDanceType()).thenReturn(Flux.fromStream(IntStream.range(0, 80)
				.mapToObj(i -> new org.tunelad.tune.DanceTypeCount(DanceType.JIG, i))));

		assertThat(registry.run(ACCOUNT, "dance_types", Map.of()).block().rows()).hasSize(50);
	}

	@Test
	void raw_parameters_are_read_as_declared_types() {
		when(sets.mostPlayedTunes(3)).thenReturn(Flux.empty());
		when(catalog.findAllById(anyCollection())).thenReturn(Flux.empty());
		when(tunes.keysDistribution(DanceType.JIG)).thenReturn(Flux.empty());

		registry.runRaw(ACCOUNT, "top_tunes", Map.of("limit", "3")).block();
		registry.runRaw(ACCOUNT, "keys", Map.of("danceType", "jig")).block();

		verify(sets).mostPlayedTunes(3);
		verify(tunes).keysDistribution(DanceType.JIG);
	}

	@Test
	void raw_parameters_that_do_not_parse_or_fit_are_refused() {
		for (var bad : List.<Map<String, String>>of(Map.of("limit", "ten"), Map.of("limit", "1000"), Map.of("limit", "0"),
				Map.of("limit", "2.5"), Map.of("colour", "red"))) {
			assertThatThrownBy(() -> registry.runRaw(ACCOUNT, "top_tunes", bad).block()).isInstanceOf(BadRequestException.class);
		}
		assertThatThrownBy(() -> registry.runRaw(ACCOUNT, "keys", Map.of("danceType", "foxtrot")).block())
				.isInstanceOf(BadRequestException.class);
	}
}
