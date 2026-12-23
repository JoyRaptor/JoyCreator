package com.fadcam.vislab.audio;

import android.media.AudioFormat;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;

/**
 * A decoder's samples as the 16-bit ones the speaker and the picture take. A 24-bit, 32-bit or float recording comes out of
 * the decoder as it is; read as 16-bit it was loud noise at the wrong speed.
 */
final class PcmShorts {
    private static final int PCM_24 = 21, PCM_32 = 22;    // AudioFormat.ENCODING_PCM_24BIT_PACKED, _32BIT (API 31)

    private PcmShorts() { }

    static int bytes(int encoding) {
        switch (encoding) {
            case AudioFormat.ENCODING_PCM_8BIT: return 1;
            case PCM_24: return 3;
            case AudioFormat.ENCODING_PCM_FLOAT:
            case PCM_32: return 4;
            default: return 2;
        }
    }

    /** {@code n} samples from {@code b} on, into {@code out}. */
    static void read(@NonNull ByteBuffer b, int encoding, @NonNull short[] out, int n) {
        switch (encoding) {
            case AudioFormat.ENCODING_PCM_FLOAT:
                for (int i = 0; i < n; i++) out[i] = (short) Math.round(Math.max(-1f, Math.min(1f, b.getFloat())) * 32767f);
                break;
            case PCM_32:
                for (int i = 0; i < n; i++) out[i] = (short) (b.getInt() >> 16);
                break;
            case PCM_24:
                for (int i = 0; i < n; i++) {
                    b.get();                              // the finest eight bits (a phone's bytes run small to large)
                    out[i] = b.getShort();
                }
                break;
            case AudioFormat.ENCODING_PCM_8BIT:
                for (int i = 0; i < n; i++) out[i] = (short) (((b.get() & 0xFF) - 128) << 8);
                break;
            default:
                b.asShortBuffer().get(out, 0, n);
        }
    }
}
