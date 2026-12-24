package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;

/** The messy film, untouched, comes out of the exporter: whole, and with one kind of thing left out at a time, so a stall says what causes it. */
@RunWith(AndroidJUnit4.class)
public final class StudioMessyExportTest {
    private interface Less { void of(Timeline tl); }

    @Test public void whole() throws Exception { exports("whole", tl -> { }); }
    @Test public void withoutSounds() throws Exception { exports("no sounds", tl -> { for (Object s : new ArrayList<>(tl.getAudioClips())) tl.removeAudioClip((com.fadcam.ui.faditor.model.AudioClip) s); }); }
    @Test public void withoutLayers() throws Exception { exports("no layers", tl -> { for (Object c : new ArrayList<>(tl.getOverlayClips())) tl.removeOverlayClip((com.fadcam.ui.faditor.model.Clip) c); }); }
    @Test public void withoutEffects() throws Exception { exports("no effects", tl -> { for (Object l : new ArrayList<>(tl.getAdjustmentLayers())) tl.removeAdjustmentLayer((com.fadcam.ui.faditor.model.AdjustmentLayer) l); }); }
    @Test public void withoutTransitions() throws Exception { exports("no transitions", tl -> tl.restoreTransitions(new ArrayList<>())); }

    @Test public void wholeAtOneSpeed() throws Exception { exports("whole, all at one speed", tl -> { for (com.fadcam.ui.faditor.model.Clip c : tl.getClips()) c.setSpeedMultiplier(1f); }); }
    @Test public void slowOnly() throws Exception { exports("a slow clip", tl -> only(tl, 0.5f, false)); }
    @Test public void normalOnly() throws Exception { exports("a clip at its own speed", tl -> only(tl, 1f, false)); }
    @Test public void fastOnly() throws Exception { exports("a fast clip", tl -> only(tl, 2f, false)); }
    @Test public void slowMuted() throws Exception { exports("a slow clip, muted", tl -> only(tl, 0.5f, true)); }

    /** A still, the filmed clip, a still; nothing else. */
    private static void only(Timeline tl, float speed, boolean muted) {
        tl.restoreTransitions(new ArrayList<>());
        for (Object s : new ArrayList<>(tl.getAudioClips())) tl.removeAudioClip((com.fadcam.ui.faditor.model.AudioClip) s);
        for (Object c : new ArrayList<>(tl.getOverlayClips())) tl.removeOverlayClip((com.fadcam.ui.faditor.model.Clip) c);
        for (Object l : new ArrayList<>(tl.getAdjustmentLayers())) tl.removeAdjustmentLayer((com.fadcam.ui.faditor.model.AdjustmentLayer) l);
        while (tl.getClipCount() > 7) tl.removeClip(7);
        for (int i = 0; i < 4; i++) tl.removeClip(0);
        tl.getClip(1).setSpeedMultiplier(speed);
        tl.getClip(1).setAudioMuted(muted);
    }

    private static void exports(String what, Less less) throws Exception {
        for (String at : new String[]{"effect", "common.util"}) {      // a stall then says how far each track got
            try { Class.forName("androidx.media3." + at + ".DebugTraceUtil").getField("enableTracing").setBoolean(null, true); }
            catch (ReflectiveOperationException e) { MotionEmu.log("INFO  no trace in " + at); }
        }
        FaditorProject p = StudioMessyFilmTest.film(false, false);
        less.of(p.getTimeline());
        long from = SystemClock.elapsedRealtime();
        String said = "exported";
        try {
            java.io.File out = KeyframesFilmTest.export(MotionEmu.ins().getTargetContext(), p);
            if (!out.delete()) said = "exported, not cleaned up";
        } catch (Exception | AssertionError e) {
            said = "" + e;
            for (Throwable t = e; t != null; t = t.getCause()) {
                String m = "" + t.getMessage();
                for (int i = 0; m.contains("DebugTrace") && i < m.length(); i += 900) MotionEmu.log("TRACE " + m.substring(i, Math.min(m.length(), i + 900)));
            }
        }
        MotionEmu.log((said.startsWith("exported") ? "OK    " : "FAIL  ") + "messy export, " + what + ": " + said + " after "
                + (SystemClock.elapsedRealtime() - from) / 1000 + " s");
        assertTrue(what + ": " + said, said.startsWith("exported"));
    }
}
