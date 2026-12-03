package com.fadcam.ui.faditor.gif;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure timing rules for a GIF that was imported as an ordinary sprite clip. Feeds the existing sprite weights/fps
 * (SequenceTiming): the GIF's delays become per-frame weights and a default frame rate.
 * Range = a frame range [in, out] (inclusive); its time length is count / fps.
 */
public final class GifClipTiming {
    private GifClipTiming() {}

    public static final float MIN_FPS = 1f, MAX_FPS = 60f;

    /** Default frame rate: the GIF's shortest delay is one tick. */
    public static float defaultFps(List<Integer> delaysMs) {
        int base = baseMs(delaysMs);
        return clampFps(1000f / base);
    }

    /** Weight per frame = how many ticks (shortest delay) it holds, so uneven GIF timing survives. */
    public static List<Integer> weights(List<Integer> delaysMs) {
        int base = baseMs(delaysMs);
        List<Integer> w = new ArrayList<>();
        for (int d : delaysMs) w.add(Math.max(1, Math.round(d / (float) base)));
        return w;
    }

    private static int baseMs(List<Integer> delaysMs) {
        int m = Integer.MAX_VALUE;
        for (int d : delaysMs) m = Math.min(m, Math.max(GifDecoder.MIN_DELAY_MS, d));
        return m == Integer.MAX_VALUE ? GifDecoder.DEFAULT_DELAY_MS : m;
    }

    public static float clampFps(float f) { return Math.max(MIN_FPS, Math.min(MAX_FPS, f)); }

    /** A clip's frame range and rate. Immutable; every edit returns a new one (one undo step each). */
    public static final class Clip {
        public final int frameCount, inFrame, outFrame;
        public final float fps;
        public final boolean fpsLocked;
        public final long startMs;

        public Clip(int frameCount, int inFrame, int outFrame, float fps, boolean fpsLocked, long startMs) {
            this.frameCount = Math.max(1, frameCount);
            int i = Math.max(0, Math.min(this.frameCount - 1, inFrame));
            int o = Math.max(i, Math.min(this.frameCount - 1, outFrame));
            this.inFrame = i; this.outFrame = o;
            this.fps = clampFps(fps); this.fpsLocked = fpsLocked; this.startMs = startMs;
        }

        public static Clip whole(int frameCount, float fps, long startMs) {
            return new Clip(frameCount, 0, frameCount - 1, fps, false, startMs);
        }

        public int rangeFrames() { return outFrame - inFrame + 1; }
        /** Time length of the range at this rate. */
        public long lengthMs() { return Math.round(rangeFrames() * 1000.0 / fps); }
        public long endMs() { return startMs + lengthMs(); }

        /** Changing the rate keeps the frame range, so the time length shrinks or grows; the start stays put. */
        public Clip withFps(float f) { return new Clip(frameCount, inFrame, outFrame, f, fpsLocked, startMs); }
        public Clip withLock(boolean l) { return new Clip(frameCount, inFrame, outFrame, fps, l, startMs); }

        /** Carets: set the in / out frame. Time start moves with the in caret so frames keep their times. */
        public Clip withIn(int f) {
            int ni = Math.max(0, Math.min(outFrame, f));
            long ns = startMs + Math.round((ni - inFrame) * 1000.0 / fps);
            return new Clip(frameCount, ni, outFrame, fps, fpsLocked, ns);
        }
        public Clip withOut(int f) { return new Clip(frameCount, inFrame, Math.max(inFrame, f), fps, fpsLocked, startMs); }

        /**
         * Drag a caret by a number of frames. With the rate locked, start and end move together (the range slides
         * along the frames, same length); unlocked, only the dragged caret moves.
         */
        public Clip dragIn(int deltaFrames) {
            if (!fpsLocked) return withIn(inFrame + deltaFrames);
            return slide(deltaFrames);
        }
        public Clip dragOut(int deltaFrames) {
            if (!fpsLocked) return withOut(outFrame + deltaFrames);
            return slide(deltaFrames);
        }
        private Clip slide(int d) {
            int n = rangeFrames();
            int ni = Math.max(0, Math.min(frameCount - n, inFrame + d));
            return new Clip(frameCount, ni, ni + n - 1, fps, true, startMs);
        }

        /** Checker flags: start here / end here / expand to the whole range. [t] is a timeline time. */
        public Clip startHere(long t) { return withIn(frameAt(t)); }
        public Clip endHere(long t) { return withOut(frameAt(t)); }
        public Clip expandAll() { return new Clip(frameCount, 0, frameCount - 1, fps, fpsLocked, startMs - Math.round(inFrame * 1000.0 / fps)); }

        /** Source frame shown at timeline time t (clamped to the range), forward loop. */
        public int frameAt(long t) {
            long k = (long) Math.floor((t - startMs) * fps / 1000.0);
            return inFrame + (int) Math.max(0, Math.min(rangeFrames() - 1, k));
        }

        /** Looped / ping-pong frame at time t, for preview and export alike. */
        public int loopFrameAt(long t, boolean pingPong) {
            int n = rangeFrames();
            long k = Math.max(0, (long) Math.floor((t - startMs) * fps / 1000.0));
            if (n == 1) return inFrame;
            if (!pingPong) return inFrame + (int) (k % n);
            long period = 2L * n - 2;
            long m = k % period;
            return inFrame + (int) (m < n ? m : period - m);
        }
    }
}
