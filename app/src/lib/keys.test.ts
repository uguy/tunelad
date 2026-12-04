import { describe, expect, it } from 'vitest';
import { formatKey } from './keys.js';

describe('formatKey', () => {
	it('spaces the tonic from the mode', () => {
		expect(formatKey('Edorian')).toBe('E dorian');
		expect(formatKey('Gmajor')).toBe('G major');
		expect(formatKey('Eminor')).toBe('E minor');
		expect(formatKey('F#mixolydian')).toBe('F# mixolydian');
		expect(formatKey('Bbmajor')).toBe('Bb major');
	});

	it('leaves other keys as they are', () => {
		expect(formatKey('Em')).toBe('Em');
		expect(formatKey('E dorian')).toBe('E dorian');
		expect(formatKey('')).toBe('');
	});
});
