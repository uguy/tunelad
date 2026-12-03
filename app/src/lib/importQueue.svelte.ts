import { SvelteMap } from 'svelte/reactivity';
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

/** An Artist and an Album as typed; empty inherits from the broader level. */
export interface Names {
	artist: string;
	album: string;
}

/** What one file is sent with: the Artist and Album it resolves to, else the folder name as a weak Album hint. */
export interface Resolved {
	artist?: string;
	album?: string;
	albumHint?: string;
}

/**
 * The Artist and Album a file is sent with: its own value, else its folder group's, else the batch's; a field nobody
 * filled in is left out, and with no Album the folder name is sent as the hint instead.
 */
export function resolve(
	item: Names,
	group: Names | undefined,
	batch: Names,
	folderHint: string
): Resolved {
	const pick = (field: keyof Names) =>
		[item, group, batch].map((names) => names?.[field].trim()).find(Boolean) || undefined;
	const artist = pick('artist');
	const album = pick('album');
	return { artist, album, albumHint: album ? undefined : folderHint || undefined };
}

/**
 * What a folder name suggests: "Artist – Album (2018)" gives both, "Album (2018)" only the Album. The year is
 * dropped; nothing is suggested for an empty name.
 */
export function suggestFromFolder(name: string): Names | null {
	const trimmed = name.trim();
	if (!trimmed) return null;
	const parts = trimmed.split(/\s+[\u2013\u2014-]\s+/);
	const year = (text: string) => text.replace(/\s*\((?:19|20)\d\d\)\s*$/, '').trim();
	if (parts.length >= 2)
		return { artist: parts[0].trim(), album: year(parts.slice(1).join(' - ')) };
	return { artist: '', album: year(trimmed) };
}

/** The files of one folder: its own Artist and Album, which its files inherit. */
export class ImportGroup implements Names {
	artist = $state('');
	album = $state('');

	constructor(
		/** The folder's path relative to the chosen directory. */
		readonly key: string,
		/** The name of the folder. */
		readonly name: string
	) {}

	get suggestion(): Names | null {
		return suggestFromFolder(this.name);
	}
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
	/** The item's own Artist and Album; empty inherits the folder's, then the batch's. */
	artist = $state('');
	album = $state('');
	/** When the audio took the place of a Catalogue Track: its position on the Album. */
	albumPosition = $state<number | null>(null);
	allowDuplicate = false;
	controller: AbortController | null = null;

	constructor(
		readonly id: number,
		readonly file: File,
		readonly group: ImportGroup
	) {}

	/** Whether Artist and Album can still be edited: not once the file is uploading or uploaded or refused. */
	get locked(): boolean {
		return this.status === 'uploading' || this.status === 'done' || this.status === 'rejected';
	}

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
	/** The Artist and Album of the whole batch. */
	artist = $state('');
	album = $state('');
	/** The name of the directory that was chosen, to suggest an Artist and Album from. */
	directory = $state('');
	/** Whether Import was pressed: until then the items wait to be told. */
	started = $state(false);
	/** How many files of the last directory were not audio. */
	ignored = $state(0);

	#send: Sender;
	#groups = new SvelteMap<string, ImportGroup>();
	#next = 1;
	#running = false;

	constructor(send: Sender = (upload, options) => sendTrack(upload, options)) {
		this.#send = send;
	}

	/** Whether an item is waiting or uploading. */
	get busy(): boolean {
		return this.items.some((item) => item.status === 'waiting' || item.status === 'uploading');
	}

	/** The items under their folder groups, in queue order; a file picked alone has a group with no name. */
	get sections(): { group: ImportGroup; items: ImportItem[] }[] {
		const sections: { group: ImportGroup; items: ImportItem[] }[] = [];
		for (const item of this.items) {
			const last = sections[sections.length - 1];
			if (last?.group === item.group) last.items.push(item);
			else sections.push({ group: item.group, items: [item] });
		}
		return sections;
	}

	/** What the batch suggests from the name of the chosen directory. */
	get suggestion(): Names | null {
		return suggestFromFolder(this.directory);
	}

	/** Takes the suggestion of the directory name for the batch, filling only what it names. */
	useSuggestion() {
		const suggestion = this.suggestion;
		if (suggestion?.artist) this.artist = suggestion.artist;
		if (suggestion?.album) this.album = suggestion.album;
	}

	/** What the item inherits for the field when it has no value of its own. */
	inherited(item: ImportItem, field: keyof Names): string {
		return item.group[field].trim() || this[field].trim();
	}

	/** What the item is sent with, resolved from its own values, its group, the batch and its folder name. */
	resolve(item: ImportItem): Resolved {
		return resolve(item, item.group, this, item.hint);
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
		const groupOf = (file: File) => {
			const path = file.webkitRelativePath.split('/').filter(Boolean);
			const key = path.slice(0, -1).join('/');
			let group = this.#groups.get(key);
			if (!group) this.#groups.set(key, (group = new ImportGroup(key, folderOf(file))));
			return group;
		};
		const byPath = (a: File, b: File) =>
			(a.webkitRelativePath || a.name).localeCompare(b.webkitRelativePath || b.name, undefined, {
				numeric: true
			});
		for (const file of [...files].sort(byPath)) {
			if (isAudio(file)) audio.push(new ImportItem(this.#next++, file, groupOf(file)));
			else ignored++;
		}
		this.ignored = ignored;
		const root = [...files]
			.find((file) => file.webkitRelativePath)
			?.webkitRelativePath.split('/')[0];
		if (root) this.directory = root;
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

	/** Starts uploading the waiting items, one after the other. Nothing needs filling in first. */
	start() {
		this.started = true;
		void this.#pump();
	}

	/** Takes the finished and refused items off the list, keeping those still to do. */
	clear() {
		this.items = this.items.filter(
			(item) => item.status === 'waiting' || item.status === 'uploading'
		);
		this.ignored = 0;
		if (this.items.length === 0) {
			this.#groups.clear();
			this.directory = '';
			this.started = false;
		}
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
		this.started = true;
		void this.#pump();
	}

	async #pump() {
		if (this.#running || !this.started) return;
		this.#running = true;
		try {
			for (let item = this.#nextWaiting(); item; item = this.#nextWaiting())
				await this.#upload(item);
		} finally {
			this.#running = false;
			// Once everything is done, the next directory waits for Import again
			if (!this.#nextWaiting()) this.started = false;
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
			const stored = await this.#send(
				{
					file: item.file,
					...this.resolve(item),
					matchCatalogue: true,
					sessionRecording: this.isSession(item),
					allowDuplicate: item.allowDuplicate
				},
				{
					onProgress: (fraction) => (item.progress = fraction),
					signal: item.controller.signal
				}
			);
			const { albumId, albumPosition } = (stored ?? {}) as {
				albumId?: string | null;
				albumPosition?: number | null;
			};
			if (albumId && albumPosition) item.albumPosition = albumPosition;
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
