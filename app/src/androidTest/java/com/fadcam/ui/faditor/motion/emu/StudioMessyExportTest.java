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

    /** Filmed with its own clicks at 1 s and 3 s, played at a quarter and at four times the speed; then a clip at 1x that clicks. */
    @Test public void ownSoundVerySlow() throws Exception { ownClicks(0.25f, 4000, 12_000, 17_000); }
    @Test public void ownSoundFast() throws Exception { ownClicks(4f, 250, 750, 2000); }
    @Test public void ownSoundFastAgain() throws Exception { ownClicks(4f, 250, 750, 2000); }
    @Test public void ownSoundFastOnceMore() throws Exception { ownClicks(4f, 250, 750, 2000); }
    @Test public void ownSoundThreeTimes() throws Exception { ownClicks(3f, 333, 1000, 2333); }
    /** At 10x a click is 4 ms long, too short to count on: only the clip after it. */
    @Test public void soundAfterTenTimes() throws Exception { ownClicks(10f, 1400); }

    private static void ownClicks(float speed, long... want) throws Exception {
        java.io.File one = clicking("two", 1000, 3000), two = clicking("one", 1000);
        FaditorProject p = new FaditorProject("TEST-own-clicks-" + speed);
        com.fadcam.ui.faditor.model.Clip c = filmed(one);
        c.setSpeedMultiplier(speed);
        p.getTimeline().addClip(c);
        p.getTimeline().addClip(filmed(two));
        heard("own sound", speed, p, want);
    }

    private static void heard(String what, float speed, FaditorProject p, long... want) throws Exception {
        java.io.File out = KeyframesFilmTest.export(MotionEmu.ins().getTargetContext(), p);
        java.util.List<Long> heard = SoundSpeedExportTest.clicksIn(out);
        long is = length(out), should = p.getTimeline().getTotalDurationMs();
        boolean ok = Math.abs(is - should) <= 150;
        for (long w : want) {
            boolean there = false;
            for (long h : heard) there |= Math.abs(h - w) <= 80;
            ok &= there;
        }
        MotionEmu.log((ok ? "OK    " : "FAIL  ") + what + " at " + speed + "x: clicks at " + heard + ", should have " + java.util.Arrays.toString(want)
                + "; the film " + is + " ms, the timeline " + should);
        out.delete();
        assertTrue("at " + speed + ": " + heard + ", film " + is + " of " + should, ok);
    }

    private static java.io.File clicking(String name, long... at) throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        java.io.File film = new java.io.File(app.getCacheDir(), "TEST_click_film.mp4"), wav = new java.io.File(app.getCacheDir(), "TEST_click_" + name + ".wav");
        if (!film.isFile()) MotionFootageTransitionTest.film(film, 640, 360, 120, true);
        SoundSpeedExportTest.writeClicks(wav, 4000, at);
        FaditorProject made = new FaditorProject("TEST-clicks-" + name);
        made.getTimeline().addClip(filmed(film));
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(android.net.Uri.fromFile(wav), 4000);
        a.setInPointMs(0);
        a.setOutPointMs(4000);
        made.getTimeline().addAudioClip(a);
        java.io.File out = KeyframesFilmTest.export(app, made), kept = new java.io.File(app.getCacheDir(), "TEST_clicking_" + name + ".mp4");
        java.nio.file.Files.copy(out.toPath(), kept.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        out.delete();
        return kept;
    }

    /** The film's end frozen for 3 s, at twice and at half the speed: the still lasts 3 s, and what follows is in its place. */
    @Test public void frozenEndFast() throws Exception { frozen(2f, 500, 1500, 6000); }
    @Test public void frozenEndSlow() throws Exception { frozen(0.5f, 2000, 6000, 12_000); }

    private static void frozen(float speed, long... want) throws Exception {
        java.io.File one = clicking("two", 1000, 3000), two = clicking("one", 1000);
        FaditorProject p = new FaditorProject("TEST-frozen-" + speed);
        com.fadcam.ui.faditor.model.Clip c = filmed(one);
        c.setSpeedMultiplier(speed);
        c.setLoopMode(com.fadcam.ui.faditor.model.Clip.LOOP_MODE_STILL);
        c.setLoopAfterMs(3000);
        p.getTimeline().addClip(c);
        p.getTimeline().addClip(filmed(two));
        heard("a frozen end", speed, p, want);
    }

    /** The longest time between two pictures of the film, ms. */
    private static long longestGap(java.io.File f) throws Exception {
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        java.util.TreeSet<Long> at = new java.util.TreeSet<>();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).startsWith("video/")) x.selectTrack(i);
            }
            while (x.getSampleTime() >= 0) { at.add(x.getSampleTime()); x.advance(); }
        } finally { x.release(); }
        long most = 0, last = 0, where = 0;
        for (long t : at) { if (t - last > most) { most = t - last; where = last; } last = t; }
        MotionEmu.log("INFO  the longest picture is the one at " + where / 1000);
        return most / 1000;
    }

    private static long length(java.io.File f) throws Exception {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            return Long.parseLong(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
        } finally { r.release(); }
    }

    /**
     * Something moving, very slow, then very fast, then slow again, blending from one into the next (the fast clip is shorter
     * than the blend asks for), keys and a title over them: the film shows what the paused preview shows.
     */
    @Test public void pictureAtEverySpeed() throws Exception { pictures(false, false); }
    @Test public void pictureAtEverySpeedOverlapping() throws Exception { pictures(true, false); }
    /** The fast clip blends on both sides: each blend gets its share of its 400 ms, 240 and 160. */
    @Test public void pictureInTwoBlendsOfAFastClip() throws Exception { pictures(true, true); }

    private static void pictures(boolean overlap, boolean both) throws Exception {
        android.content.Context app = MotionEmu.ins().getTargetContext();
        java.io.File film = new java.io.File(app.getCacheDir(), "TEST_moving.mp4");
        if (!film.isFile()) MotionFootageTransitionTest.film(film, 640, 360, 120);
        FaditorProject p = new FaditorProject("TEST-speeds-" + overlap + both);
        Timeline tl = p.getTimeline();
        float[] speeds = {0.25f, 10f, 0.5f, 4f};
        for (float s : speeds) {
            com.fadcam.ui.faditor.model.Clip c = filmed(film);
            if (s == 0.25f) c.setOutPointMs(1000);
            if (s == 0.5f) c.setOutPointMs(2000);
            c.setSpeedMultiplier(s);
            c.setAudioMuted(true);
            tl.addClip(c);
        }
        tl.getClip(2).addOrUpdateOpacityKeyframe(0, 0.2f);
        tl.getClip(2).addOrUpdateOpacityKeyframe(3000, 1f);
        tl.setClipsOverlapAtTransitions(overlap);
        tl.addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 600, 0));
        tl.addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 400, 2));
        if (both) tl.addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 400, 1));
        com.fadcam.ui.faditor.model.TextOverlayItem o = new com.fadcam.ui.faditor.model.TextOverlayItem("FAST", 0xFFFFFFFF, 0.5f, 0.8f, 0.1f, 0f);
        o.setTimeRange(tl.getClipStartMs(1), tl.getClipStartMs(2) + 1000);
        o.setLayerId("words");
        tl.addTextOverlay(o);
        // The preview this test reads is only there while an effect is in the film.
        com.fadcam.ui.faditor.model.AdjustmentLayer all = new com.fadcam.ui.faditor.model.AdjustmentLayer();
        all.setLayerId("all");
        all.setStartMs(0);
        all.setDurationMs(tl.getTotalDurationMs());
        all.getFx().add("invert");
        tl.addAdjustmentLayer(all);
        java.io.File dir = MotionEmu.dir("speeds-" + (both ? "both" : "" + overlap)), out = KeyframesFilmTest.export(app, p);
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        java.util.List<String> bad = new ArrayList<>();
        try {
            r.setDataSource(out.getAbsolutePath());
            long is = length(out), total = tl.getTotalDurationMs();
            MotionEmu.log("INFO  speeds " + overlap + ": film " + is + " ms, timeline " + total);
            if (overlap && Math.abs(is - total) > 150) bad.add("film " + is + " ms, timeline " + total);
            // Clips side by side: the film is shorter by each blend, so what comes after one is that much earlier in it. The fast
            // clip is nearly all blend there, and has no moment of its own to compare.
            long second = tl.getClipStartMs(1), third = tl.getClipStartMs(2), fourth = tl.getClipStartMs(3);
            // A slowed clip has few pictures of its own; what moves over it (blend, fade, title) needs its steps all the same.
            // A cut inside a slowed clip begins on its next picture, up to one of the footage later (SpeedFromCutEffect).
            long longest = both ? 42 + 34 : 50, gap = longestGap(out);
            MotionEmu.log((gap > longest ? "FAIL  " : "OK    ") + "speeds " + (both ? "both" : "" + overlap) + ": the longest a picture stands is " + gap + " ms");
            if (gap > longest) bad.add("a picture stands " + gap + " ms");
            // On a picture of the source each time: between two, a paused preview shows the next one and a film still the last.
            long[] at = both ? new long[]{second + 106, third + 80, third + 266}
                    : overlap ? new long[]{933, 3066, second + 266, third + 666, third + 2466, fourth + 600}
                    : new long[]{933, 3066, third + 666, third + 2466, fourth + 600};
            for (long ms : at) {
                // In the blend into 10x the film's nearest picture may be half a step off, which is six pictures of the footage.
                double most = overlap && ms > second && ms < third ? 0.09 : 0.06;
                long earlier = overlap || ms < second ? 0 : ms < fourth ? 400 : 800;
                android.graphics.Bitmap f = r.getFrameAtTime((ms - earlier) * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                if (f == null) { bad.add("no frame at " + ms); continue; }
                f = MotionOrderParityTest.small(f);
                android.graphics.Bitmap v = MotionOrderParityTest.pausedPreview(app, p, ms);
                MotionEmu.save(f, new java.io.File(dir, ms + "-film.png"));
                MotionEmu.save(v, new java.io.File(dir, ms + "-preview.png"));
                double x = MotionFootageTransitionTest.differs(v, f);
                MotionEmu.log((x > most ? "FAIL  " : "OK    ") + "speeds " + (both ? "both" : "" + overlap) + " at " + ms + ": " + Math.round(x * 1000) / 10.0 + " % differs");
                if (x > most) bad.add(ms + ": " + Math.round(x * 100) + " %");
            }
        } finally {
            r.release();
            out.delete();
        }
        assertTrue("speeds " + (both ? "both" : "" + overlap) + ": " + bad, bad.isEmpty());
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
