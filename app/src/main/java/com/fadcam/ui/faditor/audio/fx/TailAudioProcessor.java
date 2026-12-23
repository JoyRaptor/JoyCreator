package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * A sound step that still has something to say when its sound ends (the end of an echo, a resampler's last sample).
 *
 * <p>Media3 announces the end while what the step gave out last may not be read yet, and {@link #replaceOutputBuffer} hands
 * out that same memory again: written to in {@link #onQueueEndOfStream}, it wiped up to a packet of sound at the end of the
 * piece (AUD-late, 12-22: every 44.1 kHz clip lost up to 16 ms, and what came after it was that much early). So the end goes
 * into memory of its own, and comes out after the rest.
 */
public abstract class TailAudioProcessor extends BaseAudioProcessor {
    private ByteBuffer end;

    /** Room for the last {@code size} bytes, in place of {@link #replaceOutputBuffer}, for {@link #onQueueEndOfStream} only. */
    protected final ByteBuffer endBuffer(int size) {
        end = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        return end;
    }

    @Override public ByteBuffer getOutput() {
        ByteBuffer b = super.getOutput();
        if (b.hasRemaining() || end == null) return b;
        b = end;
        end = null;
        return b;
    }

    @Override public boolean isEnded() { return super.isEnded() && end == null; }

    @Override protected void onFlush() { end = null; }

    @Override protected void onReset() { end = null; }
}
