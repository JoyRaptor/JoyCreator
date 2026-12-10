package com.fadcam.ui.faditor.compositor;

/**
 * STU-6a round 2: {@link FxPreviewTextureView} hands the TextureView only FINISHED frames. The
 * GL thread waits for its own GPU work ({@code glFinish}) before {@code eglSwapBuffers}, so the
 * buffer the window's RenderThread latches is already drawn.
 *
 * <p>Why: a swap queues the buffer at once, with the effect chain still running on the GPU, and
 * the TextureView latches it at the window's next frame. The window's frame then has to wait for
 * that buffer's fence: the whole UI frame (timeline, buttons, everything) becomes as late as the
 * effect's GPU time. Round one halved the draws (30 a second for a 30 fps clip) and the GL
 * thread's draw-and-swap fell to about 2 ms, but that 2 ms is only the CPU issuing the work;
 * nothing held a frame back until the GPU had drawn it any more. Note 9 queue 33 (12-10): UI
 * frames 51-60% janky with Steamed Glass, Caustics, Stained Glass against 4.9% with no effect,
 * the window's dequeueBuffer up to 9.8 ms and its sync start 8-16 ms behind. Stained Glass, the
 * heaviest per frame on the GPU, got worse (40% to 60%): before round one the GL thread blocked
 * in its own swap (5.5 ms a draw) which throttled it behind the RenderThread; with that gone,
 * every one of its frames reached the window unfinished.</p>
 *
 * <p>Waiting here costs the GL thread its own GPU time (it has a whole video frame for it) and
 * nothing on screen: the window keeps showing the previous finished frame until this one is
 * done, which is when it could have shown it anyway. Every frame's pixels are unchanged.</p>
 *
 * <p>Pure Java with the GL calls behind {@link Gl}, so the JVM harness can check the order
 * ({@code tools/jvm-harness/FinishedFrameSwapTest.java}). GL thread only.</p>
 */
final class FinishedFrameSwap {
    /** The two GL calls, in the order {@link #swap} makes them. */
    interface Gl {
        /** Block until every GL command issued so far has finished on the GPU. */
        void finish();
        /** Queue the finished frame to the TextureView. */
        boolean swap();
    }

    private final Gl gl;
    private long waits;
    private long totalWaitNs;
    private long maxWaitNs;

    FinishedFrameSwap(Gl gl) { this.gl = gl; }

    /**
     * Wait for the GPU, then swap. {@code clock} is read before and after the wait (System::nanoTime
     * on the device) so the GLPilot line can show how long the effect chain took on the GPU.
     */
    boolean swap(java.util.function.LongSupplier clock) {
        long t0 = clock.getAsLong();
        gl.finish();
        long w = clock.getAsLong() - t0;
        waits++;
        totalWaitNs += w;
        if (w > maxWaitNs) maxWaitNs = w;
        return gl.swap();
    }

    /** Mean GPU wait per swap so far, in ns (0 before the first). */
    long avgWaitNs() { return waits == 0 ? 0 : totalWaitNs / waits; }

    long maxWaitNs() { return maxWaitNs; }
}
