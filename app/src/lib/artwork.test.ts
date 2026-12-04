import { describe, expect, it } from 'vitest';
import { artworkInitials, formatTime } from './artwork.js';

describe('artworkInitials', () => {
	it('takes the first letters of the first two words', () => {
		expect(artworkInitials('The Silver Spear')).toBe('TS');
		expect(artworkInitials('éire')).toBe('É');
	});

	it('is empty without a title or a letter', () => {
		expect(artworkInitials(undefined)).toBe('');
		expect(artworkInitials(' - ')).toBe('');
	});
});

describe('formatTime', () => {
	it('formats minutes and seconds, and hours when needed', () => {
		expect(formatTime(0)).toBe('0:00');
		expect(formatTime(95.7)).toBe('1:35');
		expect(formatTime(3725)).toBe('1:02:05');
	});

	it('shows 0:00 for an unknown time', () => {
		expect(formatTime(NaN)).toBe('0:00');
		expect(formatTime(Infinity)).toBe('0:00');
		expect(formatTime(-1)).toBe('0:00');
	});
});
