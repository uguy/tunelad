import { describe, expect, it } from 'vitest';
import { startTracing } from './tracing.js';

describe('tracing, switched on', () => {
	it('sends the traceparent header to the application and not to a third party', async () => {
		const seen: { url: string; headers: Headers }[] = [];
		// What the page would call: the instrumentation wraps whatever `fetch` is when tracing starts
		globalThis.fetch = async (input, init) => {
			const request = new Request(input, init);
			seen.push({ url: request.url, headers: request.headers });
			return new Response('[]');
		};

		expect(await startTracing('http://localhost:4318')).toBe(true);
		await fetch('/api/tracks');
		await fetch('https://example.org/elsewhere');

		const own = seen.find((s) => new URL(s.url).pathname === '/api/tracks');
		expect(own?.headers.get('traceparent')).toMatch(/^00-[0-9a-f]{32}-[0-9a-f]{16}-0[01]$/);
		const other = seen.find((s) => new URL(s.url).hostname === 'example.org');
		expect(other?.headers.has('traceparent')).toBe(false);
	});
});
