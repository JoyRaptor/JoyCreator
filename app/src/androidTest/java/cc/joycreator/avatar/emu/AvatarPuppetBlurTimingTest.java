package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.ui.SolverStage;

/**
 * W1-P055: what live motion blur on the puppet costs. The room is driven with a puppet swinging fast (the root swept to and fro every
 * frame), with the blur off, then on, and each run logs one line: {@code puppet blur: off|on ...} with the frames the GPU thread
 * drew in 6 s, the CPU time the character's drawing took per frame, how many extra poses were laid and how fast the app allocated.
 * <p>Judged (12-11, the blur ships ON): a fresh room has it on (the Menu's tick ticked); "on" lays faint poses on the fast swing;
 * "on" draws at least 85% of the frames "off" draws; "on" allocates no more than 0.5 MB/s above "off" (its poses, pieces and
 * vertex lists are refilled each frame, not made anew). The emulator's speed is not the phone's: the Note 9 entry gives the
 * floor.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarPuppetBlurTimingTest {

    @Test
    public void puppetBlurCost() throws Exception {
        ActivityScenario<AvatarRoomActivity> s = ActivityScenario.launch(AvatarRoomActivity.class);
        try {
            AvatarRoomActivity a = room();
            Emu.sleep(5000);
            SolverStage st = find(a.getWindow().getDecorView());
            if (st == null) throw new AssertionError("no GPU stage in the room");
            check(st.motionBlur() && a.puppetBlur(), "a fresh room has the puppet's motion blur on (stage " + st.motionBlur() + ", Menu tick " + a.puppetBlur() + ")");
            // A warm-up window first, not judged: on the Note 9 (queue p055, 12-11) the first 6 s read 0.8 MB/s and every later one about
            // 3 MB/s whatever the blur did (the room's own churn starts a few seconds in), so the first "off" made "on" look 2 MB/s dearer.
            run(st, false);
            runs = 0;
            log.append("(the window above was a warm-up, not judged)\n");
            run(st, false);
            run(st, true);
            run(st, false);
            run(st, true);
            double offF = (fr[0] + fr[2]) / 2.0, onF = (fr[1] + fr[3]) / 2.0;
            double offA = (al[0] + al[2]) / 2.0, onA = (al[1] + al[3]) / 2.0;
            check(gh[0] == 0 && gh[2] == 0, "off: none");
            if (offF / 6.0 < 40) {
                // The blur sheds itself under 30 frames a second (PuppetBlur.VERY_SLOW_FRAME_S): on a device this slow (the cloud
                // emulator's software GPU draws about 7) it barely runs, so its cost cannot be judged here. The Note 9 entry judges it.
                log.append(String.format(Locale.ROOT, "LOOK  too slow to judge the blur's cost here: %.1f frames/s off (the blur sheds itself under 30)%n", offF / 6.0));
            } else {
                check(gh[1] >= 1 && gh[3] >= 1, "on: the fast swing lays faint poses (max " + gh[1] + ", " + gh[3] + ")");
                check(onF >= 0.85 * offF, String.format(Locale.ROOT, "on keeps the frame rate: %.1f vs %.1f frames/s off", onF / 6.0, offF / 6.0));
                check(onA <= offA + 0.5, String.format(Locale.ROOT, "on is cheap: %.2f MB/s allocated vs %.2f off", onA, offA));
            }
            st.setMotionBlur(true);
        } finally {
            Log.i(Emu.TAG, "puppet blur\n" + log);
            Emu.closeSoon(s, 15000);
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    private static final StringBuilder log = new StringBuilder();
    private static int fails, runs;
    private static final int[] fr = new int[4], gh = new int[4];
    private static final double[] al = new double[4];

    private static void check(boolean ok, String what) {
        if (!ok) fails++;
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        log.append(line).append('\n');
        Log.i(Emu.TAG, line);
    }

    private static void run(SolverStage st, boolean on) {
        st.setMotionBlur(on);
        Emu.sleep(500);
        st.blurDrawNs = 0;
        st.blurFrames = 0;
        st.blurTiming = true;
        long b0 = Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
        long start = System.currentTimeMillis();
        int driven = 0, maxGhosts = 0;
        long ghostSum = 0, samples = 0;
        while (System.currentTimeMillis() - start < 6000) {
            double t = (System.currentTimeMillis() - start) / 1000.0;
            Signals sig = new Signals();
            sig.rootX = 70 * Math.sin(t * 9.0);                 // a fast swing: tens of pixels a frame
            sig.t = t;
            st.frame(sig, true, 1 / 60.0, 1f, 0f, 0f);
            driven++;
            Emu.sleep(16);
            int g = st.blurGhosts;
            maxGhosts = Math.max(maxGhosts, g);
            ghostSum += g;
            samples++;
        }
        st.blurTiming = false;
        double mbs = (Long.parseLong(android.os.Debug.getRuntimeStat("art.gc.bytes-allocated")) - b0) / 1e6 / ((System.currentTimeMillis() - start) / 1000.0);
        int frames = st.blurFrames;
        if (runs < 4) { fr[runs] = frames; gh[runs] = maxGhosts; al[runs] = mbs; runs++; }
        double cpuMs = frames == 0 ? 0 : st.blurDrawNs / 1e6 / frames;
        Log.i(Emu.TAG, String.format(Locale.ROOT, "puppet blur: %s drawn=%d of %d driven (%.1f per s) cpu=%.2f ms/frame ghosts max=%d mean=%.2f alloc=%.2f MB/s",
                on ? "on" : "off", frames, driven, frames / 6.0, cpuMs, maxGhosts, samples == 0 ? 0 : (double) ghostSum / samples, mbs));
        log.append(String.format(Locale.ROOT, "%s: %d frames, cpu %.2f ms/frame, ghosts max %d, %.2f MB/s%n", on ? "on " : "off", frames, cpuMs, maxGhosts, mbs));
    }

    private static SolverStage find(View v) {
        if (v instanceof SolverStage) return (SolverStage) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                SolverStage f = find(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    private static AvatarRoomActivity room() {
        long end = System.currentTimeMillis() + 120000;
        while (System.currentTimeMillis() < end) {
            android.app.Activity a = Emu.resumed();
            if (a instanceof AvatarRoomActivity) return (AvatarRoomActivity) a;
            Emu.sleep(200);
        }
        throw new AssertionError("the room did not come up");
    }
}
