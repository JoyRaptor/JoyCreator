package com.fadcam.looks;

import android.graphics.Bitmap;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.util.TimeFormatter;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the end of a film of ONE clip (STU-pauseshift), beside StateWalkFilmEndTest. The player has the whole file there, not one cut
 * for it, and an exact seek shows the first frame at or after a place: for the last frame (59) the first that was cut away (60).
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndOneClipTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;
    private final StringBuilder wrong = new StringBuilder();

    private void walk(String group, Look.Body body) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.look.step("the-last-frame", () -> {
                body.run();
                if (wrong.length() > 0) throw new AssertionError(wrong.toString());
            });
            h.end();
        }
    }

    /** Every place is tried, whatever the one before it showed. */
    private void noted(Look.Body body) throws Exception {
        try { body.run(); } catch (AssertionError no) { wrong.append(' ').append(no.getMessage()).append(';'); }
    }

    private void open(String name, String clip) {
        h.open(StateWalkShapeHand.films("end one " + name, clip));
        h.letGo();
    }

    private long total() { return e.s.timeline().getTotalDurationMs(); }

    private TextView play() { return h.a.findViewById(R.id.btn_play_pause); }

    private boolean rolls() {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(play().getText()));
        return r[0];
    }

    /** The picture of this moment on the screen, asked for 20 seconds: slow is not wrong. */
    private void shows(String name, long ms) throws Exception {
        long since = android.os.SystemClock.elapsedRealtime();
        Bitmap b = e.s.now(name);
        while (!StateWalkShapeHand.read(b).is(e.s.due(ms), 0.6) && android.os.SystemClock.elapsedRealtime() - since < 20_000) { Look.sleep(500); b = e.s.now(name); }
        h.look.shot(name + "-screen");
        e.s.isDue(name, b, ms, 0.6);
    }

    /** Where the playhead and the clock stand, once the picture has come: a seek to the last frame's own time must not take them along. */
    private void stands(String name, long at) {
        String[] clock = {"", ""};
        Look.main(() -> {
            clock[0] = ((TextView) Look.get(h.a, "timeCurrent")).getText().toString();
            clock[1] = TimeFormatter.formatAuto(at);
        });
        h.look.info(name + ": the playhead stands at " + e.s.head() + " of " + total() + ", the clock says " + clock[0]);
        if (e.s.head() != at || !clock[0].equals(clock[1])) throw new AssertionError(name + ": the playhead at " + e.s.head() + ", the clock " + clock[0] + ", due " + at);
    }

    private void jumped(String name, long at, long last) throws Exception {
        h.playhead(total() > 1000 ? 300 : 0);
        Look.sleep(1500);
        h.playhead(at);
        Look.sleep(2000);
        noted(() -> shows(name, last));
        noted(() -> stands(name, at));
    }

    private void playedOut(String name, long from, long last) throws Exception {
        h.playhead(from);
        Look.sleep(2000);
        Look.main(() -> play().performClick());
        for (int k = 0; k < 600 && (rolls() || k < 25); k++) Look.sleep(20);
        if (rolls()) throw new AssertionError(name + ": still playing at " + e.s.head());
        noted(() -> shows(name, last));
        noted(() -> stands(name, total()));
    }

    /** Play from the film's end begins at its front; then stopped. */
    private void playsAnew(String name) {
        long from = e.s.head(), at = from;
        Look.main(() -> play().performClick());
        for (int k = 0; k < 600 && (at >= from - 400 || at <= 0); k++) { Look.sleep(20); at = e.s.head(); }
        boolean anew = at > 0 && at < from - 400;
        h.look.info(name + ": Play from " + from + ", soon after the playhead is at " + at);
        if (rolls()) Look.main(() -> play().performClick());
        Look.sleep(1500);
        if (!anew) throw new AssertionError(name + ": Play from " + from + " did not begin at the front, the playhead is at " + at);
    }

    @Test public void cutInTheFile() throws Exception {
        walk("walk-end-one-cut", () -> {
            open("cut", "A2000");
            jumped("cut-at-2000", 2000, 1997);
            jumped("cut-at-1999", 1999, 1997);
            jumped("cut-at-1980", 1980, 1980);
            jumped("cut-at-1900", 1900, 1902);   // well before the last frame nothing is changed: the frame at 1900 itself
            playedOut("cut-played-out", 800, 1997);
            Bitmap saved = e.picture(e.exportFrame("cut-saved", false), "cut-saved");
            noted(() -> e.s.isDue("cut-saved", saved, 1997, 0.6));
            noted(() -> playsAnew("cut"));
        });
    }

    /** The trim's end is the file's: nothing after it could be shown. */
    @Test public void theWholeFile() throws Exception {
        walk("walk-end-one-whole", () -> {
            open("whole", "A4000");
            jumped("whole-at-4000", 4000, 3997);
            playedOut("whole-played-out", 2800, 3997);
            noted(() -> playsAnew("whole"));
        });
    }

    /** Shorter than one frame: its only frame, and no place before the clip's start. */
    @Test public void lessThanAFrame() throws Exception {
        walk("walk-end-one-short", () -> {
            open("short", "A20");
            h.look.info("the film is " + total() + " ms long");
            jumped("short-at-its-end", total(), 1);
        });
    }
}