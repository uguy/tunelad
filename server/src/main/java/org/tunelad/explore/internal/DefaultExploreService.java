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
import java.util.stream.Collectors;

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
		return Mono.justOrEmpty(Dashboards.find(id)).flatMap(definition ->
				Flux.fromIterable(definition.queries().entrySet())
						.flatMap(entry -> registry.run(account, entry.getValue().query(), entry.getValue().args())
								.map(result -> Map.entry(entry.getKey(), result)))
						.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue))
						.map(results -> {
							// A fixed Dashboard that fails its own validation is a bug, not a bad request
							var columns = new LinkedHashMap<String, java.util.List<String>>();
							results.forEach((name, result) -> columns.put(name, result.columns()));
							var errors = LayoutValidator.validate(definition.layout(), columns);
							if (!errors.isEmpty()) throw new IllegalStateException("Dashboard " + id + " is invalid: " + errors);
							return new DashboardDTO(definition.id(), definition.title(), definition.description(),
									LayoutResolver.resolve(definition.layout(), results));
						}));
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
