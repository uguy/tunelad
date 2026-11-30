import { describe, expect, it } from 'vitest';
import { startTracing } from './tracing.js';

describe('tracing', () => {
	it('is off unless a build sets an endpoint', async () => {
		expect(import.meta.env.VITE_TRACING_ENDPOINT).toBeUndefined();
		expect(await startTracing(undefined)).toBe(false);
		expect(await startTracing('')).toBe(false);
	});
});
