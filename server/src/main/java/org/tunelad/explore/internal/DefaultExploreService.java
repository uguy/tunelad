package org.tunelad.explore.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.tunelad.account.AccountRef;
import org.tunelad.explore.DashboardDTO;
import org.tunelad.explore.DashboardSummary;
import org.tunelad.explore.ExploreService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tunelad.explore", name = "enabled", havingValue = "true")
class DefaultExploreService implements ExploreService {

	private final QueryRegistry registry;
	private final QueryLimiter limiter;

	@Override
	public Flux<DashboardSummary> dashboards() {
		return Flux.fromIterable(Dashboards.all()).map(d -> new DashboardSummary(d.id(), d.title(), d.description()));
	}

	@Override
	public Mono<DashboardDTO> dashboard(AccountRef account, String id) {
		return Mono.justOrEmpty(Dashboards.find(id))
				.map(d -> new DashboardDTO(d.id(), d.title(), d.description(), d.program()));
	}

	@Override
	public Mono<List<Map<String, Object>>> query(AccountRef account, String name, Map<String, String> parameters) {
		return limiter.check(account).then(registry.runRaw(account, name, parameters)).map(DefaultExploreService::objects);
	}

	private static List<Map<String, Object>> objects(QueryResult result) {
		return result.rows().stream().map(row -> {
			var object = new LinkedHashMap<String, Object>();
			for (var i = 0; i < result.columns().size(); i++) object.put(result.columns().get(i), row.cells().get(i));
			row.href().ifPresent(href -> object.put("href", href));
			return (Map<String, Object>) object;
		}).toList();
	}
}
