import { describe, expect, it } from 'vitest';
import { existingTrackIdOf } from './trackUpload.js';

describe('existingTrackIdOf', () => {
	it('finds the track in the message of a refusal', () => {
		const body = { status: 409, message: 'The same audio is already stored by track 0a1b-22.' };
		expect(existingTrackIdOf(body)).toBe('0a1b-22');
		expect(existingTrackIdOf('The same audio is already stored by track t1.')).toBe('t1');
	});

	it('gives null when the body does not name one', () => {
		expect(existingTrackIdOf({ status: 409 })).toBeNull();
		expect(existingTrackIdOf(null)).toBeNull();
	});
});
