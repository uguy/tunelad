import { describe, expect, it } from 'vitest';
import { COMPACT_MIN_WIDTH, ViewMode } from './viewMode.svelte.js';

/** A storage that remembers in memory. */
function memory(initial: Record<string, string> = {}) {
	const values = { ...initial };
	return {
		values,
		getItem: (key: string) => values[key] ?? null,
		setItem: (key: string, value: string) => void (values[key] = value)
	};
}

/** A media query that can be told the viewport changed. */
function media(matches: boolean) {
	const listeners: ((event: { matches: boolean }) => void)[] = [];
	const query = {
		matches,
		addEventListener: (_: string, listener: (event: { matches: boolean }) => void) =>
			listeners.push(listener)
	} as unknown as MediaQueryList;
	return { query, change: (next: boolean) => listeners.forEach((l) => l({ matches: next })) };
}

describe('the List / Compact view', () => {
	it('opens in List when nothing was chosen', () => {
		const view = new ViewMode(memory(), media(true).query);

		expect(view.choice).toBe('list');
		expect(view.compact).toBe(false);
	});

	it('remembers the choice for the next visit', () => {
		const storage = memory();
		new ViewMode(storage, media(true).query).set('compact');

		const next = new ViewMode(storage, media(true).query);

		expect(next.choice).toBe('compact');
		expect(next.compact).toBe(true);
	});

	it('ignores a saved value it does not know', () => {
		expect(new ViewMode(memory({ 'tunelad.view': 'grid' }), media(true).query).choice).toBe('list');
	});

	it('shows List on a phone whatever the choice, and keeps the choice', () => {
		const viewport = media(false);
		const view = new ViewMode(memory({ 'tunelad.view': 'compact' }), viewport.query);

		expect(view.choice).toBe('compact');
		expect(view.compact).toBe(false);

		viewport.change(true);
		expect(view.compact).toBe(true);
		viewport.change(false);
		expect(view.compact).toBe(false);
	});

	it('works when the storage refuses', () => {
		const refusing = {
			getItem: () => {
				throw new Error('blocked');
			},
			setItem: () => {
				throw new Error('blocked');
			}
		};
		const view = new ViewMode(refusing, media(true).query);

		view.set('compact');

		expect(view.compact).toBe(true);
	});

	it('switches to List under 640 pixels', () => {
		expect(COMPACT_MIN_WIDTH).toBe(640);
	});
});
