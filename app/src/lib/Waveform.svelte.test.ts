import { describe, expect, it, vi } from 'vitest';
import { render } from 'vitest-browser-svelte';
import { page } from 'vitest/browser';
import Waveform from './Waveform.svelte';

const PEAKS = Array.from({ length: 200 }, (_, i) => (i % 10) / 10);

describe('Waveform', () => {
	it('reports the share of its width that was clicked', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, { peaks: PEAKS, label: 'Knees Up', onseek });
		const slider = screen.getByRole('slider', { name: 'seek Knees Up' });
		const box = slider.element().getBoundingClientRect();

		await slider.click({ position: { x: box.width * 0.75, y: box.height / 2 } });

		expect(onseek).toHaveBeenCalledOnce();
		expect(onseek.mock.calls[0][0]).toBeCloseTo(0.75, 1);
	});

	it('highlights the played share of its bars', async () => {
		const screen = await render(Waveform, { peaks: PEAKS, label: 'Knees Up', progress: 0.75 });

		const clip = screen.container.querySelector('[data-testid="played-clip"]');
		expect(clip?.getAttribute('width')).toBe('150');
		await expect
			.element(screen.getByRole('slider', { name: 'seek Knees Up' }))
			.toHaveAttribute('aria-valuenow', '75');
		// One bar and its reflection per peak, drawn once unplayed and once played
		expect(screen.container.querySelectorAll('rect:not([data-testid])')).toHaveLength(800);
	});

	it('draws a flat placeholder without peaks, which seeks the same way', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, { peaks: null, label: 'Reel', onseek });

		await expect.element(page.getByTestId('waveform-placeholder')).toBeVisible();
		await screen.getByRole('slider', { name: 'seek Reel' }).click({ position: { x: 1, y: 10 } });

		expect(onseek).toHaveBeenCalledOnce();
		expect(onseek.mock.calls[0][0]).toBeLessThan(0.05);
	});

	it('seeks by 5% with the arrow keys', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, { peaks: PEAKS, label: 'Reel', progress: 0.5, onseek });
		const slider = screen.getByRole('slider', { name: 'seek Reel' });

		slider
			.element()
			.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));

		expect(onseek).toHaveBeenCalledWith(0.55);
	});

	const press = (element: Element, key: string) =>
		element.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));

	it('moves five seconds with the arrows once the duration is known', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, {
			peaks: PEAKS,
			label: 'Reel',
			progress: 0.5,
			duration: 200,
			onseek
		});

		press(screen.getByRole('slider').element(), 'ArrowRight');

		expect(onseek).toHaveBeenCalledWith(105 / 200);
	});

	it('jumps to the next and previous Performance with PageDown and PageUp', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, {
			peaks: PEAKS,
			label: 'Reel',
			progress: 84 / 252,
			duration: 252,
			starts: [0, 124],
			onseek
		});
		const slider = screen.getByRole('slider').element();

		press(slider, 'PageDown');
		expect(onseek).toHaveBeenLastCalledWith(124 / 252);

		press(slider, 'PageUp');
		expect(onseek).toHaveBeenLastCalledWith(0);
	});

	it('is named and spoken as given, with its value in seconds', async () => {
		const screen = await render(Waveform, {
			peaks: PEAKS,
			label: 'Reel',
			name: 'Seek',
			valuetext: '1:24 of 4:12, tune 1 Drowsy Maggie',
			progress: 84 / 252,
			duration: 252
		});

		const slider = screen.getByRole('slider', { name: 'Seek' });
		await expect
			.element(slider)
			.toHaveAttribute('aria-valuetext', '1:24 of 4:12, tune 1 Drowsy Maggie');
		await expect.element(slider).toHaveAttribute('aria-valuemax', '252');
		await expect.element(slider).toHaveAttribute('aria-valuenow', '84');
	});

	it('marks the start of each Performance with a tick', async () => {
		const screen = await render(Waveform, {
			peaks: PEAKS,
			label: 'Reel',
			duration: 200,
			starts: [0, 100]
		});

		const ticks = screen.container.querySelectorAll('[data-testid="tick"]');
		expect(ticks).toHaveLength(2);
		expect((ticks[1] as HTMLElement).style.left).toBe('50%');
	});

	it('draws the compact variant without reflections, as a thin line without peaks', async () => {
		const withPeaks = await render(Waveform, { peaks: PEAKS, label: 'Reel', compact: true });
		// One bar per peak, drawn unplayed and played, and no reflection
		expect(withPeaks.container.querySelectorAll('rect:not([data-testid])')).toHaveLength(400);

		const without = await render(Waveform, { peaks: null, label: 'Reel', compact: true });
		await expect.element(without.getByTestId('waveform-placeholder')).toBeVisible();
	});

	it('seeks while the pointer is dragged', async () => {
		const onseek = vi.fn();
		const screen = await render(Waveform, { peaks: PEAKS, label: 'Reel', onseek });
		const slider = screen.getByRole('slider').element();
		// A synthetic pointer is not an active one, which the browser would refuse to capture
		slider.setPointerCapture = () => {};
		const box = slider.getBoundingClientRect();
		const at = (x: number, type: string) =>
			slider.dispatchEvent(
				new PointerEvent(type, {
					clientX: box.left + x,
					clientY: box.top + 5,
					bubbles: true,
					pointerId: 1,
					button: 0
				})
			);

		at(box.width * 0.25, 'pointerdown');
		at(box.width * 0.5, 'pointermove');
		at(box.width * 0.75, 'pointerup');
		at(box.width * 0.9, 'pointermove');

		expect(onseek).toHaveBeenCalledTimes(2);
		expect(onseek.mock.calls[1][0]).toBeCloseTo(0.5, 1);
	});
});
