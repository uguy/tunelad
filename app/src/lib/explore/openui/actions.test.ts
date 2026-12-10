import type { ActionEvent } from '@openuidev/svelte-lang';
import { describe, expect, it } from 'vitest';
import { followUp, MAX_QUESTION } from './actions.js';
import { plot, safeHref } from './helpers.js';

const event = (type: string, humanFriendlyMessage = '', params = {}): ActionEvent => ({
	type,
	params,
	humanFriendlyMessage
});

describe('followUp', () => {
	it('returns the Question of the follow-up, trimmed', () => {
		expect(followUp(event('continue_conversation', '  Compare reels  '))).toBe('Compare reels');
	});

	it('caps the Question at what the backend accepts', () => {
		expect(followUp(event('continue_conversation', 'a'.repeat(900)))).toHaveLength(MAX_QUESTION);
	});

	it('does not end on half of a surrogate pair', () => {
		const q = followUp(event('continue_conversation', 'a'.repeat(MAX_QUESTION - 1) + '😀'));
		expect(q).toBe('a'.repeat(MAX_QUESTION - 1));
	});

	it('ignores an empty Question', () => {
		expect(followUp(event('continue_conversation', '   '))).toBeUndefined();
	});

	it('ignores every other action', () => {
		for (const type of ['open_url', 'run', 'set', 'reset', 'custom_action', 'anything'])
			expect(followUp(event(type, 'Compare reels', { url: 'https://evil.test' }))).toBeUndefined();
	});
});

describe('safeHref', () => {
	it('keeps only paths of this app', () => {
		expect(safeHref('/tunes/1')).toBe('/tunes/1');
		for (const bad of [
			'//evil.com',
			'/\\evil',
			'javascript:alert(1)',
			'https://x.test',
			'',
			1,
			undefined
		])
			expect(safeHref(bad)).toBeUndefined();
	});
});

describe('plot', () => {
	it('pairs up labels and values of unequal length', () => {
		const p = plot(['a', 'b', 'c'], [{ name: 'n', values: [1, 2] }]);
		expect(p.labels).toEqual(['a', 'b']);
		expect(p.series[0].values).toEqual([1, 2]);
		expect(plot(['a'], [{ name: 'n', values: [1, 2, 3] }]).series[0].values).toEqual([1]);
	});

	it('survives missing or malformed input', () => {
		expect(plot(undefined, undefined)).toEqual({ labels: [], series: [] });
		expect(plot(['a'], [{ name: 'n' }, null, { name: 'm', values: [Number.NaN] }]).series).toEqual([
			{ name: 'm', values: [undefined] }
		]);
	});
});
