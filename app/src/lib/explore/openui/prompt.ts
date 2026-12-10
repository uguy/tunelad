import type { PromptOptions } from '@openuidev/lang-core';
import toolsFile from '../../../../../server/src/main/resources/explore/tools.json';
import { library } from './library.js';

/** One entry of tools.json: the single source of the query names, arguments and row shapes. */
type ToolArgument =
	| { name: string; type: 'int'; min: number; max: number; default?: number }
	| { name: string; type: 'choice'; choices: string[] };
export type ToolEntry = {
	name: string;
	description: string;
	arguments: ToolArgument[];
	columns: { name: string; type: 'string' | 'number' }[];
	linkable: boolean;
};

export type ToolSpec = NonNullable<PromptOptions['tools']>[number] & object;

export const tools: ToolEntry[] = toolsFile as ToolEntry[];

/** tools.json as the tool descriptors the prompt generator documents under Query. */
export function toolSpecs(entries: ToolEntry[] = tools) {
	return entries.map((tool) => {
		const properties: Record<string, unknown> = {};
		for (const arg of tool.arguments) {
			properties[arg.name] =
				arg.type === 'int'
					? {
							type: 'integer',
							minimum: arg.min,
							maximum: arg.max,
							...(arg.default === undefined ? {} : { default: arg.default })
						}
					: { type: 'string', enum: arg.choices };
		}
		const row: Record<string, unknown> = {};
		for (const column of tool.columns) {
			row[column.name] = { type: column.type === 'number' ? 'number' : 'string' };
		}
		if (tool.linkable)
			row.href = { type: 'string', description: 'path of the row, for Table hrefs' };
		return {
			name: tool.name,
			description: tool.description,
			inputSchema: { type: 'object', properties, additionalProperties: false },
			outputSchema: { type: 'array', items: { type: 'object', properties: row } }
		};
	});
}

/**
 * The one system prompt of the assistant. It is a stable prefix (llama.cpp reuses its cache): nothing in it may vary
 * between runs. The unused sections (forms, mutations, bindings, filters, edit and inline modes) are switched off to
 * keep the prefix small.
 */
export const promptOptions: PromptOptions = {
	preamble:
		'You are the Explore assistant of Tune Lad, a catalogue of traditional Irish music (Tunes, Sets, Tracks, Artists). ' +
		'You answer a Question with exactly ONE OpenUI Lang program and nothing else: no prose before or after, no code fence.',
	additionalRules: [
		'Write root = Stack(...) first.',
		'Every figure, name and link comes from a Query result. NEVER type a number, a Tune name or an Artist name yourself.',
		'Every Query answers an ARRAY of rows keyed by column name. Its default is [], an empty array, never an object. The column Tunes of all rows is rows.Tunes and one cell of a row is r.Tunes inside @Each. A column name with a space cannot be plucked and is read only inside @Each: @Each(rows, "r", r["Dance type"]).',
		'Use only the Query tools listed above, with only their listed arguments, written as Query("name", {argument: value}, []). One Query per statement.',
		'Use Cards with titles; Stat for one figure, Chart (bar to compare, line for a trend over time), Table for lists.',
		'Chart labels and every series values must have the same length: use two columns of the same query.',
		'Table: columns are the column titles, rows come from @Each(rows, "r", [r.A, r.B]) and hrefs is @Each(rows, "r", r.href) when the query rows have an href.',
		'In @Each, the loop variable (the second argument) is declared exactly once, there, and is the only name you use for it.',
		'Plain text only in strings: no markdown, no HTML.',
		'When a short plain text answers as well as or sooner than an interface (a definition, an explanation, a yes/no, anything that needs no catalogue figure, or no query fits). Answer a definition or an explanation itself, in your own words, without digits, reply with root = Stack of one or two Text and no Query, Chart or Table. Such a Text holds no figure, Tune name or Artist name of yours; only when it is a question about the catalogue that no query answers it says what can be explored (the queries above, in plain words).',
		'End with 2 or 3 follow-up Buttons in a Row, each Button("label", @ToAssistant("a Question the queries can answer"), "outline").'
	],
	examples: [],
	toolExamples: [
		`User: Which Dance type has the most Tunes?

root = Stack([card, followUps])
rows = Query("dance_types", {}, [])
card = Card("Tunes per Dance type", [chart, table])
chart = Chart("bar", @Each(rows, "r", r["Dance type"]), [{name: "Tunes", values: rows.Tunes}])
table = Table(["Dance type", "Tunes"], @Each(rows, "r", [r["Dance type"], r.Tunes]))
followUps = Row([b1, b2])
b1 = Button("Top Tunes", @ToAssistant("Show the Tunes that appear in the most Sets"), "outline")
b2 = Button("Keys of the jigs", @ToAssistant("Which keys are most common among jigs?"), "outline")`,
		`User: Show me the 10 Tunes that appear in the most Sets.

root = Stack([card, followUps])
rows = Query("top_tunes", {limit: 10}, [])
card = Card("Tunes in the most Sets", [table])
table = Table(["Tune", "Sets"], @Each(rows, "r", [r.Tune, r.Sets]), "", @Each(rows, "r", r.href))
followUps = Row([b1, b2])
b1 = Button("Tunes played in a row", @ToAssistant("Which Tunes are most often played one after the other?"), "outline")
b2 = Button("Top Artists", @ToAssistant("Who are the Artists with the most Tracks?"), "outline")`,
		`User: How many Tracks were added each month? Show a trend.

root = Stack([card, followUps])
rows = Query("tracks_over_time", {}, [])
card = Card("Tracks added per month", [chart])
chart = Chart("line", rows.Month, [{name: "Tracks", values: rows.Tracks}])
followUps = Row([b1])
b1 = Button("Top Artists", @ToAssistant("Who are the Artists with the most Tracks, as a chart?"), "outline")`,
		`User: What is a reel?

root = Stack([text, followUps])
text = Text("A reel is a lively, flowing dance tune in a steady, even rhythm, one of the most common forms in traditional Irish music. It is usually played fast, in two parts that are each repeated.")
followUps = Row([b1, b2])
b1 = Button("Tunes per Dance type", @ToAssistant("Which Dance type has the most Tunes?"), "outline")
b2 = Button("Keys of the reels", @ToAssistant("Which keys are most common among reels?"), "outline")`,
		`User: Who plays the fastest?

root = Stack([intro, followUps])
intro = Card("What can be explored", [text])
text = Text("The catalogue holds no such figure. It can show: the number of Tunes per Dance type, the Tunes in the most Sets, the Tunes played one after the other, the Artists with the most Tracks, the Tracks added each month, and the keys of the Tunes (all, or of one Dance type).")
followUps = Row([b1, b2, b3])
b1 = Button("Tunes per Dance type", @ToAssistant("Which Dance type has the most Tunes?"), "outline")
b2 = Button("Keys of the jigs", @ToAssistant("Which keys are most common among jigs?"), "outline")
b3 = Button("Keys of the reels", @ToAssistant("Which keys are most common among reels?"), "outline")`
	],
	toolCalls: true,
	bindings: false,
	editMode: false,
	inlineMode: false
};

/** The library's sections that fit an assistant that only reads: everything else (forms, mutations, bindings) is cut. */
const KEPT_SECTIONS = [
	'Syntax Rules',
	'Component Signatures',
	'Built-in Functions',
	'Available Tools',
	'Examples'
];
/** Built-in functions a program may use; the others cost tokens and invite invented calculations. */
const KEPT_FUNCTIONS = ['@Count', '@Sum', '@Sort', '@Filter', '@Each'];

function sections(text: string): Map<string, string> {
	const found = new Map<string, string>();
	for (const part of text.split(/^## /m).slice(1)) {
		const title = part.slice(0, part.indexOf('\n'));
		found.set(title, part.slice(title.length + 1).trim());
	}
	return found;
}

function trimFunctions(body: string): string {
	return body
		.split('\n')
		.filter(
			(line) => !/^@[A-Z]/.test(line) || KEPT_FUNCTIONS.some((name) => line.startsWith(name + '('))
		)
		.filter((line) => !/^(Builtins compose|`@Count|Array pluck|Use @-prefixed)/.test(line))
		.join('\n')
		.replace(/\n{3,}/g, '\n\n');
}

/** The prompt exactly as the backend sends it: the generated library docs, cut down, plus our query notes and rules. */
export function systemPrompt(): string {
	const generated = library.prompt({ ...promptOptions, additionalRules: [], tools: toolSpecs() });
	const parts = sections(generated);
	const out = [promptOptions.preamble ?? ''];
	for (const title of KEPT_SECTIONS) {
		let body = parts.get(title);
		if (body === undefined) throw new Error(`the library prompt has no "${title}" section`);
		if (title === 'Built-in Functions') body = trimFunctions(body);
		if (title === 'Available Tools') {
			body = body
				.slice(0, body.indexOf('### Default values'))
				.replace(/^Use these with Query\(\).*$/m, 'The Query tools, with the shape of their rows:')
				.trim();
		}
		out.push(`## ${title}\n\n${body}`);
	}
	out.push(
		'## Query\n\n`rows = Query("tool_name", {argument: value}, [])`: the first argument is the tool name, the second its arguments ({} for none), the third the default, always `[]`. Query results are plain identifiers, never $variables. A button asks a follow-up with `@ToAssistant("question")`.'
	);
	out.push(
		`## Rules\n\n${(promptOptions.additionalRules ?? []).map((rule) => `- ${rule}`).join('\n')}`
	);
	return out.join('\n\n') + '\n';
}
