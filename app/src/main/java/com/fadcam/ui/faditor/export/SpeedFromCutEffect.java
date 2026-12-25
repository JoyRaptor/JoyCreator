package com.fadcam.ui.faditor.export;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.GlObjectsProvider;
import androidx.media3.common.GlTextureInfo;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;
import androidx.media3.effect.PassthroughShaderProgram;
import androidx.media3.effect.SpeedChangeEffect;

import com.fadcam.ui.faditor.model.PreviewClock;

/**
 * A piece's speed, counted from its CUT (AUD-slow). Media3's {@link SpeedChangeEffect} counts from the piece's first
 * frame, but a cut mostly falls between two frames: the bit of film between the cut and that first frame then plays at
 * normal speed, and the whole piece shows its picture early by it (up to 33 ms at half speed, 100 ms at a quarter, for a
 * film of 30 frames a second), while the sound is in its place.
 *
 * <p>The first frame of a slowed piece stays where it is, so the cut itself is not late and the piece before it does not
 * linger; every frame after it is where the cut says.</p>
 */
final class SpeedFromCutEffect implements GlEffect {
    /** A first frame further than this from the expected cut is not a gap between two frames: count from the frame, as Media3 does. */
    private static final long FARTHEST_US = 1_000_000L;

    final float speed;
    private final long cutUs, lastsUs;

    /**
     * @param cutMs where the piece begins on the export's clock
     * @param lastsMs how long it plays there
     */
    SpeedFromCutEffect(float speed, long cutMs, long lastsMs) {
        this.speed = speed;
        this.cutUs = cutMs * 1000L;
        this.lastsUs = lastsMs * 1000L;
    }

    /** Where the speed is counted from, for a piece that should begin at {@code cutUs} and whose first frame is at {@code firstUs}. */
    static long originUs(long cutUs, long firstUs) {
        long gap = firstUs - cutUs;
        return gap > 0 && gap <= FARTHEST_US ? cutUs : firstUs;
    }

    /** When the frame at {@code frameUs} is shown. */
    static long placeUs(long originUs, long firstUs, long frameUs, float speed) {
        long at = originUs + PreviewClock.editorSpanRound(speed, frameUs - originUs);   // a span is a span, in us as in ms
        return frameUs == firstUs ? Math.min(firstUs, at) : at;
    }

    @NonNull
    @Override
    public GlShaderProgram toGlShaderProgram(@NonNull Context context, boolean useHdr) {
        return speed < 1f && !useHdr ? new HeldPicturesProgram(speed, cutUs, lastsUs) : new Program(speed, cutUs);
    }

    @Override
    public long getDurationAfterEffectApplied(long durationUs) {
        return new SpeedChangeEffect(speed).getDurationAfterEffectApplied(durationUs);
    }

    private static final class Program extends PassthroughShaderProgram {
        private final float speed;
        private final long cutUs;
        private long firstUs = C.TIME_UNSET, originUs;

        Program(float speed, long cutUs) {
            this.speed = speed;
            this.cutUs = cutUs;
        }

        @Override
        public void queueInputFrame(@NonNull GlObjectsProvider gl, @NonNull GlTextureInfo in, long frameUs) {
            if (firstUs == C.TIME_UNSET) {
                firstUs = frameUs;
                originUs = originUs(cutUs, frameUs);
            }
            super.queueInputFrame(gl, in, placeUs(originUs, firstUs, frameUs, speed));
        }

        @Override
        public void signalEndOfCurrentInputStream() {
            super.signalEndOfCurrentInputStream();
            firstUs = C.TIME_UNSET;
        }
    }
}
