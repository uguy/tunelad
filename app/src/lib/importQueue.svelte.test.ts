import { describe, expect, it } from 'vitest';
import { ImportQueue, folderOf, isAudio, type Sender } from './importQueue.svelte.js';
import { MAX_FILE_SIZE, TrackUploadError, type TrackUpload } from './trackUpload.js';

function file(path: string, size = 10): File {
	const name = path.split('/').pop()!;
	const f = new File([new Uint8Array(size)], name);
	Object.defineProperty(f, 'webkitRelativePath', { value: path.includes('/') ? path : '' });
	return f;
}

/** A sender whose requests stay open until the test settles them. */
function manual() {
	const sent: { upload: TrackUpload; signal?: AbortSignal; settle: (r?: Error) => void }[] = [];
	const send: Sender = (upload, options) =>
		new Promise((resolve, reject) => {
			const entry = {
				upload,
				signal: options.signal,
				settle: (error?: Error) => (error ? reject(error) : resolve({ id: 't' }))
			};
			options.signal?.addEventListener('abort', () =>
				reject(new DOMException('cancelled', 'AbortError'))
			);
			sent.push(entry);
		});
	return { send, sent };
}

const tick = () => new Promise((resolve) => setTimeout(resolve));

describe('helpers', () => {
	it('names the folder a file sits in', () => {
		expect(folderOf(file('Live at Doolin/a.mp3'))).toBe('Live at Doolin');
		expect(folderOf(file('Music/Live at Doolin/a.mp3'))).toBe('Live at Doolin');
		expect(folderOf(file('a.mp3'))).toBe('');
	});

	it('knows audio from the rest', () => {
		expect(isAudio({ name: 'a.MP3' })).toBe(true);
		expect(isAudio({ name: 'cover.jpg' })).toBe(false);
		expect(isAudio({ name: 'README' })).toBe(false);
	});
});

describe('ImportQueue', () => {
	it('queues the audio, notes the rest and uploads one at a time in order', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);

		queue.add([file('D/a.mp3'), file('D/b.flac'), file('D/cover.jpg'), file('D/c.ogg')]);
		await tick();

		expect(queue.items.map((i) => i.status)).toEqual(['uploading', 'waiting', 'waiting']);
		expect(queue.ignored).toBe(1);
		expect(sent).toHaveLength(1);

		sent[0].settle();
		await tick();
		expect(queue.items.map((i) => i.status)).toEqual(['done', 'uploading', 'waiting']);
		expect(sent).toHaveLength(2);
		expect(sent[1].upload.file.name).toBe('b.flac');

		sent[1].settle();
		await tick();
		sent[2].settle();
		await tick();
		expect(queue.items.map((i) => i.status)).toEqual(['done', 'done', 'done']);
		expect(queue.busy).toBe(false);
		expect(queue.summary).toBe('3 of 3 uploaded');
	});

	it('queues the files sorted by path, whatever order the browser lists them in', () => {
		const queue = new ImportQueue(manual().send);

		queue.add([file('D/c.mp3'), file('D/track 10.mp3'), file('D/a.mp3'), file('D/track 2.mp3')]);

		expect(queue.items.map((i) => i.file.name)).toEqual([
			'a.mp3',
			'c.mp3',
			'track 2.mp3',
			'track 10.mp3'
		]);
	});

	it('rejects a file that is too large without sending it, and goes on', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);

		queue.add([file('D/a-big.mp3', MAX_FILE_SIZE + 1), file('D/b.mp3')]);
		await tick();

		expect(queue.items[0].status).toBe('rejected');
		expect(queue.items[0].message).toContain('100 MB');
		expect(sent).toHaveLength(1);
		expect(sent[0].upload.file.name).toBe('b.mp3');
	});

	it('tracks the progress of the file being sent', async () => {
		let report: (fraction: number) => void = () => {};
		const queue = new ImportQueue((_, options) => {
			report = options.onProgress!;
			return new Promise(() => {});
		});
		queue.add([file('D/a.mp3')]);
		await tick();

		report(0.4);

		expect(queue.items[0].progress).toBe(0.4);
	});

	it('cancels the upload in flight, goes on, and retries on demand', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('D/a.mp3'), file('D/b.mp3')]);
		await tick();

		queue.cancel(queue.items[0]);
		await tick();

		expect(sent[0].signal?.aborted).toBe(true);
		expect(queue.items.map((i) => i.status)).toEqual(['cancelled', 'uploading']);

		sent[1].settle();
		await tick();
		queue.retry(queue.items[0]);
		await tick();
		expect(queue.items[0].status).toBe('uploading');
		expect(sent).toHaveLength(3);
	});

	it('cancels a waiting item without sending it', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('D/a.mp3'), file('D/b.mp3')]);
		await tick();

		queue.cancel(queue.items[1]);
		sent[0].settle();
		await tick();

		expect(queue.items.map((i) => i.status)).toEqual(['done', 'cancelled']);
		expect(sent).toHaveLength(1);
	});

	it('fails an item the server refuses, and retries it', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('D/a.mp3')]);
		await tick();

		sent[0].settle(new TrackUploadError(500));
		await tick();
		expect(queue.items[0].status).toBe('failed');
		expect(queue.items[0].message).toContain('500');

		queue.retry(queue.items[0]);
		await tick();
		expect(queue.items[0].status).toBe('uploading');
		expect(queue.items[0].message).toBe('');
	});

	it('skips a duplicate, names the existing track, and sends it again when confirmed', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('D/a.mp3'), file('D/b.mp3')]);
		await tick();

		sent[0].settle(new TrackUploadError(409, 'track-9'));
		await tick();
		expect(queue.items[0].status).toBe('duplicate');
		expect(queue.items[0].existingTrackId).toBe('track-9');
		expect(queue.items[1].status).toBe('uploading');
		expect(sent[0].upload.allowDuplicate).toBe(false);

		sent[1].settle();
		await tick();
		queue.uploadAnyway(queue.items[0]);
		await tick();
		expect(sent[2].upload.allowDuplicate).toBe(true);
	});

	it('sends the batch Session recording choice, unless the item overrides it', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.sessionRecording = true;
		queue.add([file('D/a.mp3'), file('D/b.mp3'), file('D/c.mp3')]);
		queue.setSession(queue.items[1], false);
		await tick();

		for (let i = 0; i < 3; i++) {
			sent[i].settle();
			await tick();
		}

		expect(sent.map((s) => s.upload.sessionRecording)).toEqual([true, false, true]);
	});

	it('sends the folder name as the Album hint and never as the album', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('Live at Doolin/a.mp3')]);
		await tick();

		expect(sent[0].upload.albumHint).toBe('Live at Doolin');
		expect(sent[0].upload.album).toBeUndefined();
	});

	it('clears what is finished and keeps what is to do', async () => {
		const { send, sent } = manual();
		const queue = new ImportQueue(send);
		queue.add([file('D/a.mp3'), file('D/b.mp3')]);
		await tick();
		sent[0].settle();
		await tick();

		queue.clear();

		expect(queue.items.map((i) => i.file.name)).toEqual(['b.mp3']);
	});
});
