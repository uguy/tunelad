import { request } from '#lib/api.js';

/** The most ids the server counts in one call. */
export const MAX_COUNT_IDS = 100;

/**
 * The number of Tracks where each Tunes or Sets id is heard (`kind` is 'tunes' or 'sets'), one call per 100 distinct
 * ids. Null when a call fails: the counts are an extra, never a reason to block a list.
 */
export async function trackCounts(
	fetch: typeof globalThis.fetch,
	kind: 'tunes' | 'sets',
	ids: string[]
): Promise<Record<string, number> | null> {
	const distinct = [...new Set(ids)];
	const chunks: string[][] = [];
	for (let i = 0; i < distinct.length; i += MAX_COUNT_IDS) {
		chunks.push(distinct.slice(i, i + MAX_COUNT_IDS));
	}
	try {
		const answers = await Promise.all(
			chunks.map(async (chunk) => {
				const params = new URLSearchParams(chunk.map((id) => ['id', id]));
				const res = await request(fetch, 'GET', `${kind}/track-counts?${params}`);
				if (!res.ok) throw new Error(`track-counts ${res.status}`);
				return (await res.json()) as Record<string, number>;
			})
		);
		return Object.assign({}, ...answers);
	} catch {
		return null;
	}
}
