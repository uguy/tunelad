<script lang="ts">
	let {
		title,
		labelHeader,
		valueHeader,
		points
	}: {
		title: string;
		labelHeader: string;
		valueHeader: string;
		points: { label: string; value: number }[];
	} = $props();
</script>

<!-- The same figures as the picture, for assistive technology -->
<table class="sr-only">
	<caption>{title}</caption>
	<thead>
		<tr><th scope="col">{labelHeader}</th><th scope="col">{valueHeader}</th></tr>
	</thead>
	<tbody>
		{#each points as point, i (i)}
			<tr><th scope="row">{point.label}</th><td>{point.value}</td></tr>
		{/each}
	</tbody>
</table>
