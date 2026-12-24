package com.fadcam.vislab.audio;

import android.media.AudioFormat;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;

/**
 * A decoder's samples as the 16-bit ones the speaker and the picture take. Android 11 hands every recording over as 16-bit
 * (tested 12-23); a decoder may say otherwise (KEY_PCM_ENCODING), and read as 16-bit that would be noise.
 */
public final class PcmShorts {
    private static final int PCM_24 = 21, PCM_32 = 22;    // AudioFormat.ENCODING_PCM_24BIT_PACKED, _32BIT (API 31)

    private PcmShorts() { }

    public static int bytes(int encoding) {
        switch (encoding) {
            case AudioFormat.ENCODING_PCM_8BIT: return 1;
            case PCM_24: return 3;
            case AudioFormat.ENCODING_PCM_FLOAT:
            case PCM_32: return 4;
            default: return 2;
        }
    }

    /** {@code n} samples from {@code b} on, into {@code out}. */
    public static void read(@NonNull ByteBuffer b, int encoding, @NonNull short[] out, int n) {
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
