import { describe, expect, it } from 'vitest';
import {
	artistsOf,
	commonArtist,
	refusalMessage,
	refusedTracks,
	selectedTracks,
	tracksOf
} from './selectionActions.js';
import type { Account } from './session.svelte.js';
import type { Track } from '../routes/tracks/Tracks.js';

const track = (id: string, extra: Partial<Track> = {}): Track => ({
	id,
	title: `Title ${id}`,
	format: 'MP3',
	owner: { id: 'alice', displayName: 'Alice' },
	...extra
});
const ALICE: Account = { id: 'alice', displayName: 'Alice', admin: false };

describe('selectedTracks', () => {
	it('keeps the list order, whatever the order picked', () => {
		const list = [track('a'), track('b'), track('c')];
		expect(selectedTracks(list, ['c', 'a']).map((t) => t.id)).toEqual(['a', 'c']);
	});
});

describe('commonArtist', () => {
	it('is the shared Artist, ignoring case and spaces', () => {
		expect(
			commonArtist([track('a', { artist: 'Dervish' }), track('b', { artist: ' dervish ' })])
		).toBe('Dervish');
	});
	it('is null when they differ, when one has none, and for nothing', () => {
		expect(
			commonArtist([track('a', { artist: 'Dervish' }), track('b', { artist: 'Altan' })])
		).toBeNull();
		expect(commonArtist([track('a', { artist: 'Dervish' }), track('b')])).toBeNull();
		expect(commonArtist([])).toBeNull();
	});
	it('lists the distinct Artists', () => {
		expect(
			artistsOf([
				track('a', { artist: 'Dervish' }),
				track('b'),
				track('c', { artist: 'DERVISH' }),
				track('d', { artist: 'Altan' })
			])
		).toEqual(['Dervish', 'Altan']);
	});
});

describe('refusedTracks', () => {
	const bobs = track('b', { owner: { id: 'bob', displayName: 'Bob' } });
	it('finds the Tracks the Account may not change', () => {
		expect(refusedTracks(ALICE, [track('a'), bobs]).map((t) => t.id)).toEqual(['b']);
	});
	it('leaves out a Catalogue Track, open to any Account, and the Tracks the request does not move', () => {
		const catalogue = track('c', { catalogue: true, owner: null });
		expect(refusedTracks(ALICE, [catalogue, bobs], [bobs])).toEqual([]);
	});
	it('finds none for an administrator', () => {
		expect(refusedTracks({ ...ALICE, admin: true }, [bobs])).toEqual([]);
	});
});

describe('messages', () => {
	it('names the Tracks that were refused', () => {
		expect(refusalMessage([track('a')], 'added')).toBe(
			'Nothing was added: you may not change “Title a”.'
		);
		expect(refusalMessage([track('a'), track('b'), track('c')], 'changed')).toBe(
			'Nothing was changed: you may not change “Title a”, “Title b” and “Title c”.'
		);
	});
	it('still refuses when none could be named', () => {
		expect(refusalMessage([], 'added')).toContain('Nothing was added');
	});
	it('counts tracks', () => {
		expect(tracksOf(1)).toBe('1 track');
		expect(tracksOf(3)).toBe('3 tracks');
	});
});
