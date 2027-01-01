package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * Ends a piece of sound where its place on the timeline ends. Sound is stored in packets (21 ms for AAC, 26 for MP3, 100 for
 * WAV) and a cut takes the last one whole; Media3 lays pieces end to end by what they really hold, so everything after the
 * cut came later, a little more with each. For AAC the leftover was squeezed in by speeding the whole piece up, and its claps
 * ran up to 21 ms ahead of the picture (AUD-late, 12-22). A piece that is short is filled with silence by Media3 already.
 *
 * <p>The other half is in our media3 patch (tools/cloud/media3-fadcam.patch, ExoAssetLoaderAudioRenderer): a piece starts to
 * the sample too. Both or neither: with only this one, a clip split in two would skip a little at the split.</p>
 */
final class SpanEnd extends BaseAudioProcessor {
    private long spanUs;
    private long left;

    SpanEnd(long spanUs) { this.spanUs = spanUs; }

    /** The piece begins {@code us} after its place does. */
    void later(long us) { spanUs = Math.max(0, spanUs - us); }

    @NonNull
    @Override protected AudioFormat onConfigure(@NonNull AudioFormat f) { return f; }

    @Override protected void onFlush() {
        left = inputAudioFormat.sampleRate <= 0 ? 0
                : Math.round(spanUs * (double) inputAudioFormat.sampleRate / C.MICROS_PER_SECOND) * inputAudioFormat.bytesPerFrame;
    }

    @Override public void queueInput(@NonNull ByteBuffer in) {
        int n = (int) Math.min(left, in.remaining());
        if (n > 0) {
            ByteBuffer rest = in.duplicate().order(in.order());
            rest.limit(rest.position() + n);
            replaceOutputBuffer(n).put(rest).flip();
            left -= n;
        }
        in.position(in.limit());
    }
}
