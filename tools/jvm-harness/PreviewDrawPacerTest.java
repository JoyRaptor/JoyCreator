import com.fadcam.ui.faditor.compositor.PreviewDrawPacerProbe;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.PriorityQueue;

/**
 * STU-6a: the live effect preview draws once per decoder frame while playing, not once per
 * decoder frame PLUS once or twice per playhead tick (Note 9 queue 31: ~55 draws a second for a
 * 30 fps clip, every extra one a full-resolution effect chain the UI's RenderThread then waited
 * on). A state change while paused still draws at once, and one made as playback stops still
 * shows. Simulated time; the pacer is the real class, reached through a same-package probe.
 */
public class PreviewDrawPacerTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    /** A tiny event loop standing in for the GL thread's Handler, in simulated nanoseconds. */
    static final class Sim {
        final PreviewDrawPacerProbe pacer = new PreviewDrawPacerProbe();
        final PriorityQueue<long[]> checks = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        int draws;
        long owedSinceNs = -1;   // first un-drawn state change
        long worstLagNs;

        void draw(long now) {
            pacer.onDrawStart();
            draws++;
            if (owedSinceNs >= 0) worstLagNs = Math.max(worstLagNs, now - owedSinceNs);
            owedSinceNs = -1;
        }

        void runChecksUpTo(long now) {
            while (!checks.isEmpty() && checks.peek()[0] <= now) {
                long at = checks.poll()[0];
                long r = pacer.onCheck(at);
                if (r == 0L) draw(at);
                else if (r > 0L) checks.add(new long[]{at + r});
            }
        }

        void decoderFrame(long now) {
            runChecksUpTo(now);
            pacer.onDecoderFrame(now);
            draw(now);
        }

        void stateChange(long now) {
            runChecksUpTo(now);
            if (owedSinceNs < 0) owedSinceNs = now;
            long r = pacer.onStateChange(now);
            if (r == 0L) draw(now);
            else if (r > 0L) checks.add(new long[]{now + r});
        }
    }

    static final long MS = 1_000_000L;

    public static void main(String[] args) throws Exception {
        // 1. Playing: a 30 fps decoder for 10 s, the playhead tick at ~16 Hz pushing two setters.
        Sim s = new Sim();
        long frame = 33_333_333L, tick = 62 * MS, end = 10_000 * MS;
        long nf = 0, nt = 7 * MS;
        while (nf <= end || nt <= end) {
            if (nf <= nt) { s.decoderFrame(nf); nf += frame; }
            else { s.stateChange(nt); s.stateChange(nt + 3 * MS); nt += tick; }
        }
        int decoderFrames = (int) (end / frame) + 1;
        check(s.draws <= decoderFrames + 1,
                "playing 30 fps for 10 s draws once per decoder frame (" + s.draws + " draws, "
                        + decoderFrames + " frames)");
        check(s.worstLagNs <= frame + MS,
                "a state change while playing shows by the next frame (worst " + s.worstLagNs / MS + " ms)");

        // 2. Paused (no decoder frames): every state change draws at once, as before.
        Sim p = new Sim();
        for (int i = 0; i < 20; i++) p.stateChange(i * 16 * MS);
        check(p.draws == 20, "paused: each state change draws immediately (" + p.draws + " of 20)");
        check(p.worstLagNs == 0, "paused: no lag");

        // 3. Playback stops: the last change, made 10 ms after the last frame, still shows.
        Sim q = new Sim();
        for (int i = 0; i < 30; i++) q.decoderFrame(i * frame);
        long last = 29 * frame;
        q.stateChange(last + 10 * MS);
        int before = q.draws;
        q.runChecksUpTo(last + 200 * MS);
        check(q.draws == before + 1, "a change just after the last frame is drawn by the check");
        check(q.worstLagNs <= 80 * MS, "...within the live window (" + q.worstLagNs / MS + " ms)");
        // and once the window has passed, a change draws at once again
        int b2 = q.draws;
        q.stateChange(last + 300 * MS);
        check(q.draws == b2 + 1, "after the frames stop, a change draws at once");

        // 4. The view is wired through it: decoder frames and PiP frames are frames, setters pace.
        String v = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/compositor/FxPreviewTextureView.java")),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int ofa = v.indexOf("public void onFrameAvailable(SurfaceTexture st)");
        check(ofa > 0 && v.substring(ofa, v.indexOf('}', ofa)).contains("frameArrived()"),
                "FxPreviewTextureView.onFrameAvailable draws through frameArrived()");
        check(v.contains("pipHasFrame[s] = true;\n                frameArrived();"),
                "a PiP decoder frame is a frame too");
        int rf = v.indexOf("public void requestFrame()");
        check(rf > 0 && v.substring(rf, v.indexOf("\n    }", rf)).contains("drawPacer.onStateChange"),
                "requestFrame() asks the pacer");
        int df = v.indexOf("private void drawFrame()");
        check(df > 0 && v.substring(df, df + 400).contains("drawPacer.onDrawStart()"),
                "drawFrame() tells the pacer the state is in this draw");

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
