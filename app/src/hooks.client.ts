/**
 * Opt-in browser tracing (a build with VITE_TRACING_ENDPOINT, see `lib/tracing.ts`), started before the first page
 * loads so that its requests are traced too. The condition is replaced at build time: a build without the variable
 * leaves the SDK out altogether.
 */
export async function init(): Promise<void> {
	if (import.meta.env.VITE_TRACING_ENDPOINT) {
		const { startTracing } = await import('#lib/tracing.js');
		await startTracing(import.meta.env.VITE_TRACING_ENDPOINT);
	}
}
