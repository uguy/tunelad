import { describe, expect, it } from 'vitest';
import committed from '../../../../../server/src/main/resources/explore/prompt.txt?raw';
import { systemPrompt, tools, toolSpecs } from './prompt.js';

const REGENERATE =
	'The committed prompt is stale: run `bun run gen:prompt` and commit server/src/main/resources/explore/prompt.txt';

describe('the assistant prompt', () => {
	it('is the committed file', () => {
		expect(committed, REGENERATE).toBe(systemPrompt());
	});

	it('is deterministic and ends with a newline', () => {
		expect(systemPrompt()).toBe(systemPrompt());
		expect(committed.endsWith('\n')).toBe(true);
	});

	it('names every query of tools.json', () => {
		for (const tool of tools) expect(committed, tool.name).toContain(tool.name);
	});

	it('gives an array default, never the {rows: []} shape', () => {
		expect(committed).not.toContain('{rows: []}');
		expect(committed).not.toContain('Mutation');
		expect(committed).not.toContain('mock data');
	});

	it('describes each query as an array of rows with an href when linkable', () => {
		for (const spec of toolSpecs()) {
			const items = (spec.outputSchema as { type: string; items: { properties: object } }).items;
			expect(spec.outputSchema.type).toBe('array');
			const linkable = tools.find((t) => t.name === spec.name)?.linkable;
			expect('href' in items.properties).toBe(linkable);
		}
	});
});
