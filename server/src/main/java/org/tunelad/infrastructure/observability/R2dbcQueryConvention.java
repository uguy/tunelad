package org.tunelad.infrastructure.observability;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import io.r2dbc.proxy.observation.QueryContext;
import io.r2dbc.proxy.observation.QueryObservationConvention;
import org.springframework.stereotype.Component;

/**
 * Adds {@code db.system=postgresql} to the client span of each R2DBC query (Spring Boot's R2DBC observation, which
 * names the database as {@code peer.service} only), so that the span metrics and the service graph tell the database
 * from other callees, and keeps the thread name out of the metric labels (a label value per thread of the pool, in
 * every query timer): it stays on the span. Bind values are not recorded: Spring Boot leaves them out unless
 * {@code management.observations.r2dbc.include-parameter-values} is set.
 */
@Component
class R2dbcQueryConvention implements QueryObservationConvention {

    @Override
    public KeyValues getLowCardinalityKeyValues(QueryContext context) {
        return KeyValues.of(
                KeyValue.of("r2dbc.connection", String.valueOf(context.getConnectionName())),
                KeyValue.of("db.system", "postgresql"));
    }

    @Override
    public KeyValues getHighCardinalityKeyValues(QueryContext context) {
        return QueryObservationConvention.super.getHighCardinalityKeyValues(context)
                .and(KeyValue.of("r2dbc.thread", String.valueOf(context.getThreadName())));
    }
}
