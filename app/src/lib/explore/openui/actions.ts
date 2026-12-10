import type { ActionEvent } from '@openuidev/svelte-lang';

/** The backend refuses a Question longer than this. */
export const MAX_QUESTION = 500;

/**
 * The Question a follow-up Button asks, or undefined for every other action.
 *
 * The library offers more than a follow-up: @OpenUrl (open_url, navigates), @Run of a Query or Mutation (runs a tool,
 * raises no event), @Set and @Reset (change the program's own state, no event) and library-defined custom actions
 * (their own type). A program is untrusted text, so only the type the follow-up @ToAssistant sends is acted upon.
 */
export function followUp(event: ActionEvent): string | undefined {
	if (event.type !== 'continue_conversation') return undefined;
	const message = event.humanFriendlyMessage;
	if (typeof message !== 'string') return undefined;
	let question = message.trim().slice(0, MAX_QUESTION);
	// do not end on half of a surrogate pair
	if (/[\ud800-\udbff]$/.test(question)) question = question.slice(0, -1);
	question = question.trim();
	return question === '' ? undefined : question;
}
