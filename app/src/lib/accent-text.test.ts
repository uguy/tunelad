import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

function svelteFiles(dir: string): string[] {
	return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
		const path = join(dir, entry.name);
		if (entry.isDirectory()) return svelteFiles(path);
		return entry.name.endsWith('.svelte') ? [path] : [];
	});
}

describe('accent text', () => {
	it('uses text-accent-ink, never text-accent, which misses 4.5:1 on the surface', () => {
		const root = new URL('..', import.meta.url).pathname;
		const offenders = svelteFiles(root).filter((file) =>
			/(?<![\w-])(?:[\w-]+:)*text-accent(?![\w-])/.test(readFileSync(file, 'utf8'))
		);
		expect(offenders).toEqual([]);
	});
});
