export interface DumpRun {
	state: 'idle' | 'running' | 'done' | 'failed';
	created?: number | null;
	skipped?: number | null;
	reason?: string | null;
}

/** The counts of a run as a sentence; a count the server has not sent yet reads 0, never "undefined". */
export function dumpCounts(run: Pick<DumpRun, 'created' | 'skipped'>): string {
	return `${run.created ?? 0} created, ${run.skipped ?? 0} skipped`;
}
