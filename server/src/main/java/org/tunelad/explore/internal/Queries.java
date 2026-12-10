package org.tunelad.explore.internal;

import org.tunelad.account.AccountRef;
import org.tunelad.explore.internal.QueryResult.Row;
import org.tunelad.infrastructure.StatisticsLimit;
import org.tunelad.set.SetStatistics;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.DanceType;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneDTO;
import org.tunelad.tune.TuneStatistics;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The queries over the statistics ports. Rows that stand for a Tune or an Artist carry the UI path to it, and Tune names
 * are read from the catalogue so that they are the current ones.
 */
final class Queries {

	private static final Arg LIMIT = Arg.integer("limit", 1, StatisticsLimit.MAX);

	private Queries() {
	}

	/** Every query, in the order tools.json lists them. */
	static List<ExploreQuery> all(TuneStatistics tunes, SetStatistics sets, TrackStatistics tracks, TuneCatalog catalog) {
		return List.of(danceTypes(tunes), topTunes(sets, catalog), tunePairs(sets, catalog), topArtists(tracks),
				tracksOverTime(tracks), keys(tunes));
	}

	private record Simple(String name, List<String> columns, List<Arg> arguments, Runner runner) implements ExploreQuery {

		@Override
		public Mono<QueryResult> run(AccountRef account, Map<String, Object> args) {
			return runner.run(account, args).collectList().map(rows -> new QueryResult(columns, rows));
		}
	}

	@FunctionalInterface
	private interface Runner {
		Flux<Row> run(AccountRef account, Map<String, Object> args);
	}

	static ExploreQuery danceTypes(TuneStatistics tunes) {
		return new Simple("dance_types", List.of("Dance type", "Tunes"), List.of(),
				(account, args) -> tunes.countByDanceType().take(StatisticsLimit.MAX)
						.map(count -> Row.of(count.danceType().value(), count.count())));
	}

	static ExploreQuery keys(TuneStatistics tunes) {
		var danceTypes = Arrays.stream(DanceType.values()).map(DanceType::value).toList();
		return new Simple("keys", List.of("Key", "Tunes"), List.of(Arg.choice("danceType", danceTypes)),
				(account, args) -> {
					var type = DanceType.fromValue(Arg.text(args, "danceType", ""));
					var counts = type.map(tunes::keysDistribution).orElseGet(tunes::keysDistribution);
					return counts.take(StatisticsLimit.MAX).map(count -> Row.of(count.key(), count.count()));
				});
	}

	static ExploreQuery topTunes(SetStatistics sets, TuneCatalog catalog) {
		return new Simple("top_tunes", List.of("Tune", "Sets"), List.of(LIMIT),
				(account, args) -> sets.mostPlayedTunes(Arg.number(args, "limit", StatisticsLimit.MAX)).collectList()
						.flatMapMany(counts -> names(catalog, counts.stream().map(org.tunelad.set.TuneSetCount::tuneId).toList()).flatMapMany(names ->
								Flux.fromIterable(counts).filter(c -> names.containsKey(c.tuneId()))
										.map(c -> Row.linked("/tunes/" + c.tuneId(), names.get(c.tuneId()).name(), c.sets())))));
	}

	static ExploreQuery tunePairs(SetStatistics sets, TuneCatalog catalog) {
		return new Simple("tune_pairs", List.of("First tune", "Second tune", "Sets"), List.of(LIMIT),
				(account, args) -> sets.tunePairs(Arg.number(args, "limit", StatisticsLimit.MAX)).collectList()
						.flatMapMany(pairs -> names(catalog, pairs.stream().flatMap(p -> java.util.stream.Stream.of(p.firstTuneId(), p.secondTuneId())).toList())
								.flatMapMany(names -> Flux.fromIterable(pairs)
										.filter(p -> names.containsKey(p.firstTuneId()) && names.containsKey(p.secondTuneId()))
										.map(p -> Row.linked("/tunes/" + p.firstTuneId(), names.get(p.firstTuneId()).name(),
												names.get(p.secondTuneId()).name(), p.sets())))));
	}

	static ExploreQuery topArtists(TrackStatistics tracks) {
		return new Simple("top_artists", List.of("Artist", "Tracks"), List.of(LIMIT),
				(account, args) -> tracks.artistsByTrackCount(Arg.number(args, "limit", StatisticsLimit.MAX))
						.map(count -> Row.linked("/artists/" + count.artistId(), count.name(), count.tracks())));
	}

	static ExploreQuery tracksOverTime(TrackStatistics tracks) {
		return new Simple("tracks_over_time", List.of("Month", "Tracks"), List.of(),
				(account, args) -> tracks.tracksAdded(TrackStatistics.Grain.MONTH).takeLast(StatisticsLimit.MAX)
						.map(count -> Row.of(DateTimeFormatter.ofPattern("yyyy-MM").format(count.period()), count.tracks())));
	}

	/** The Tunes by id in one call. */
	private static Mono<Map<String, TuneDTO>> names(TuneCatalog catalog, List<String> ids) {
		return catalog.findAllById(ids.stream().distinct().toList())
				.collect(Collectors.toMap(TuneDTO::id, Function.identity(), (a, b) -> a));
	}
}
