package org.tunelad.explore.internal;

import org.tunelad.account.AccountRef;
import org.tunelad.infrastructure.NotFoundException;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The queries by name: the only way to the data for Dashboards. */
public class QueryRegistry {

	private final Map<String, ExploreQuery> queries;

	public QueryRegistry(List<ExploreQuery> queries) {
		this.queries = queries.stream().collect(Collectors.toUnmodifiableMap(ExploreQuery::name, Function.identity()));
	}

	/** The columns the query answers with, or a 404 for an unknown query. */
	public List<String> columns(String name) {
		return find(name).columns();
	}

	/** The arguments the query declares. */
	public List<Arg> arguments(String name) {
		return find(name).arguments();
	}

	/** Parses the raw query parameters against the declaration, then runs the query. */
	public Mono<QueryResult> runRaw(AccountRef account, String name, Map<String, String> parameters) {
		return Mono.defer(() -> run(account, name, Arg.parse(find(name).arguments(), parameters)));
	}

	/** Validates the arguments, then runs the query. */
	public Mono<QueryResult> run(AccountRef account, String name, Map<String, Object> args) {
		return Mono.defer(() -> {
			var query = find(name);
			Arg.validate(query.arguments(), args);
			return query.run(account, args);
		});
	}

	private ExploreQuery find(String name) {
		var query = queries.get(name);
		if (query == null) throw new NotFoundException("Unknown query " + name);
		return query;
	}
}
