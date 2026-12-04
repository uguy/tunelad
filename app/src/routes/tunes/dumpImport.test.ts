import { describe, expect, it } from 'vitest';
import { dumpCounts } from './dumpImport.js';

describe('dumpCounts', () => {
	it('writes the counts of a run', () => {
		expect(dumpCounts({ created: 3, skipped: 1 })).toBe('3 created, 1 skipped');
	});

	it('reads 0 for a count that is missing', () => {
		expect(dumpCounts({})).toBe('0 created, 0 skipped');
		expect(dumpCounts({ created: null, skipped: 2 })).toBe('0 created, 2 skipped');
	});
});
