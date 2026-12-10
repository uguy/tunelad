import { createParser } from '@openuidev/svelte-lang';
import { describe, expect, it } from 'vitest';
import { library } from './library.js';
import { tools } from './prompt.js';

const programs = import.meta.glob(
	'../../../../../server/src/main/resources/explore/dashboards/*.openui',
	{
		query: '?raw',
		import: 'default',
		eager: true
	}
) as Record<string, string>;

const parser = createParser(library.toJSONSchema(), 'Stack');
const ids = ['dance-types', 'top-tunes', 'tune-pairs', 'top-artists', 'tracks-over-time', 'keys'];

function byId(id: string) {
	const path = Object.keys(programs).find((p) => p.endsWith(`/${id}.openui`));
	if (!path) throw new Error(`no program for ${id}`);
	return programs[path];
}

/** Every Query("name", {args}, ...) of a program, the arguments as the names of the object literal. */
function queryCalls(program: string) {
	return [...program.matchAll(/Query\("([^"]+)",\s*\{([^}]*)\}/g)].map((m) => ({
		name: m[1],
		args: [...m[2].matchAll(/(\w+)\s*:/g)].map((a) => a[1])
	}));
}

describe('the Dashboard programs', () => {
	it('are the six Dashboards, no more', () => {
		expect(Object.keys(programs).map((p) => p.split('/').pop())).toHaveLength(ids.length);
		for (const id of ids) expect(byId(id)).toBeTruthy();
	});

	for (const id of ids) {
		describe(id, () => {
			it('parses against the library with no error, unresolved or orphaned name', () => {
				const result = parser.parse(byId(id));

				expect(result.root).not.toBeNull();
				expect(result.meta.errors).toEqual([]);
				expect(result.meta.unresolved).toEqual([]);
				expect(result.meta.orphaned).toEqual([]);
				expect(result.meta.incomplete).toBe(false);
			});

			it('queries only tools of tools.json, with arguments they declare', () => {
				const calls = queryCalls(byId(id));

				expect(calls.length).toBeGreaterThan(0);
				for (const call of calls) {
					const tool = tools.find((t) => t.name === call.name);
					expect(tool, `unknown query ${call.name}`).toBeDefined();
					const declared = tool!.arguments.map((a) => a.name);
					for (const arg of call.args) expect(declared, `${call.name}.${arg}`).toContain(arg);
				}
			});
		});
	}
});
