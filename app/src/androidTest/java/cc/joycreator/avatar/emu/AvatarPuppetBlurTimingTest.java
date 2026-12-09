package cc.joycreator.avatar.emu;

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
 * drew in 6 s, the CPU time the character's drawing took per frame and how many extra poses were laid. Logged, never judged: the
 * emulator's speed is not the phone's; the Note 9's numbers are the ones that count (a run counts only if "on" laid ghosts).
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
            run(st, false);
            run(st, true);
            run(st, false);
            run(st, true);
            st.setMotionBlur(false);
        } finally {
            Emu.closeSoon(s, 15000);
        }
    }

    private static void run(SolverStage st, boolean on) {
        st.setMotionBlur(on);
        Emu.sleep(500);
        st.blurDrawNs = 0;
        st.blurFrames = 0;
        st.blurTiming = true;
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
        int frames = st.blurFrames;
        double cpuMs = frames == 0 ? 0 : st.blurDrawNs / 1e6 / frames;
        Log.i(Emu.TAG, String.format(Locale.ROOT, "puppet blur: %s drawn=%d of %d driven (%.1f per s) cpu=%.2f ms/frame ghosts max=%d mean=%.2f",
                on ? "on" : "off", frames, driven, frames / 6.0, cpuMs, maxGhosts, samples == 0 ? 0 : (double) ghostSum / samples));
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
