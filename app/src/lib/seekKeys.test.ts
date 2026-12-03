import { describe, expect, it } from 'vitest';
import { seekTarget, seekValueText, tuneAt } from './seekKeys.js';

const STARTS = [0, 124];
const TUNES = [
	{ seconds: 0, name: 'Drowsy Maggie' },
	{ seconds: 124, name: 'The Rakes of Kildare' }
];

describe('seekTarget', () => {
	it('moves five seconds with the arrows, within the track', () => {
		expect(seekTarget('ArrowRight', 84, 252, STARTS)).toBe(89);
		expect(seekTarget('ArrowLeft', 84, 252, STARTS)).toBe(79);
		expect(seekTarget('ArrowLeft', 2, 252, STARTS)).toBe(0);
		expect(seekTarget('ArrowRight', 250, 252, STARTS)).toBe(252);
	});

	it('goes to the start of the next Performance with PageDown', () => {
		expect(seekTarget('PageDown', 84, 252, STARTS)).toBe(124);
	});

	it('does nothing with PageDown in the last Performance', () => {
		expect(seekTarget('PageDown', 200, 252, STARTS)).toBeNull();
	});

	it('goes back to the previous start with PageUp, and again from a start', () => {
		expect(seekTarget('PageUp', 200, 252, STARTS)).toBe(124);
		expect(seekTarget('PageUp', 124, 252, STARTS)).toBe(0);
		expect(seekTarget('PageUp', 84, 252, STARTS)).toBe(0);
		expect(seekTarget('PageUp', 0, 252, STARTS)).toBeNull();
	});

	it('ignores other keys', () => {
		expect(seekTarget('a', 10, 252, STARTS)).toBeNull();
	});
});

describe('seekValueText', () => {
	it('names the time, the duration and the Tune playing', () => {
		expect(seekValueText(84, 252, TUNES)).toBe('1:24 of 4:12, tune 1 Drowsy Maggie');
		expect(seekValueText(130, 252, TUNES)).toBe('2:10 of 4:12, tune 2 The Rakes of Kildare');
	});

	it('leaves the Tune out when there are none or none has started', () => {
		expect(seekValueText(84, 252, [])).toBe('1:24 of 4:12');
		expect(seekValueText(10, 252, [{ seconds: 30, name: 'Late' }])).toBe('0:10 of 4:12');
	});

	it('says the time alone when the duration is not known', () => {
		expect(seekValueText(5, 0, [])).toBe('0:05');
	});
});

describe('tuneAt', () => {
	it('is the last Performance that has started', () => {
		expect(tuneAt(124, TUNES)).toBe(1);
		expect(tuneAt(123.9, TUNES)).toBe(0);
	});
});
