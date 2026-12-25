package android.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** A made-up recording: a voice at 0-2 s and 3-6 s (a long one: 0-2 s of every 4), quiet elsewhere. */
public final class Tape {
    public static volatile Tape now;
    public static final java.util.concurrent.atomic.AtomicLong served = new java.util.concurrent.atomic.AtomicLong();
    /** The file's reader gives packets of this length; its decoder too. */
    static final int PACKET_MS = 100;
    final int rate, channels, encoding;
    final long ms;

    public Tape(int rate, int channels, int encoding, long ms) {
        this.rate = rate;
        this.channels = channels;
        this.encoding = encoding;
        this.ms = ms;
    }

    private boolean talks(long t) { return ms > 60_000 ? t % 4000 < 2000 : t < 2000 || t >= 3000 && t < 6000; }

    /** The samples from {@code fromMs} on, one packet. */
    void put(ByteBuffer b, long fromMs) {
        served.incrementAndGet();
        b.clear();
        b.order(ByteOrder.LITTLE_ENDIAN);
        long to = Math.min(ms, fromMs + PACKET_MS);
        for (long f = fromMs * rate / 1000; f < to * rate / 1000; f++) {
            long t = f * 1000 / rate;
            double v = talks(t) ? 0.5 * Math.sin(f * 2 * Math.PI * 220 / rate) : 0.001 * ((f * 7919) % 3 - 1);
            for (int c = 0; c < channels; c++) {
                switch (encoding) {
                    case AudioFormat.ENCODING_PCM_FLOAT: b.putFloat((float) v); break;
                    case AudioFormat.ENCODING_PCM_8BIT: b.put((byte) (128 + Math.round(v * 127))); break;
                    case 21: { int s = (int) Math.round(v * 8388607); b.put((byte) s).put((byte) (s >> 8)).put((byte) (s >> 16)); break; }
                    case 22: b.putInt((int) Math.round(v * 2147483647)); break;
                    default: b.putShort((short) Math.round(v * 32767));
                }
            }
        }
        b.flip();
    }
}
