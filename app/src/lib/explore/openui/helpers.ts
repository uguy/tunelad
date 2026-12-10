/** A link target must be a path of this app: never another site, never a script. */
export function safeHref(href: unknown): string | undefined {
	return typeof href === 'string' && /^\/(?![/\\])/.test(href) ? href : undefined;
}

/** A figure as the page shows it, in the picture and in its table alike. */
export function figure(value: unknown): string {
	if (typeof value === 'number') return Number.isFinite(value) ? value.toLocaleString('en') : '–';
	return typeof value === 'string' ? value : '–';
}

export interface ChartSeries {
	name: string;
	values: number[];
}

export interface Plot {
	labels: string[];
	series: { name: string; values: (number | undefined)[] }[];
}

/**
 * What a chart can draw from a program that may be ragged or still streaming: the labels that have a value in some
 * series, and one value (or none) per label and series. Labels and values of unequal length pair up, the rest is left
 * out instead of failing.
 */
export function plot(labels: unknown, series: unknown): Plot {
	const names = Array.isArray(labels) ? labels.map((l) => String(l ?? '')) : [];
	const clean = (Array.isArray(series) ? series : []).flatMap((s) => {
		if (typeof s?.name !== 'string' || !Array.isArray(s.values)) return [];
		const values = s.values
			.slice(0, names.length)
			.map((v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : undefined));
		return [{ name: s.name, values }];
	});
	const rows = Math.max(0, ...clean.map((s) => s.values.length));
	return { labels: names.slice(0, rows), series: clean };
}
