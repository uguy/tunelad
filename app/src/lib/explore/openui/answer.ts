import { createParser, type ParseResult } from '@openuidev/svelte-lang';
import { library } from './library.js';

/** The backend accepts at most this many errors, of at most this many characters each, with a repair. */
export const MAX_ERRORS = 20;
export const MAX_ERROR_LENGTH = 300;

export interface Verdict {
	valid: boolean;
	/** One line per problem, fit to send back to the model: code, statement, component, path, message and hint. */
	errors: string[];
}

const parser = createParser(library.toJSONSchema(), 'Stack');

function clip(text: string): string {
	const flat = text.replace(/\s+/g, ' ').trim();
	if (flat.length <= MAX_ERROR_LENGTH) return flat;
	// do not end on half of a surrogate pair
	let cut = flat.slice(0, MAX_ERROR_LENGTH - 1);
	if (/[\ud800-\udbff]$/.test(cut)) cut = cut.slice(0, -1);
	return `${cut}…`;
}

function describe(e: ParseResult['meta']['errors'][number]): string {
	const extra = e as { hint?: string };
	const parts = [
		e.code,
		e.statementId ? `statement ${e.statementId}` : '',
		e.component ? `component ${e.component}` : '',
		e.path ? `path ${e.path}` : ''
	].filter(Boolean);
	return clip(`${parts.join(', ')}: ${e.message}${extra.hint ? ` Hint: ${extra.hint}` : ''}`);
}

/**
 * Judges a program that is complete: valid when it has a root and no errors, and nothing incomplete, unresolved or
 * orphaned. It must only be called once the stream has closed, as a program that is still arriving always has gaps.
 */
export function judge(program: string): Verdict {
	let result: ParseResult;
	try {
		result = parser.parse(program);
	} catch (e) {
		return {
			valid: false,
			errors: [clip(`parse-exception: ${e instanceof Error ? e.message : e}`)]
		};
	}
	const errors = result.meta.errors.filter((e) => e.severity !== 'warning').map(describe);
	if (result.root === null) errors.push('no-root: the program defines no root statement.');
	if (result.meta.incomplete) errors.push('incomplete: the program is cut off in a statement.');
	if (result.meta.unresolved.length > 0)
		errors.push(clip(`unresolved: ${result.meta.unresolved.join(', ')} used but never defined.`));
	if (result.meta.orphaned.length > 0)
		errors.push(clip(`orphaned: ${result.meta.orphaned.join(', ')} defined but never used.`));
	return { valid: errors.length === 0, errors: errors.slice(0, MAX_ERRORS) };
}
