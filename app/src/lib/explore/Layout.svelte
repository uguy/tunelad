<script lang="ts">
	import type { LayoutNode } from '../explore.svelte.js';
	import BarChart from './BarChart.svelte';
	import DataTable from './DataTable.svelte';
	import FilterChips from './FilterChips.svelte';
	import Grid from './Grid.svelte';
	import Heading from './Heading.svelte';
	import Layout from './Layout.svelte';
	import SetCard from './SetCard.svelte';
	import Stack from './Stack.svelte';
	import StatTile from './StatTile.svelte';
	import Text from './Text.svelte';
	import TimeChart from './TimeChart.svelte';
	import TuneList from './TuneList.svelte';
	import { int, options, table, text } from './props.js';

	interface Props {
		node: LayoutNode;
		depth?: number;
		/** What a FilterChips option sends, when the page lets chips act. */
		onselect?: (text: string) => void;
	}

	let { node, depth = 0, onselect }: Props = $props();

	const MAX_DEPTH = 8;

	const nodeProps: Record<string, unknown> = $derived(
		node && typeof node.props === 'object' && node.props ? node.props : {}
	);
	const children: LayoutNode[] = $derived(
		depth < MAX_DEPTH && node && Array.isArray(node.children) ? node.children : []
	);
	const data = $derived(table(nodeProps.data));
	const title = $derived(text(nodeProps.title));
	const columns = $derived(
		Array.isArray(nodeProps.columns) &&
			nodeProps.columns.every((c: unknown) => typeof c === 'string')
			? (nodeProps.columns as string[])
			: undefined
	);
</script>

{#snippet kids()}
	{#each children as child, i (i)}
		<Layout node={child} depth={depth + 1} {onselect} />
	{/each}
{/snippet}

<!-- An unknown type, or nodeProps of the wrong shape, render nothing: the rest of the page stays -->
{#if node?.type === 'Stack'}
	<Stack>{@render kids()}</Stack>
{:else if node?.type === 'Grid'}
	<Grid columns={int(nodeProps.columns, 1, 4, 1)}>{@render kids()}</Grid>
{:else if node?.type === 'Heading' && text(nodeProps.text) !== undefined}
	<Heading text={text(nodeProps.text) ?? ''} level={int(nodeProps.level, 1, 3, 1)} />
{:else if node?.type === 'Text' && text(nodeProps.text) !== undefined}
	<Text text={text(nodeProps.text) ?? ''} />
{:else if node?.type === 'StatTile' && text(nodeProps.label) !== undefined}
	<StatTile
		label={text(nodeProps.label) ?? ''}
		value={nodeProps.value}
		hint={text(nodeProps.hint)}
	/>
{:else if node?.type === 'BarChart' && data && title !== undefined && text(nodeProps.labelColumn) && text(nodeProps.valueColumn)}
	<BarChart
		{title}
		{data}
		labelColumn={text(nodeProps.labelColumn) ?? ''}
		valueColumn={text(nodeProps.valueColumn) ?? ''}
	/>
{:else if node?.type === 'TimeChart' && data && title !== undefined && text(nodeProps.xColumn) && text(nodeProps.yColumn)}
	<TimeChart
		{title}
		{data}
		xColumn={text(nodeProps.xColumn) ?? ''}
		yColumn={text(nodeProps.yColumn) ?? ''}
	/>
{:else if node?.type === 'DataTable' && data && columns}
	<DataTable {title} {data} {columns} />
{:else if node?.type === 'TuneList' && data}
	<TuneList {data} />
{:else if node?.type === 'SetCard' && data}
	<SetCard {data} />
{:else if node?.type === 'FilterChips' && options(nodeProps.options)}
	<FilterChips options={options(nodeProps.options) ?? []} {onselect} />
{/if}
