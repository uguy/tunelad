import { describe, expect, it } from 'vitest';
import { danceTypes, formatAdded, formatDuration, tuneNames, tunePreview } from './rows.js';
import type { Track } from './Tracks.js';

const track = (performances: Track['performances']): Track => ({
	id: 't',
	title: 'T',
	format: 'MP3',
	performances
});

const perf = (
	position: number,
	tuneName: string | null,
	danceType?: string,
	listedName?: string
) => ({
	position,
	tuneName,
	listedName,
	danceType,
	startOffsetSeconds: 0
});

describe('what a row says of its Tunes', () => {
	const whole = track([
		perf(1, "Cooley's", 'reel'),
		perf(2, 'The Kesh', 'jig'),
		perf(3, null, undefined, 'Mystery Jig'),
		perf(4, "Morrison's", 'jig')
	]);

	it('lists the names in order, an unresolved Performance by its listed name', () => {
		expect(tuneNames(whole)).toEqual(["Cooley's", 'The Kesh', 'Mystery Jig', "Morrison's"]);
	});

	it('lists each Dance type once, in the order it first appears', () => {
		expect(danceTypes(whole)).toEqual(['reel', 'jig']);
	});

	it('knows nothing of a track whose Performances are not fetched', () => {
		expect(tuneNames(undefined)).toEqual([]);
		expect(danceTypes(undefined)).toEqual([]);
	});

	it('previews the first two names and counts the rest', () => {
		expect(tunePreview(tuneNames(whole))).toBe("Cooley's, The Kesh +2");
		expect(tunePreview(['A', 'B'])).toBe('A, B');
		expect(tunePreview([])).toBe('');
	});
});

describe('formatting', () => {
	it('formats a length', () => {
		expect(formatDuration(252)).toBe('4:12');
		expect(formatDuration(3723)).toBe('1:02:03');
	});

	it('says how long ago a track was added, and the date from a year', () => {
		const now = Date.parse('2026-06-10T12:00:00Z');
		expect(formatAdded('2026-06-08T12:00:00Z', now)).toBe('2 days ago');
		expect(formatAdded('2026-06-10T11:59:50Z', now)).toBe('just now');
		expect(formatAdded('2025-02-11T12:00:00Z', now)).toBe('Feb 11, 2025');
		expect(formatAdded('not a date', now)).toBe('');
	});
});
