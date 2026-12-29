package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.GlObjectsProvider;
import androidx.media3.common.GlTextureInfo;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlUtil;
import androidx.media3.effect.GlShaderProgram;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.lane.LaneCompositor;

import java.util.concurrent.Executor;

/**
 * A slowed piece's pictures at their places ({@link SpeedFromCutEffect}), each shown again until the next one. At a quarter
 * of the speed a film of 30 pictures a second has 7.5 left, and everything drawn over it later in the chain (a blend into
 * the next clip, a fade, a title coming in) had only those steps to move in, while the preview is smooth.
 *
 * <p>The picture in hand is copied, so the one before this in the chain gets its texture back at once: it may have only
 * one. How often a picture is shown is known when the next one comes, for the last one from where the piece ends.</p>
 */
final class HeldPicturesProgram implements GlShaderProgram {
    /** No picture stands longer than this: as smooth as a film of 24 pictures a second, which is left as it is. */
    static final long LONGEST_US = 42_000L;
    /** A recording that stands still for minutes is not turned into thousands of pictures. */
    private static final long MOST = 1000;

    private final float speed;
    private final long cutUs, lastsUs;
    private final LaneCompositor copy = new LaneCompositor();

    private InputListener input = new InputListener() {};
    private OutputListener output = new OutputListener() {};
    private Executor errorExecutor = Runnable::run;
    private ErrorListener errors = problem -> FLog.e("HeldPictures", "Slowed piece failed", problem);

    private GlTextureInfo held;
    private boolean holding, outputInUse, readyGiven;
    private long firstUs = C.TIME_UNSET, originUs, heldUs;
    /** The held picture is shown {@link #times} times in {@link #gapUs}; {@link #shown} of them are done. */
    private long gapUs, times, shown;
    private boolean gapKnown;
    private GlTextureInfo waiting;
    private long waitingUs;
    /** The stream has ended; {@link #oneMore}: with a picture of it still waiting. */
    private boolean ending, oneMore;

    HeldPicturesProgram(float speed, long cutUs, long lastsUs) {
        this.speed = speed;
        this.cutUs = cutUs;
        this.lastsUs = lastsUs;
    }

    /** How many times a picture is shown when the next is {@code gapUs} later. */
    static long timesIn(long gapUs) {
        return Math.max(1, Math.min(MOST, (gapUs + LONGEST_US - 1) / LONGEST_US));
    }

    @Override public void setInputListener(@NonNull InputListener listener) {
        input = listener;
        readyGiven = false;
        ready();
    }

    @Override public void setOutputListener(@NonNull OutputListener listener) { output = listener; }

    @Override public void setErrorListener(@NonNull Executor executor, @NonNull ErrorListener listener) {
        errorExecutor = executor;
        errors = listener;
    }

    @Override public void queueInputFrame(@NonNull GlObjectsProvider gl, @NonNull GlTextureInfo in, long frameUs) {
        readyGiven = false;
        waiting = in;
        waitingUs = frameUs;
        if (!outputInUse) next();
    }

    @Override public void releaseOutputFrame(@NonNull GlTextureInfo texture) {
        if (!outputInUse) return;
        outputInUse = false;
        next();
    }

    @Override public void signalEndOfCurrentInputStream() {
        ending = true;
        oneMore = waiting != null;
        if (!outputInUse) next();
    }

    /** With no picture out: the next one there is to show, or ready for another. */
    private void next() {
        try {
            if (showAgain()) return;
            if (ending && !oneMore) {
                if (holding && !gapKnown) {
                    stands(originUs + lastsUs);
                    if (showAgain()) return;
                }
                ending = holding = gapKnown = false;
                firstUs = C.TIME_UNSET;
                output.onCurrentOutputStreamEnded();
            }
            if (waiting == null) {
                ready();
                return;
            }
            if (firstUs == C.TIME_UNSET) {
                firstUs = waitingUs;
                originUs = SpeedFromCutEffect.originUs(cutUs, waitingUs);
            }
            long at = SpeedFromCutEffect.placeUs(originUs, firstUs, waitingUs, speed);
            if (holding && !gapKnown) {
                stands(at);
                if (showAgain()) return;
            }
            take(at);
        } catch (GlUtil.GlException | RuntimeException problem) {
            errorExecutor.execute(() -> errors.onError(VideoFrameProcessingException.from(problem)));
        }
    }

    private void stands(long untilUs) {
        gapUs = untilUs - heldUs;
        times = timesIn(gapUs);
        shown = 1;
        gapKnown = true;
    }

    private boolean showAgain() {
        if (!gapKnown || shown >= times) return false;
        show(heldUs + gapUs * shown++ / times);
        return true;
    }

    private void take(long atUs) throws GlUtil.GlException {
        GlTextureInfo in = waiting;
        if (held == null || held.width != in.width || held.height != in.height) {
            if (held != null) held.release();
            held = null;
            copy.configure(in.width, in.height);
            int texture = GlUtil.createTexture(in.width, in.height, false);
            held = new GlTextureInfo(texture, GlUtil.createFboForTexture(texture), C.INDEX_UNSET, in.width, in.height);
        }
        copy.drawCopy(in.texId, held.fboId);
        waiting = null;
        oneMore = gapKnown = false;
        holding = true;
        heldUs = atUs;
        input.onInputFrameProcessed(in);
        show(atUs);
    }

    private void show(long atUs) {
        outputInUse = true;
        output.onOutputFrameAvailable(held, atUs);
    }

    private void ready() {
        if (readyGiven) return;
        readyGiven = true;
        input.onReadyToAcceptInputFrame();
    }

    @Override public void flush() {
        holding = outputInUse = ending = oneMore = gapKnown = readyGiven = false;
        waiting = null;
        firstUs = C.TIME_UNSET;
        input.onFlush();
        ready();
    }

    @Override public void release() throws VideoFrameProcessingException {
        try {
            if (held != null) held.release();
            held = null;
            copy.release();
        } catch (GlUtil.GlException problem) {
            throw VideoFrameProcessingException.from(problem);
        }
    }
}
