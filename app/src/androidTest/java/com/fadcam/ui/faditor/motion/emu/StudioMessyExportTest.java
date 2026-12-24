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

    @Test public void slowMuted() throws Exception { exports("a slow clip, muted", tl -> only(tl, 0.5f, true)); }

    /** A silent clip at another speed, then one that clicks: the click is where the timeline has it. */
    @Test public void soundAfterAFastSilentClip() throws Exception { clickAfter(2f); }
    @Test public void soundAfterASlowSilentClip() throws Exception { clickAfter(0.5f); }
    @Test public void soundAfterASilentClip() throws Exception { clickAfter(1f); }

    private static void clickAfter(float speed) throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        java.io.File film = new java.io.File(app.getCacheDir(), "TEST_click_film.mp4"), wav = new java.io.File(app.getCacheDir(), "TEST_click.wav");
        MotionFootageTransitionTest.film(film, 640, 360, 120, true);
        SoundSpeedExportTest.writeClicks(wav, 4000, new long[]{1000});
        FaditorProject made = new FaditorProject("TEST-click-source");
        made.getTimeline().addClip(filmed(film));
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(android.net.Uri.fromFile(wav), 4000);
        a.setInPointMs(0);
        a.setOutPointMs(4000);
        made.getTimeline().addAudioClip(a);
        java.io.File clicking = KeyframesFilmTest.export(app, made);

        FaditorProject p = new FaditorProject("TEST-click-after-" + speed);
        com.fadcam.ui.faditor.model.Clip silent = filmed(film);
        silent.setSpeedMultiplier(speed);
        silent.setAudioMuted(true);
        p.getTimeline().addClip(silent);
        p.getTimeline().addClip(filmed(clicking));
        long want = p.getTimeline().getClipStartMs(1) + 1000;
        java.io.File out = KeyframesFilmTest.export(app, p);
        java.util.List<Long> heard = SoundSpeedExportTest.clicksIn(out);
        boolean is = heard.size() == 1 && Math.abs(heard.get(0) - want) <= 60;
        MotionEmu.log((is ? "OK    " : "FAIL  ") + "sound after a silent clip at " + speed + "x: clicks at " + heard + ", should be " + want);
        out.delete();
        clicking.delete();
        assertTrue("at " + speed + ": " + heard + " not " + want, is);
    }

    private static com.fadcam.ui.faditor.model.Clip filmed(java.io.File f) {
        com.fadcam.ui.faditor.model.Clip c = new com.fadcam.ui.faditor.model.Clip(android.net.Uri.fromFile(f), 4000);
        c.setInPointMs(0);
        c.setOutPointMs(4000);
        return c;
    }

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
