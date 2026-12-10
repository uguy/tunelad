import { describe, expect, it } from 'vitest';
import { judge, MAX_ERROR_LENGTH, MAX_ERRORS } from './answer.js';

const GOOD = `root = Stack([heading, note])
heading = Heading("Jigs", 2)
note = Text("Jigs are in 6/8.")`;

describe('judge', () => {
	it('accepts a complete program', () => {
		expect(judge(GOOD)).toEqual({ valid: true, errors: [] });
	});

	it('rejects a program cut off before its statements are defined, saying what is missing', () => {
		const verdict = judge(`root = Stack([heading, note])\nheading = Heading("Jigs", 2)`);
		expect(verdict.valid).toBe(false);
		expect(verdict.errors.join('\n')).toContain('unresolved');
	});

	it('rejects a program with no root', () => {
		expect(judge('note = Text("x")').valid).toBe(false);
	});

	it('rejects an unknown component with its code, statement and component', () => {
		const verdict = judge(`root = Stack([x])\nx = Gauge(3)`);
		expect(verdict.valid).toBe(false);
		expect(verdict.errors[0]).toMatch(/unknown-component/);
		expect(verdict.errors[0]).toMatch(/statement x/);
		expect(verdict.errors[0]).toMatch(/component Gauge/);
	});

	it('rejects a statement nothing uses', () => {
		const verdict = judge(`${GOOD}\nspare = Text("unused")`);
		expect(verdict.valid).toBe(false);
		expect(verdict.errors.join('\n')).toContain('orphaned');
	});

	it('bounds what a repair sends', () => {
		const many = Array.from({ length: 40 }, (_, i) => `s${i} = Gauge(${i})`).join('\n');
		const verdict = judge(`root = Stack([s0])\n${many}`);
		expect(verdict.errors.length).toBeLessThanOrEqual(MAX_ERRORS);
		for (const e of verdict.errors) expect(e.length).toBeLessThanOrEqual(MAX_ERROR_LENGTH);
	});

	it('finds a gap in nearly every prefix, which is why a streaming program is never judged', () => {
		const verdicts = Array.from({ length: GOOD.length - 1 }, (_, i) => judge(GOOD.slice(0, i + 1)));
		expect(verdicts.filter((v) => !v.valid).length).toBeGreaterThan(GOOD.length / 2);
		expect(judge(GOOD).valid).toBe(true);
	});
});
