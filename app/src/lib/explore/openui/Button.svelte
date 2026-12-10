<script module lang="ts">
	import { action } from '@openuidev/svelte-lang';
	import { z } from 'zod/v4';

	export const schema = z.object({
		label: z.string(),
		action: action().optional(),
		variant: z.enum(['primary', 'outline']).optional()
	});
</script>

<script lang="ts">
	import { getFormName, getOpenUIContext, type ComponentRenderProps } from '@openuidev/svelte-lang';

	let { props }: ComponentRenderProps<typeof schema> = $props();

	const ui = getOpenUIContext();
	const formName = getFormName();

	// A button without an action would, in the library, send its label as a follow-up: here it does nothing
	const hasAction = $derived(
		typeof props.action === 'object' &&
			props.action !== null &&
			'steps' in props.action &&
			Array.isArray(props.action.steps)
	);
</script>

<button
	type="button"
	class={props.variant === 'outline' ? 'btn-quiet' : 'btn-accent'}
	disabled={ui.isStreaming || !hasAction}
	onclick={() => ui.triggerAction(props.label, formName, props.action)}
>
	{props.label}
</button>
