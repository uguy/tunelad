/**
 * Replaces EventSource with a fake that opens at once, and gives the test `window.__live` to send events and count the
 * connections the page opened. For tests of pages that refetch on live events: there is no server behind them.
 */
export async function fakeLiveStream(page) {
	await page.addInitScript(() => {
		const sources = [];
		class FakeEventSource {
			constructor(url) {
				this.url = url;
				this.readyState = 0;
				this.listeners = {};
				sources.push(this);
				setTimeout(() => {
					this.readyState = 1;
					this.onopen?.();
				}, 0);
			}
			addEventListener(type, listener) {
				(this.listeners[type] ??= []).push(listener);
			}
			close() {
				this.closed = true;
				this.readyState = 2;
			}
		}
		window.EventSource = FakeEventSource;
		const current = () => sources.filter((source) => !source.closed).at(-1);
		window.__live = {
			opened: () => sources.length,
			emit: (type, id) =>
				current()?.listeners[type]?.forEach((listener) =>
					listener({ data: JSON.stringify({ type, id }) })
				)
		};
	});
}

/** Sends a live event of that type about that id, as the server does. */
export const emit = (page, type, id) =>
	page.evaluate(([t, i]) => window.__live.emit(t, i), [type, id]);
