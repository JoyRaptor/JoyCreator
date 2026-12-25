package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.sound;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.audio.live.LanePlayer;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * AUD-live2: a film with transitions plays clip by clip, and the next clip runs before its turn (player/NextClipPlayer).
 * Loaded at its turn, the film stood still at every dissolve and every cut, and the music with it. The test film's
 * frames carry their own number as ten bars, read back from the screen.
 * EMU-ARM-ONLY: it measures time, and the cloud emulator plays this film at a third of its speed
 */
@RunWith(AndroidJUnit4.class)
public final class StudioNextClipTest {
    private static final long BLEND = 500;

    private FaditorProject p;
    private FaditorEditorActivity a;
    private EditorTimelineView t;
    private final List<String> wrong = new ArrayList<>();

    private interface Making { void of(Timeline tl) throws Exception; }
    private interface Walk { void go() throws Exception; }

    /** The one that has to fail without the cure. */
    @Test public void fiveDissolvesInARowKeepTime() throws Exception {
        on("dissolves", tl -> film(tl, 6, 1f, Transition.Type.CROSS_DISSOLVE, 0, 1, 2, 3, 4), this::keepsTime);
    }

    @Test public void cutsBesideADissolveKeepTime() throws Exception {
        on("cuts", tl -> film(tl, 6, 1f, Transition.Type.CROSS_DISSOLVE, 2), this::keepsTime);
    }

    @Test public void shaderTransitionsKeepTime() throws Exception {
        on("shader", tl -> film(tl, 5, 1f, Transition.Type.PUSH_LEFT, 0, 1, 2, 3), this::keepsTime);
    }

    @Test public void fastAndSlowClipsKeepTime() throws Exception {
        on("speeds", tl -> {
            film(tl, 5, 1f, Transition.Type.CROSS_DISSOLVE, 0, 1, 2, 3);
            tl.getClip(1).setSpeedMultiplier(1.5f);
            tl.getClip(3).setSpeedMultiplier(0.75f);
        }, this::keepsTime);
    }

    @Test public void thePictureIsTheOneOfTheMoment() throws Exception {
        on("picture", tl -> film(tl, 6, 1f, Transition.Type.CROSS_DISSOLVE, 0, 2, 4), this::showsTheMoment);
    }

    /** An adjustment layer: the effects draw the film and have to follow it into the next player. */
    @Test public void underAnAdjustmentLayerToo() throws Exception {
        on("adjusted", tl -> {
            film(tl, 6, 1f, Transition.Type.CROSS_DISSOLVE, 0, 2, 4);
            AdjustmentLayer layer = new AdjustmentLayer();
            layer.setStartMs(0);
            layer.setDurationMs(60_000);
            tl.addAdjustmentLayer(layer);
        }, this::showsTheMoment);
    }

    @Test public void aPauseAndAnEditOnTheWay() throws Exception {
        on("stops", tl -> film(tl, 5, 1f, Transition.Type.CROSS_DISSOLVE, 0, 1, 2, 3), this::stops);
    }

    // ── the walks ────────────────────────────────────────────────────────

    /** Plays it through and looks every 20 ms: the clock against the wall, the longest stand, the music's silence. */
    private void keepsTime() throws Exception {
        Look l = play(end() - 400);
        check("it gets to the end", l.lastMs >= end() - 600, l.lastMs + " of " + end());
        check("the film keeps time", Math.abs(l.behindMs()) <= 350, l.behindMs() + " ms behind over " + l.lastMs);
        check("it stands nowhere", l.standsMs <= 250, "stood " + l.standsMs + " ms at " + l.standsAt);
        check("it does not step back", l.backMs <= 90, l.backMs + " ms back at " + l.backAt);
        check("the music plays on", l.silentMs <= 200, l.silentMs + " ms silent, stopped " + l.stops + " times");
    }

    private void showsTheMoment() throws Exception {
        seek(0);
        tapPlay();
        int read = 0, late = 0, blind = 0, worst = 0;
        long until = SystemClock.uptimeMillis() + 60_000;
        while (playhead() < end() - 500 && SystemClock.uptimeMillis() < until) {
            long before = playhead();
            Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
            long after = playhead();
            if (b == null || before < 300 || inABlend(before) || inABlend(after) || clipAt(before) != clipAt(after)) continue;
            int n = number(b);
            if (n < 0) {
                blind++;
                MotionEmu.log("INFO  no number at " + before + "-" + after);
                MotionEmu.save(b.copy(Bitmap.Config.ARGB_8888, false), new File(MotionEmu.dir(p.getName()), "blind-" + before + ".png"));
                continue;
            }
            read++;
            int ms = Math.round(n * 1000 / 30f);
            int off = (int) Math.max(0, Math.max(sourceAt(before) - ms, ms - sourceAt(after)));
            worst = Math.max(worst, off);
            if (off > 300) {
                late++;
                MotionEmu.log("INFO  frame of " + ms + " shown at " + sourceAt(before) + "-" + sourceAt(after));
            }
        }
        tapPlay();
        MotionEmu.log("INFO  " + p.getName() + ": " + read + " pictures read, " + blind + " not, " + late + " of another moment, worst " + worst);
        check("enough pictures were read", read >= 6, "" + read);
        check("each is the picture of its moment", late <= read / 10, late + " of " + read + ", worst " + worst + " ms");
        check("the film is never gone", blind <= 1, blind + " without a number");
    }

    private void stops() throws Exception {
        // paused in the middle of a blend with the next clip running: nothing goes on by itself
        long blend = start(1) + BLEND / 2;
        play(blend);
        tapPlay();
        long at = playhead();
        Thread.sleep(1500);
        check("a pause in a dissolve holds", Math.abs(playhead() - at) <= 120, at + " -> " + playhead());
        check("nothing plays", !filmPlays() && !musicPlays(), "film " + filmPlays() + " music " + musicPlays());
        // and on from there
        Look l = play(start(2) + BLEND + 600);
        check("and it goes on from there", l.lastMs > start(2) + BLEND, "" + l.lastMs);
        tapPlay();
        // stopped just before the next dissolve, the clip after it is trimmed: what then comes is the trimmed one
        seek(start(3) - 1200);
        play(start(3) - 500);
        tapPlay();
        onMain(() -> { Clip c = timeline(a).getClip(3); c.setInPointMs(c.getInPointMs() + 400); });
        Thread.sleep(300);
        tapPlay();
        Thread.sleep(2300);
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        long now = playhead();
        int ms = Math.round(number(b) * 1000 / 30f);
        check("an edited clip comes as edited", Math.abs(ms - sourceAt(now)) <= 450, "frame of " + ms + ", expected " + sourceAt(now));
        tapPlay();
    }

    // ── playing and looking ──────────────────────────────────────────────

    private static final class Look {
        long firstUp, firstMs = -1, lastUp, lastMs, backMs, backAt, standsMs, standsAt, silentMs, stops;
        long movedUp, soundUp;
        boolean sounded;

        long behindMs() { return (lastUp - firstUp) - (lastMs - firstMs); }
    }

    /** Plays from where it stands until {@code to}; still playing when it returns, unless the film has ended. */
    private Look play(long to) throws Exception {
        Look l = new Look();
        long from = playhead();
        tapPlay();
        Handler h = new Handler(Looper.getMainLooper());
        boolean[] over = new boolean[1];
        long until = SystemClock.uptimeMillis() + 60_000;
        h.post(new Runnable() {
            @Override public void run() {
                long up = SystemClock.uptimeMillis(), ms = playhead();
                if (l.firstMs < 0) {
                    if (ms > from + 250) {   // past the start-up, which is not the question here
                        l.firstMs = l.lastMs = ms;
                        l.firstUp = l.lastUp = l.movedUp = l.soundUp = up;
                        l.sounded = musicPlays();
                    }
                } else {
                    if (ms < l.lastMs && l.lastMs - ms > l.backMs) { l.backMs = l.lastMs - ms; l.backAt = l.lastMs; }
                    if (ms != l.lastMs) l.movedUp = up;
                    if (up - l.movedUp > l.standsMs) { l.standsMs = up - l.movedUp; l.standsAt = ms; }
                    boolean sounds = musicPlays();
                    if (!sounds) l.silentMs += up - l.soundUp;
                    if (!sounds && l.sounded) l.stops++;
                    l.sounded = sounds;
                    l.soundUp = up;
                    l.lastMs = ms;
                    l.lastUp = up;
                }
                if (ms >= to || up > until) over[0] = true; else h.postDelayed(this, 20);
            }
        });
        while (!over[0]) Thread.sleep(50);
        MotionEmu.log("INFO  " + p.getName() + ": " + l.behindMs() + " ms behind over " + (l.lastMs - l.firstMs) + ", stood " + l.standsMs
                + " at " + l.standsAt + ", back " + l.backMs + " at " + l.backAt + ", music silent " + l.silentMs + " in " + l.stops);
        return l;
    }

    @SuppressWarnings("unchecked")
    private boolean musicPlays() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            boolean[] is = new boolean[1];
            onMain(() -> is[0] = musicPlays());
            return is[0];
        }
        for (LanePlayer x : (List<LanePlayer>) field(a, "audioPlayers")) if (x != null && x.isPlaying()) return true;
        return false;
    }

    private boolean filmPlays() {
        boolean[] is = new boolean[1];
        onMain(() -> is[0] = ((com.fadcam.ui.faditor.player.FaditorPlayerManager) field(a, "playerManager")).isPlaying());
        return is[0];
    }

    private long playhead() { return ((Number) field(t, "playheadPositionMs")).longValue(); }

    private void tapPlay() throws Exception { onMain(() -> a.findViewById(R.id.btn_play_pause).performClick()); }

    private void seek(long ms) throws Exception {
        onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, ms));
        Thread.sleep(1200);
    }

    /** The number on the film's picture, or -1: the bars are not there. */
    private int number(Bitmap shot) {
        Rect r = new Rect();
        onMain(() -> {
            View v = ((androidx.media3.ui.PlayerView) field(a, "playerView")).getVideoSurfaceView();
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            r.set(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
        Bitmap b = shot.copy(Bitmap.Config.ARGB_8888, false);
        int n = 0;
        for (int i = 0; i < 10; i++) {
            int x = r.left + Math.round((i + 0.5f) * r.width() / 10f), y = r.top + r.height() / 2;
            if (x < 0 || y < 0 || x >= b.getWidth() || y >= b.getHeight()) return -1;
            int g = Color.green(b.getPixel(x, y));
            if (g > 85 && g < 170) return -1;
            boolean one = g >= 170;
            if (i == 0) { if (!one) return -1; } else n = n * 2 + (one ? 1 : 0);
        }
        return n;
    }

    // ── the film ─────────────────────────────────────────────────────────

    private long end() { return timeline(a).getTotalDurationMs(); }
    private long start(int i) { return timeline(a).getClipStartMs(i); }

    private int clipAt(long ms) {
        int i = 0;
        for (int k = 1; k < timeline(a).getClipCount(); k++) if (ms >= start(k)) i = k;
        return i;
    }

    private long sourceAt(long ms) {
        int i = clipAt(ms);
        return timeline(a).getClip(i).getInPointMs() + ms - start(i);
    }

    private boolean inABlend(long ms) {
        for (Transition x : timeline(a).getTransitions()) {
            long s = start(x.clipIndex + 1);
            if (ms >= s - 80 && ms <= s + BLEND + 80) return true;
        }
        return false;
    }

    private static void film(Timeline tl, int clips, float speed, Transition.Type type, int... joins) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_bars.mp4");
        try (InputStream in = MotionEmu.ins().getContext().getAssets().open("clip/bars.mp4");
             FileOutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        for (int i = 0; i < clips; i++) {
            Clip c = new Clip(Uri.fromFile(f), 14_000);
            c.setInPointMs(300 + (i * 3700L) % 9000);
            c.setOutPointMs(c.getInPointMs() + 2400);
            c.setSpeedMultiplier(speed);
            tl.addClip(c);
        }
        for (int j : joins) tl.addTransition(new Transition(type, BLEND, j));
        tl.setClipsOverlapAtTransitions(true);
        tl.addAudioClip(sound("music", "music", 0, 20_000, true), false);
    }

    private void on(String name, Making making, Walk walk) throws Exception {
        p = new FaditorProject("TEST-next-" + name);
        making.of(p.getTimeline());
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            t = (EditorTimelineView) field(a, "editorTimeline");
            Thread.sleep(7000);
            walk.go();
        }
        MotionEmu.log("INFO  " + name + ": " + wrong.size() + " wrong");
        assertTrue("" + wrong, wrong.isEmpty());
    }

    private void check(String what, boolean is, String saw) {
        MotionEmu.log((is ? "OK    " : "FAIL  ") + p.getName() + ": " + what + (is ? "" : "  saw " + saw));
        if (!is) wrong.add(what + " saw " + saw);
    }
}
