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

    private static void exports(String what, Less less) throws Exception {
        FaditorProject p = StudioMessyFilmTest.film(false, false);
        less.of(p.getTimeline());
        long from = SystemClock.elapsedRealtime();
        String said = "exported";
        try {
            java.io.File out = KeyframesFilmTest.export(MotionEmu.ins().getTargetContext(), p);
            if (!out.delete()) said = "exported, not cleaned up";
        } catch (Exception | AssertionError e) {
            said = "" + e;
        }
        MotionEmu.log((said.startsWith("exported") ? "OK    " : "FAIL  ") + "messy export, " + what + ": " + said + " after "
                + (SystemClock.elapsedRealtime() - from) / 1000 + " s");
        assertTrue(what + ": " + said, said.startsWith("exported"));
    }
}
