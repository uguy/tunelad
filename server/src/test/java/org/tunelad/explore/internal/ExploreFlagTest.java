package org.tunelad.explore.internal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.tunelad.account.CurrentAccount;
import org.tunelad.explore.ExploreService;
import org.tunelad.explore.web.ExploreController;
import org.tunelad.set.SetStatistics;
import org.tunelad.track.TrackStatistics;
import org.tunelad.tune.TuneCatalog;
import org.tunelad.tune.TuneStatistics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Explore is opt-in: without the flag none of its beans exists, so its resources answer 404. */
class ExploreFlagTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(ExploreConfig.class, DefaultExploreService.class, ExploreController.class)
			.withBean(TuneStatistics.class, () -> mock(TuneStatistics.class))
			.withBean(SetStatistics.class, () -> mock(SetStatistics.class))
			.withBean(TrackStatistics.class, () -> mock(TrackStatistics.class))
			.withBean(TuneCatalog.class, () -> mock(TuneCatalog.class))
			.withBean(org.tunelad.infrastructure.RateLimits.class, () -> mock(org.tunelad.infrastructure.RateLimits.class))
			.withBean(CurrentAccount.class, () -> mock(CurrentAccount.class));

	@Test
	void is_off_by_default() {
		runner.run(context -> {
			assertThat(context).doesNotHaveBean(ExploreController.class).doesNotHaveBean(ExploreService.class)
					.doesNotHaveBean(QueryRegistry.class);
		});
	}

	@Test
	void is_off_when_disabled() {
		runner.withPropertyValues("tunelad.explore.enabled=false").run(context ->
				assertThat(context).doesNotHaveBean(ExploreController.class).doesNotHaveBean(ExploreService.class));
	}

	@Test
	void is_on_when_enabled() {
		runner.withPropertyValues("tunelad.explore.enabled=true").run(context -> {
			assertThat(context).hasSingleBean(ExploreController.class).hasSingleBean(ExploreService.class)
					.hasSingleBean(QueryRegistry.class).hasSingleBean(ExploreProperties.class);
			assertThat(context.getBean(ExploreProperties.class).enabled()).isTrue();
		});
	}
}
