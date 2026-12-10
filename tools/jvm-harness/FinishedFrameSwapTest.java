import com.fadcam.ui.faditor.compositor.FinishedFrameSwapProbe;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * STU-6a round 2: the live effect preview queues a frame to its TextureView only after the GPU
 * has finished it. Without the wait, the window's RenderThread latched each effect frame while
 * the effect chain was still running and the whole UI frame waited on its fence (Note 9 queue
 * 33: UI frames 35-60% janky with an effect against 4.9% without, though the GL thread's own
 * draw-and-swap was ~2 ms). The order is checked on the real class through a probe; the view's
 * wiring is checked in its source.
 */
public class FinishedFrameSwapTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        // 1. finish, then swap, every frame; the GPU time is measured across the finish.
        List<String> calls = new ArrayList<>();
        long[] clock = {1_000L};
        FinishedFrameSwapProbe p = new FinishedFrameSwapProbe(calls, clock, 12_000_000L);
        boolean ok = p.swap(clock) & p.swap(clock);
        check(ok, "the swap's own result comes back");
        check(calls.equals(List.of("finish", "swap", "finish", "swap")),
                "each frame waits for the GPU before it is swapped " + calls);
        check(p.avgWaitNs() == 12_000_000L && p.maxWaitNs() == 12_000_000L,
                "the GPU wait is measured (avg " + p.avgWaitNs() / 1_000_000L + " ms)");

        // 2. The view presents through it: no bare eglSwapBuffers in drawFrame, glFinish behind the gate.
        String v = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/FxPreviewTextureView.java")),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int df = v.indexOf("private void drawFrame()");
        int end = df < 0 ? -1 : v.indexOf("\n    }\n", df);
        String body = df < 0 || end < 0 ? "" : v.substring(df, end);
        check(body.contains("finishedSwap.swap("), "drawFrame() presents through FinishedFrameSwap");
        check(!body.contains("EGL14.eglSwapBuffers("), "drawFrame() has no swap of its own that skips the wait");
        int gate = v.indexOf("new FinishedFrameSwap(new FinishedFrameSwap.Gl()");
        String g = gate < 0 ? "" : v.substring(gate, Math.min(v.length(), gate + 400));
        check(g.contains("GLES20.glFinish()") && g.contains("EGL14.eglSwapBuffers(eglDisplay, eglSurface)"),
                "the view's gate finishes with glFinish and swaps its own surface");
        check(v.split("EGL14\\.eglSwapBuffers\\(", -1).length - 1 == 1,
                "the gate is the view's only eglSwapBuffers");

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
