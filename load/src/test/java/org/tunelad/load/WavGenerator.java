package org.tunelad.load;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Builds a tiny valid PCM WAV (mono, 8 kHz, 16 bit, half a second of sine). The index is written into the first sample,
 * so two indexes never give the same bytes: the server refuses audio identical to a stored track (409).
 */
final class WavGenerator {

	private static final int SAMPLE_RATE = 8000;
	private static final int SAMPLES = SAMPLE_RATE / 2;

	private WavGenerator() {
	}

	static byte[] wav(int index) {
		int dataSize = SAMPLES * 2;
		var buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN);
		buffer.put("RIFF".getBytes()).putInt(36 + dataSize).put("WAVE".getBytes());
		buffer.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
				.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort((short) 16);
		buffer.put("data".getBytes()).putInt(dataSize);
		double frequency = 220 + index % 300;
		for (int n = 0; n < SAMPLES; n++) {
			buffer.putShort(n == 0 ? (short) (index & 0x7fff) : (short) (Math.sin(2 * Math.PI * frequency * n / SAMPLE_RATE) * 8000));
		}
		return buffer.array();
	}
}
