import * as api from '#lib/api.js';
import type { PerformanceInput } from '../routes/tracks/Performances.js';

/** A new track as the upload form sends it: only the file is required, and an empty field is left out. */
export interface TrackUpload {
	title?: string | null;
	description?: string | null;
	artist?: string | null;
	album?: string | null;
	/** The id of the set the track records; none for a track without a set yet. */
	setId?: string | null;
	/** One entry per tune of the set, in order. */
	performances?: PerformanceInput[];
	/** A Catalogue Track to give the audio to, instead of creating a new track: the other values are ignored. */
	catalogueTrackId?: string | null;
	/** Declared, never inferred: the audio is a recording of a session, so it has no Album of its own. */
	sessionRecording?: boolean;
	/** A weak Album hint, such as the name of the folder the file came from: tags and a declared album win over it. */
	albumHint?: string | null;
	/** Lets the audio take the place of the Catalogue Track of the Album with the same title, when there is exactly one. */
	matchCatalogue?: boolean;
	/** Confirms an upload the server refused as audio already stored. */
	allowDuplicate?: boolean;
	file: File;
}

/** File name extensions the server accepts, as `TrackFormat` on the server lists them. */
export const SUPPORTED_EXTENSIONS = ['mp3', 'm4a', 'ogg', 'flac', 'wav', 'wma'] as const;

/** The largest audio file the server accepts, as `spring.webflux.multipart.max-disk-usage-per-part` sets it. */
export const MAX_FILE_SIZE = 100 * 1024 * 1024;

/** The `accept` attribute of the file picker: the supported extensions and their usual content types. */
export const ACCEPTED_FILES = [
	...SUPPORTED_EXTENSIONS.map((extension) => `.${extension}`),
	'audio/mpeg',
	'audio/mp4',
	'audio/ogg',
	'audio/flac',
	'audio/wav',
	'audio/x-ms-wma'
].join(',');

/**
 * What to tell the user when an upload fails with that HTTP status; 0 stands for a connection failure. The checks
 * made before sending use the 413 and 415 messages, so a refusal reads the same wherever it comes from.
 */
export function uploadErrorMessage(status: number): string {
	switch (status) {
		case 0:
			return 'The connection was lost. Your file is still selected: try again.';
		case 400:
			return 'The set or the performances do not fit: choose an existing set, give one entry per tune, or choose no set yet.';
		case 401:
			return 'Your session has expired. Log in again, then upload the track again.';
		case 403:
			return 'You may not upload this track. Reload the page and try again.';
		case 409:
			return 'A track with the same audio is already stored.';
		case 413:
			return 'This file is larger than the 100 MB limit.';
		case 415:
			return "This file type isn't supported: choose an mp3, m4a, ogg, flac, wav or wma file.";
		default:
			return `The server could not store the track (${status}). Try again.`;
	}
}

/** Why the file can't be uploaded, in the words of the server's refusal; undefined when it can. */
export function checkFile(file: Pick<File, 'name' | 'size'>): string | undefined {
	const dot = file.name.lastIndexOf('.');
	const extension = dot < 0 ? '' : file.name.substring(dot + 1).toLowerCase();
	if (!(SUPPORTED_EXTENSIONS as readonly string[]).includes(extension))
		return uploadErrorMessage(415);
	if (file.size > MAX_FILE_SIZE) return uploadErrorMessage(413);
	return undefined;
}

/** The share of the file sent, from 0 to 1, from an upload progress event's values; 0 when the total is unknown. */
export function progressFraction(loaded: number, total: number, lengthComputable = true): number {
	if (!lengthComputable || total <= 0) return 0;
	return Math.min(1, Math.max(0, loaded / total));
}

/** The server refused an upload, or the connection failed (`status` 0); `message` says so to the user. */
export class TrackUploadError extends Error {
	constructor(
		readonly status: number,
		/** On a 409, the id of the Track that already holds the same audio, when the server named it. */
		readonly existingTrackId: string | null = null
	) {
		super(uploadErrorMessage(status));
	}
}

/** The id of the existing Track in the body of a duplicate refusal ("... is already stored by track <id>."). */
export function existingTrackIdOf(body: unknown): string | null {
	const text = typeof body === 'string' ? body : JSON.stringify(body ?? '');
	return /already stored by track ([\w-]+)/.exec(text)?.[1] ?? null;
}

export interface UploadOptions {
	/** Called as the file is sent, with the share sent so far, from 0 to 1. */
	onProgress?: (fraction: number) => void;
	/** Aborting it cancels the upload, which then rejects with an `AbortError`. */
	signal?: AbortSignal;
}

/**
 * Sends a new track to the server and resolves with it as stored (typed by the caller). Uses `XMLHttpRequest` rather
 * than fetch, which can't report upload progress. Rejects with a {@link TrackUploadError} when refused or when the
 * connection fails, and with a `DOMException` named `AbortError` when cancelled through `options.signal`.
 */
export function sendTrack<T>(
	upload: TrackUpload,
	{ onProgress, signal }: UploadOptions = {}
): Promise<T> {
	return new Promise((resolve, reject) => {
		const cancelled = () => new DOMException('The upload was cancelled.', 'AbortError');
		if (signal?.aborted) {
			reject(cancelled());
			return;
		}
		const xhr = new XMLHttpRequest();
		xhr.open('POST', '/api/tracks');
		xhr.responseType = 'json';
		const token = api.csrfToken();
		if (token) xhr.setRequestHeader('X-XSRF-TOKEN', token);
		xhr.upload.onprogress = (event) =>
			onProgress?.(progressFraction(event.loaded, event.total, event.lengthComputable));
		xhr.onload = () => {
			if (xhr.status >= 200 && xhr.status < 300) resolve(xhr.response as T);
			else
				reject(
					new TrackUploadError(
						xhr.status,
						xhr.status === 409 ? existingTrackIdOf(xhr.response) : null
					)
				);
		};
		xhr.onerror = () => reject(new TrackUploadError(0));
		xhr.onabort = () => reject(cancelled());
		signal?.addEventListener('abort', () => xhr.abort(), { once: true });

		const form = new FormData();
		if (upload.catalogueTrackId) form.append('catalogueTrackId', upload.catalogueTrackId);
		if (upload.setId) {
			form.append('setId', upload.setId);
			if (upload.performances?.length)
				form.append('performances', JSON.stringify(upload.performances));
		}
		if (upload.title) form.append('title', upload.title);
		if (upload.description) form.append('description', upload.description);
		if (upload.artist) form.append('artist', upload.artist);
		if (upload.album) form.append('album', upload.album);
		if (upload.sessionRecording) form.append('sessionRecording', 'true');
		if (upload.albumHint) form.append('albumHint', upload.albumHint);
		if (upload.matchCatalogue) form.append('matchCatalogue', 'true');
		if (upload.allowDuplicate) form.append('allowDuplicate', 'true');
		form.append('file', upload.file);
		xhr.send(form);
	});
}
