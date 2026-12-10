package org.tunelad.set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.tunelad.AbstractApiTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SetStatisticsIT extends AbstractApiTest {

	@Autowired
	SetStatistics statistics;

	@Test
	void counts_the_tunes_by_number_of_sets() {
		var a = createTune("Cooley's", "reel");
		var b = createTune("The Kesh", "jig");
		var c = createTune("The Banshee", "reel");
		createSet(a, b);
		createSet(a, c);

		assertThat(statistics.mostPlayedTunes(1).collectList().block()).containsExactly(new TuneSetCount(a, 2));
		assertThat(statistics.mostPlayedTunes(50).collectList().block()).hasSize(3).contains(new TuneSetCount(b, 1));
	}

	@Test
	void counts_the_pairs_of_tunes_played_one_after_the_other() {
		var a = createTune("Cooley's", "reel");
		var b = createTune("The Kesh", "jig");
		var c = createTune("The Banshee", "reel");
		createSet(a, b);
		createSet(a, b, c);
		createSet(a, c);

		assertThat(statistics.tunePairs(10).collectList().block()).containsExactlyInAnyOrder(
				new TunePairCount(a, b, 2), new TunePairCount(a, c, 1), new TunePairCount(b, c, 1));
		assertThat(statistics.tunePairs(10).blockFirst()).isEqualTo(new TunePairCount(a, b, 2));
	}

	@Test
	void finds_the_sets_containing_all_the_tunes_newest_first() {
		var a = createTune("Cooley's", "reel");
		var b = createTune("The Kesh", "jig");
		var c = createTune("The Banshee", "reel");
		var older = createSet(a, b);
		createSet(a, c);
		var newer = createSet(c, b, a);

		var found = statistics.setsContaining(List.of(a, b), 10).collectList().block();

		assertThat(found).extracting(SetDTO::id).containsExactly(newer.id(), older.id());
		assertThat(found.get(0).tunes()).extracting(SetDTO.Entry::id).containsExactly(c, b, a);
		assertThat(statistics.setsContaining(List.of(a, b), 1).collectList().block()).hasSize(1);
		assertThat(statistics.setsContaining(List.of(), 10).collectList().block()).isEmpty();
	}
}
