import { describe, expect, it } from 'vitest';
import {
	albumMessage,
	foundBy,
	foundMessage,
	sourceName,
	unreachableMessage
} from './enrichment.js';

describe('foundBy', () => {
	it('names the source of a found value', () => {
		expect(foundBy('musicbrainz')).toBe('found by MusicBrainz');
		expect(foundBy('irishtune')).toBe('found by irishtune.info');
	});

	it('marks nothing declared, generated or unknown', () => {
		expect(foundBy('declared')).toBeNull();
		expect(foundBy('generated')).toBeNull();
		expect(foundBy(undefined)).toBeNull();
	});

	it('shows an unknown source as it is', () => {
		expect(sourceName('bandcamp')).toBe('bandcamp');
	});
});

describe('albumMessage', () => {
	const none = {
		tracksFound: 0,
		tracksAdded: 0,
		tunesAdded: 0,
		filled: [],
		sources: [],
		unreachable: []
	};

	it('says what was found', () => {
		expect(
			albumMessage({ ...none, tracksFound: 8, tracksAdded: 8, tunesAdded: 6, filled: ['cover'] })
		).toBe('Found: 8 tracks, 6 tunes, cover.');
	});

	it('says nothing was found', () => {
		expect(albumMessage(none)).toBe('Nothing found.');
	});

	it('names the sources that could not be reached', () => {
		expect(albumMessage({ ...none, unreachable: ['thesession', 'irishtune'] })).toBe(
			'Nothing found. thesession.org and irishtune.info could not be reached.'
		);
	});

	it('says when the tracks were there already', () => {
		expect(albumMessage({ ...none, tracksFound: 8 })).toBe(
			'Nothing new: the album has the tracks found.'
		);
	});
});

describe('foundMessage', () => {
	it('lists the details, named as a reader does', () => {
		expect(foundMessage({ filled: ['origin', 'activeSince'], unreachable: [] })).toBe(
			'Found: origin, active since.'
		);
		expect(foundMessage({ filled: [], unreachable: [] })).toBe('Nothing found.');
	});

	it('is empty about the sources when all answered', () => {
		expect(unreachableMessage([])).toBe('');
	});
});
