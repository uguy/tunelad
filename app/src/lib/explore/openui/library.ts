import { createLibrary, defineComponent } from '@openuidev/svelte-lang';
import Button, { schema as ButtonSchema } from './Button.svelte';
import Card, { schema as CardSchema } from './Card.svelte';
import Chart, { schema as ChartSchema } from './Chart.svelte';
import Heading, { schema as HeadingSchema } from './Heading.svelte';
import Row, { schema as RowSchema } from './Row.svelte';
import Stack, { schema as StackSchema } from './Stack.svelte';
import Stat, { schema as StatSchema } from './Stat.svelte';
import Table, { schema as TableSchema } from './Table.svelte';
import Text, { schema as TextSchema } from './Text.svelte';

/** The components a program may use. The descriptions go into the prompt: keep them short and exact. */
export const library = createLibrary({
	root: 'Stack',
	components: [
		defineComponent({
			name: 'Stack',
			props: StackSchema,
			description: 'Vertical layout; the root of every program. gap: sm, md (default) or lg.',
			component: Stack
		}),
		defineComponent({
			name: 'Row',
			props: RowSchema,
			description:
				'Horizontal layout that wraps on small screens: Stat tiles, Cards or Buttons side by side.',
			component: Row
		}),
		defineComponent({
			name: 'Card',
			props: CardSchema,
			description:
				'A titled card grouping related content, with an optional description under the title.',
			component: Card
		}),
		defineComponent({
			name: 'Heading',
			props: HeadingSchema,
			description: 'A heading. level 1 (largest), 2 (default) or 3.',
			component: Heading
		}),
		defineComponent({
			name: 'Text',
			props: TextSchema,
			description: 'A paragraph of plain text: no markdown, no HTML.',
			component: Text
		}),
		defineComponent({
			name: 'Stat',
			props: StatSchema,
			description: 'A figure tile: a label, its value and an optional hint.',
			component: Stat
		}),
		defineComponent({
			name: 'Chart',
			props: ChartSchema,
			description:
				"bar compares categories, line shows a trend. labels and every series' values must have the same length; one series per measure.",
			component: Chart
		}),
		defineComponent({
			name: 'Table',
			props: TableSchema,
			description:
				'A table. Every row has one cell per column. hrefs (optional) holds one path per row, e.g. /tunes/101: it links the first cell of that row.',
			component: Table
		}),
		defineComponent({
			name: 'Button',
			props: ButtonSchema,
			description:
				'A follow-up suggestion; its action is @ToAssistant("question text"). variant: primary (default) or outline.',
			component: Button
		})
	]
});
