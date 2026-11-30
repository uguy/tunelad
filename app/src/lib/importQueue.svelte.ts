import {
	checkFile,
	sendTrack,
	SUPPORTED_EXTENSIONS,
	TrackUploadError,
	uploadErrorMessage,
	type TrackUpload,
	type UploadOptions
} from '#lib/trackUpload.js';

export type ImportStatus =
	'waiting' | 'uploading' | 'done' | 'cancelled' | 'failed' | 'rejected' | 'duplicate';

/** Sends one file: {@link sendTrack} unless a test provides its own. */
export type Sender = (upload: TrackUpload, options: UploadOptions) => Promise<unknown>;

/** The folder a file sits in, from its path relative to the chosen directory; empty for a file picked alone. */
export function folderOf(file: Pick<File, 'webkitRelativePath'>): string {
	const parts = file.webkitRelativePath.split('/').filter(Boolean);
	return parts.length > 1 ? parts[parts.length - 2] : '';
}

/** Whether the file name has a supported audio extension: the others are ignored, not rejected. */
export function isAudio(file: Pick<File, 'name'>): boolean {
	const dot = file.name.lastIndexOf('.');
	const extension = dot < 0 ? '' : file.name.substring(dot + 1).toLowerCase();
	return (SUPPORTED_EXTENSIONS as readonly string[]).includes(extension);
}

/** One file of the queue, with where it stands. */
export class ImportItem {
	status = $state<ImportStatus>('waiting');
	/** The share of the file sent so far, from 0 to 1. */
	progress = $state(0);
	/** Why it was rejected or failed. */
	message = $state('');
	/** For a duplicate: the Track that already holds the same audio. */
	existingTrackId = $state<string | null>(null);
	/** The item's own Session recording choice; null follows the batch. */
	override = $state<boolean | null>(null);
	allowDuplicate = false;
	controller: AbortController | null = null;

	constructor(
		readonly id: number,
		readonly file: File
	) {}

	/** The path shown for the file: relative to the chosen directory when there is one. */
	get label(): string {
		return this.file.webkitRelativePath || this.file.name;
	}

	/** The name of the folder the file sits in, sent as the Album hint. */
	get hint(): string {
		return folderOf(this.file);
	}
}

/**
 * The files of a directory import, uploaded one at a time through the ordinary upload endpoint. Nothing is sent
 * until {@link add} is called; a file that cannot be uploaded is rejected without being sent and the queue goes on.
 */
export class ImportQueue {
	items = $state.raw<ImportItem[]>([]);
	/** The batch setting: the files are recordings of a session. Each item may override it. */
	sessionRecording = $state(false);
	/** How many files of the last directory were not audio. */
	ignored = $state(0);

	#send: Sender;
	#next = 1;
	#running = false;

	constructor(send: Sender = (upload, options) => sendTrack(upload, options)) {
		this.#send = send;
	}

	/** Whether an item is waiting or uploading. */
	get busy(): boolean {
		return this.items.some((item) => item.status === 'waiting' || item.status === 'uploading');
	}

	/** The status line read out to screen readers. */
	get summary(): string {
		const count = (status: ImportStatus) => this.items.filter((i) => i.status === status).length;
		if (this.items.length === 0) return '';
		const parts = [`${count('done')} of ${this.items.length} uploaded`];
		for (const status of ['duplicate', 'failed', 'rejected', 'cancelled'] as const)
			if (count(status)) parts.push(`${count(status)} ${status}`);
		return parts.join(', ');
	}

	/** Whether the item is sent as a Session recording: its own choice, else the batch's. */
	isSession(item: ImportItem): boolean {
		return item.override ?? this.sessionRecording;
	}

	setSession(item: ImportItem, value: boolean) {
		item.override = value;
	}

	/**
	 * Queues the audio among the files, sorted by path (browsers list a directory in whatever order the file system
	 * gives, which differs between machines), and starts uploading; notes how many were not audio.
	 */
	add(files: Iterable<File>) {
		const audio: ImportItem[] = [];
		let ignored = 0;
		const byPath = (a: File, b: File) =>
			(a.webkitRelativePath || a.name).localeCompare(b.webkitRelativePath || b.name, undefined, {
				numeric: true
			});
		for (const file of [...files].sort(byPath)) {
			if (isAudio(file)) audio.push(new ImportItem(this.#next++, file));
			else ignored++;
		}
		this.ignored = ignored;
		for (const item of audio) {
			const refusal = checkFile(item.file);
			if (refusal) {
				item.status = 'rejected';
				item.message = refusal;
			}
		}
		this.items = [...this.items, ...audio];
		void this.#pump();
	}

	/** Takes the finished and refused items off the list, keeping those still to do. */
	clear() {
		this.items = this.items.filter(
			(item) => item.status === 'waiting' || item.status === 'uploading'
		);
		this.ignored = 0;
	}

	/** Cancels an item: aborts its request when it is uploading, takes it off the line when it is waiting. */
	cancel(item: ImportItem) {
		if (item.status === 'uploading') item.controller?.abort();
		else if (item.status === 'waiting') item.status = 'cancelled';
	}

	/** Queues a cancelled or failed item again. */
	retry(item: ImportItem) {
		if (item.status !== 'cancelled' && item.status !== 'failed') return;
		this.#requeue(item);
	}

	/** Resends a duplicate item, confirming that the same audio may be stored twice. */
	uploadAnyway(item: ImportItem) {
		if (item.status !== 'duplicate') return;
		item.allowDuplicate = true;
		this.#requeue(item);
	}

	#requeue(item: ImportItem) {
		item.status = 'waiting';
		item.progress = 0;
		item.message = '';
		item.existingTrackId = null;
		void this.#pump();
	}

	async #pump() {
		if (this.#running) return;
		this.#running = true;
		try {
			for (let item = this.#nextWaiting(); item; item = this.#nextWaiting())
				await this.#upload(item);
		} finally {
			this.#running = false;
		}
	}

	#nextWaiting(): ImportItem | undefined {
		return this.items.find((item) => item.status === 'waiting');
	}

	async #upload(item: ImportItem) {
		item.status = 'uploading';
		item.progress = 0;
		item.controller = new AbortController();
		try {
			await this.#send(
				{
					file: item.file,
					albumHint: item.hint,
					sessionRecording: this.isSession(item),
					allowDuplicate: item.allowDuplicate
				},
				{
					onProgress: (fraction) => (item.progress = fraction),
					signal: item.controller.signal
				}
			);
			item.progress = 1;
			item.status = 'done';
		} catch (e) {
			if (e instanceof DOMException && e.name === 'AbortError') {
				item.status = 'cancelled';
			} else if (e instanceof TrackUploadError && e.status === 409) {
				item.status = 'duplicate';
				item.existingTrackId = e.existingTrackId;
				item.message = e.message;
			} else {
				item.status = 'failed';
				item.message = e instanceof TrackUploadError ? e.message : uploadErrorMessage(0);
			}
		} finally {
			item.controller = null;
		}
	}
}
