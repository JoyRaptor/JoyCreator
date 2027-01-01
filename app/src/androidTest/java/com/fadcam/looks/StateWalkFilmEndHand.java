package com.fadcam.looks;

import android.graphics.Bitmap;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.util.TimeFormatter;

/** What the walks at a film's end share (StateWalkFilmEndOneClip, StateWalkFilmEndEveryKind): the last frame, the playhead and the clock there. */
final class StateWalkFilmEndHand {
    StateWalkMaskHand h;
    StateWalkEditHand e;
    private final StringBuilder wrong = new StringBuilder();

    void walk(String group, Look.Body body) throws Exception {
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
    void noted(Look.Body body) throws Exception {
        try { body.run(); } catch (AssertionError no) { wrong.append(' ').append(no.getMessage()).append(';'); }
    }

    interface Change { void to(Clip last); }

    void open(String name, String clips, Change change) throws Exception {
        FaditorProject p = StateWalkShapeHand.films("end one " + name, clips);
        Clip last = p.getTimeline().getClip(p.getTimeline().getClipCount() - 1);
        change.to(last);
        if (last.getLoopMode() == Clip.LOOP_MODE_PING_PONG) StateWalkShapeHand.backwardCopy(last);
        h.open(p);
        h.letGo();
    }

    void saved(String name, long last) throws Exception {
        Bitmap b = e.picture(e.exportFrame(name + "-saved", false), name + "-saved");
        noted(() -> e.s.isDue(name + "-saved", b, last, 0.6));
    }

    long total() { return e.s.timeline().getTotalDurationMs(); }

    private TextView play() { return h.a.findViewById(R.id.btn_play_pause); }

    private boolean rolls() {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(play().getText()));
        return r[0];
    }

    /** The picture of this moment on the screen, asked for 20 seconds: slow is not wrong. */
    void shows(String name, long ms) throws Exception {
        long since = android.os.SystemClock.elapsedRealtime();
        Bitmap b = e.s.now(name);
        while (!StateWalkShapeHand.read(b).is(e.s.due(ms), 0.6) && android.os.SystemClock.elapsedRealtime() - since < 20_000) { Look.sleep(500); b = e.s.now(name); }
        h.look.shot(name + "-screen");
        e.s.isDue(name, b, ms, 0.6);
    }

    /** Where the playhead and the clock stand, once the picture has come: a seek to the last frame's own time must not take them along. */
    void stands(String name, long at) {
        String[] clock = {"", ""};
        Look.main(() -> {
            clock[0] = ((TextView) Look.get(h.a, "timeCurrent")).getText().toString();
            clock[1] = TimeFormatter.formatAuto(at);
        });
        h.look.info(name + ": the playhead stands at " + e.s.head() + " of " + total() + ", the clock says " + clock[0]);
        if (e.s.head() != at || !clock[0].equals(clock[1])) throw new AssertionError(name + ": the playhead at " + e.s.head() + ", the clock " + clock[0] + ", due " + at);
    }

    void jumped(String name, long at, long last) throws Exception {
        h.playhead(total() > 1000 ? 300 : 0);
        Look.sleep(1500);
        h.playhead(at);
        Look.sleep(2000);
        noted(() -> shows(name, last));
        noted(() -> stands(name, at));
    }

    void playedOut(String name, long from, long last) throws Exception {
        h.playhead(from);
        Look.sleep(2000);
        Look.main(() -> play().performClick());
        for (int k = 0; k < 600 && (rolls() || k < 25); k++) Look.sleep(20);
        if (rolls()) throw new AssertionError(name + ": still playing at " + e.s.head());
        noted(() -> shows(name, last));
        noted(() -> stands(name, total()));
    }

    /** Play from the film's end begins at its front; then stopped. */
    void playsAnew(String name) {
        long from = e.s.head(), at = from;
        Look.main(() -> play().performClick());
        for (int k = 0; k < 600 && (at >= from - 400 || at <= 0); k++) { Look.sleep(20); at = e.s.head(); }
        boolean anew = at > 0 && at < from - 400;
        h.look.info(name + ": Play from " + from + ", soon after the playhead is at " + at);
        if (rolls()) Look.main(() -> play().performClick());
        Look.sleep(1500);
        if (!anew) throw new AssertionError(name + ": Play from " + from + " did not begin at the front, the playhead is at " + at);
    }
}
