/**
 * Browser tracing, opt-in: only a build with `VITE_TRACING_ENDPOINT` set (the collector's OTLP/HTTP address, for example
 * `http://localhost:4318`) traces anything. Without it nothing here is loaded, and the layout does not even import it.
 *
 * Each `fetch` to the application's own origin becomes a client span, and carries the W3C `traceparent` header: the
 * server continues the same trace through the identification sidecar and the database, so one trace in Grafana (Tempo)
 * starts at the click. Spans are posted to the collector over OTLP/HTTP; the collector allows the dev origins (CORS).
 */

let started = false;

/**
 * Starts the tracing when an endpoint is given, loading the OpenTelemetry SDK only then. Returns whether it is on.
 * Calling it again does nothing.
 */
export async function startTracing(endpoint: string | undefined): Promise<boolean> {
	if (!endpoint) return false;
	if (started) return true;
	started = true;

	const [
		{ context, propagation, trace },
		{ W3CTraceContextPropagator },
		sdk,
		exporter,
		resources,
		fetchInstr
	] = await Promise.all([
		import('@opentelemetry/api'),
		import('@opentelemetry/core'),
		import('@opentelemetry/sdk-trace'),
		import('@opentelemetry/exporter-trace-otlp-http'),
		import('@opentelemetry/resources'),
		import('@opentelemetry/instrumentation-fetch')
	]);
	const { registerInstrumentations } = await import('@opentelemetry/instrumentation');

	const url = `${endpoint.replace(/\/$/, '')}/v1/traces`;
	const provider = new sdk.TracerProvider({
		resource: resources.resourceFromAttributes({ 'service.name': 'tunelad-web' }),
		spanProcessors: [
			new sdk.BatchSpanProcessor({ exporter: new exporter.OTLPTraceExporter({ url }) })
		]
	});
	trace.setGlobalTracerProvider(provider);
	context.setGlobalContextManager(new sdk.StackContextManager().enable());
	propagation.setGlobalPropagator(new W3CTraceContextPropagator());
	registerInstrumentations({
		instrumentations: [
			// Same-origin requests only get the header (the default): the third parties the page may call do not
			new fetchInstr.FetchInstrumentation({ ignoreUrls: [url] })
		]
	});
	return true;
}
