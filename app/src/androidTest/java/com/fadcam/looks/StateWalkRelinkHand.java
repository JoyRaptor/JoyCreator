package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.util.TimeFormatter;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** What the walks of a lost file found again share (STU-relinkplays). */
abstract class StateWalkRelinkHand {
    static final int FIRST = 2000, LOST = 3000;

    StateWalkMaskHand h;
    StateWalkEditHand e;
    long since;                                        // when the change was made whose picture is waited for; 0: none
    final StringBuilder came = new StringBuilder();    // what has stood in the preview since
    String stood;

    interface Walk { void go(File found, int steps) throws Exception; }

    interface Put { void in(FaditorProject p, Uri gone); }

    static Clip piece(Uri gone, int from, int to) {
        Clip c = new Clip(gone, StateWalkShapeHand.LONG);
        c.setOutPointMs(to);
        c.setInPointMs(from);
        return c;
    }

    /** The lost film small on a layer, low at the left. */
    static Clip small(Uri gone, long at) {
        Clip c = piece(gone, 0, LOST);
        c.setAudioMuted(true);
        c.setLayerId("video");
        c.setOverlayStartMs(at);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.2f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.85f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.25f, Easing.LINEAR);
        c.setOverlayTransform(place);
        return c;
    }

    void walk(String group, Walk w) throws Exception { walk(group, "A" + FIRST, StateWalkShapeHand.LONG, (p, gone) -> p.getTimeline().addClip(piece(gone, 0, LOST)), w); }

    /** The film found is film B, {@code lasts} ms of it. */
    void walk(String group, String before, int lasts, Put put, Walk w) throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-" + group + ".mp4"), found = new File(Look.app().getCacheDir(), "TEST-found-" + group + ".mp4");
        gone.delete();
        if (lasts < StateWalkShapeHand.LONG) StateWalkFilmMaker.make(found, StateWalkShapeHand.FPS, lasts * StateWalkShapeHand.FPS / 1000, true);
        else Files.copy(new File(StateWalkShapeHand.clip('B', LOST).getSourceUri().getPath()).toPath(), found.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films(group, before);
            put.in(p, Uri.fromFile(gone));
            h.open(p);
            h.letGo();
            w.go(found, h.steps());
            h.end();
        } finally { found.delete(); }
    }

    void replace(File found) { replace(found, 1, 1); closeCatalog(); }

    /** The row replaced, and a clip of the film that has the same lost file. */
    void replace(File found, int row, int clip) { replace(found, row, () -> e.s.timeline().getClip(clip).getSourceUri()); }

    void replace(File found, int row, Supplier<Uri> now) {
        Uri was = now.get();
        Look.call(h.a, "handleRelinkPick", row, Uri.fromFile(found));
        View yes = h.look.want(h.a.getString(R.string.faditor_relink_confirm_yes), 8000);
        timed();
        h.look.tap(yes);
        for (int i = 0; i < 300 && was.equals(now.get()); i++) Look.sleep(100);
        if (was.equals(now.get())) throw new AssertionError("the walk did not replace it");
    }

    void timed() { since = SystemClock.uptimeMillis(); came.setLength(0); stood = null; }

    /** The frame due where the playhead stands; at the film's very end that is its last. */
    double due() { return Math.min(e.s.head(), e.s.timeline().getTotalDurationMs() - 1); }

    /** One look at the preview, noted when it is another picture than the last: true for the one due. Under a dialog it is no film. */
    boolean looked() {
        long at = SystemClock.uptimeMillis() - since;
        StateWalkShapeHand.Frame is = StateWalkShapeHand.read(h.glance()), want = e.s.due(due());
        boolean right = is.is(want, 1.1);
        String now = right ? "RIGHT" : is.toString();
        if (!now.equals(stood)) came.append(at).append(" ms ").append(now).append("; ");
        stood = now;
        return right;
    }

    void lookFor(long ms) {
        if (since == 0) { Look.sleep(ms); return; }
        for (long end = SystemClock.uptimeMillis() + ms; SystemClock.uptimeMillis() < end; Look.sleep(100)) looked();
    }

    /** Says what stood in the preview since the change, until the picture due has stood two seconds, or twenty are over. */
    void timeIt(String when) {
        if (since == 0) return;
        long right = 0, from = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - from < 20000) {
            long at = SystemClock.uptimeMillis();
            if (!looked()) right = 0;
            else if (right == 0) right = at;
            else if (at - right > 2000 && at - from > 4000) break;
            Look.sleep(100);
        }
        h.look.info("timed, " + when + ", due " + e.s.due(due()) + ": " + came);
        since = 0;
    }

    void closeCatalog() {
        lookFor(3000);
        for (String name : new String[]{"Done", "Later"}) {   // the catalog, then the offer to gather the files
            View[] on = {null};
            Look.main(() -> on[0] = Look.first(v -> Look.says(v, name, true)));
            if (on[0] != null) h.look.tap(on[0]);
            lookFor(1500);
        }
        h.look.info("replaced: clip " + Look.get(h.a, "selectedClipIndex") + " selected, playhead " + e.s.head() + ", " + e.s.told());
    }

    void card(String when, boolean due) throws Exception {
        since = 0;
        boolean[] up = {false};
        Look.main(() -> { View v = (View) Look.get(h.a, "missingOverlayView"); up[0] = v != null && v.isShown(); });
        h.look.shot(when);
        h.look.info(when + ": a MISSING card " + up[0]);
        if (up[0] != due) throw new AssertionError(when + (due ? ": there is no MISSING card" : ": the MISSING card is there"));
    }

    /** What stands on the screen, nothing touched. */
    void seen(String when) throws Exception {
        timeIt(when);
        Look.sleep(2000);
        card(when, false);
        double at = due();
        e.s.isDue(when, e.s.settled(e.s.now(when), when, at, 1.1), at, 1.1);
    }

    boolean rolls(View play) {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(((TextView) play).getText()));
        return r[0];
    }

    /** Played from here until the playhead is past this moment, then paused. */
    void playedPast(long past, String when) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        Look.main(play::performClick);
        // A pause goes back to the frame last drawn, on a slow machine most of a second.
        for (int k = 0; k < 3000 && e.s.head() < past + 1000; k++) Look.sleep(10);
        h.look.info(when + ": played to " + e.s.head());
        // Asked and pressed in one turn: a film that ran out in between would be played again from the start.
        Look.main(() -> { if ("pause".contentEquals(((TextView) play).getText())) play.performClick(); });
        Look.sleep(2000);
        if (e.s.head() < past) throw new AssertionError(when + ": the playhead stayed at " + e.s.head());
        seen(when);
    }

    void saved(String name) throws Exception { saved(name, FIRST + LOST, 1000, 2600, 4000); }

    void saved(String name, int lasts, long... at) throws Exception {
        String film = e.exportFilm(name);
        long is = StateWalkMaskHand.length(film);
        h.look.info("the film is " + is + " ms long");
        if (Math.abs(is - lasts) > 150) throw new AssertionError("the film is " + is + " ms long, not " + lasts);
        e.s.filmIsDue(film, name, 1.1, at);
    }

    /** One lost film in three clips and, small, on a layer: all are seen after one replace, whichever row it was done by, and one Undo takes it back. */
    void threeClipsAndALayer(String group, int row) throws Exception {
        walk(group, "A" + FIRST, StateWalkShapeHand.LONG, (p, gone) -> {
            for (int i = 0; i < 3; i++) p.getTimeline().addClip(piece(gone, i * 1000, (i + 1) * 1000));
            p.getTimeline().addOverlayClip(small(gone, FIRST));
        }, (found, steps) -> {
            h.playhead(3500);
            Look.call(h.a, "selectSegment", -1);
            Look.sleep(1500);
            replace(found, row, 2);
            closeCatalog();
            h.look.step("untouched", () -> { seen("untouched"); smallIsSeen("untouched"); });
            for (long at : new long[]{2300, 4700}) h.look.step("put-on-" + at, () -> { h.playhead(at); seen("put-on-" + at); smallIsSeen("put-on-" + at); });
            h.look.step("one-undo", () -> {
                if (h.steps() != steps + 1) throw new AssertionError("it took " + (h.steps() - steps) + " steps");
                h.undoTo(steps);
                Look.sleep(3000);
                card("after-undo", true);
            });
        });
    }

    /** The small film's own blue block, in the low left part of the picture where the large one has none. */
    void smallIsSeen(String when) throws Exception {
        Bitmap b = e.s.now(when + "-small");
        int blue = 0;
        for (int y = b.getHeight() * 3 / 4; y < b.getHeight() * 97 / 100; y++) for (int x = b.getWidth() * 8 / 100; x < b.getWidth() * 32 / 100; x++) {
            int p = b.getPixel(x, y);
            if (Color.blue(p) - Color.red(p) > 60) blue++;
        }
        h.look.info(when + ": the small film has " + blue + " blue points");
        if (blue < b.getWidth() * b.getHeight() / 1000) throw new AssertionError(when + ": the small film is not seen, " + blue + " blue points");
    }

    /** The film is this long, by its clips and by the clock, and the playhead stands here. */
    void lasts(String when, long film, long stands) {
        String[] clock = {""};
        Look.main(() -> clock[0] = ((TextView) Look.get(h.a, "timeTotal")).getText().toString());
        long all = e.s.timeline().getTotalDurationMs(), head = e.s.head();
        h.look.info(when + ": " + e.s.timeline().getClipCount() + " clips, the film " + all + ", the clock says " + clock[0] + ", the playhead " + head);
        if (Math.abs(all - film) > 50) throw new AssertionError(when + ": the film is " + all + ", not " + film);
        if (!clock[0].equals(TimeFormatter.formatAuto(all))) throw new AssertionError(when + ": the clock says " + clock[0] + " of a film of " + all);
        if (Math.abs(head - stands) > 50) throw new AssertionError(when + ": the playhead is at " + head + ", not " + stands);
    }

    static AudioClip sound(File f, int lasts) {
        AudioClip s = new AudioClip(Uri.fromFile(f), lasts);
        s.setLabel("runs on");
        s.setLayerId("audio");
        s.setOffsetMs(0);
        return s;
    }

    /** The playhead as the main thread sees it, every 15 ms or so, and what became of it. */
    final class Watch implements Runnable {
        final Handler hand = new Handler(Looper.getMainLooper());
        final List<long[]> seen = new ArrayList<>();
        boolean on = true;

        @Override public void run() {
            if (!on) return;
            seen.add(new long[]{SystemClock.uptimeMillis(), e.s.strip().getPlayheadPositionMs()});
            hand.postDelayed(this, 15);
        }

        void start() { hand.post(this); }

        /** Its longest stand, and its greatest steps back and ahead of the clock, from this moment on. */
        String told(long from) {
            long[] out = new long[5];
            Look.main(() -> {
                on = false;
                long stands = 0, back = 0, ahead = 0;
                long[] last = null, moved = null;
                for (long[] s : seen) {
                    if (s[0] < from) continue;
                    if (last == null) { last = moved = s; out[3] = s[1]; continue; }
                    long by = s[1] - last[1];
                    back = Math.max(back, -by);
                    ahead = Math.max(ahead, by - (s[0] - last[0]));
                    if (by != 0) { stands = Math.max(stands, s[0] - moved[0]); moved = s; }
                    last = s;
                }
                if (last != null) { stands = Math.max(stands, last[0] - moved[0]); out[4] = last[1]; }
                out[0] = stands; out[1] = back; out[2] = ahead;
            });
            return "the playhead from " + out[3] + " to " + out[4] + ", it stood " + out[0] + " ms at most, stepped back " + out[1] + " and ahead " + out[2];
        }
    }

    /** The player that holds the film: another one means that it was made anew. */
    Object player() {
        Object engine = Look.get(Look.get(h.a, "playerManager"), "gaplessEngine");
        if (engine == null) throw new AssertionError("the film is not in the gapless player");
        return Look.get(engine, "player");
    }

    /** A sound or a small film is replaced while the film plays: the film's own player is left alone. */
    void besideTheFilm(String group, Put put, File found, int row, Supplier<Uri> now) throws Exception {
        walk(group, "A4000 A4000 A4000", StateWalkShapeHand.LONG, put, (unused, steps) -> {
            View play = h.a.findViewById(R.id.btn_play_pause);
            Uri was = now.get();
            Look.main(play::performClick);
            Look.sleep(500);
            h.look.step("plays-on", () -> {
                Look.call(h.a, "handleRelinkPick", row, Uri.fromFile(found));
                View yes = h.look.want(h.a.getString(R.string.faditor_relink_confirm_yes), 8000);
                Object before = player();
                boolean rolled = rolls(play);
                Watch w = new Watch();
                w.start();
                long from = SystemClock.uptimeMillis();
                h.look.tap(yes);
                for (int i = 0; i < 100 && was.equals(now.get()); i++) Look.sleep(50);
                if (was.equals(now.get())) throw new AssertionError("the walk did not replace it");
                Look.sleep(2000);
                boolean same = before == player();
                h.look.info("measured: " + w.told(from) + ", rolling before " + rolled + " and after " + rolls(play) + ", the same player " + same);
                if (!rolled || !rolls(play)) throw new AssertionError("it does not play on");
                if (!same) throw new AssertionError("the film's player was made anew");
            });
        });
    }

    static File tone(String name, int seconds) throws Exception {
        File f = new File(Look.app().getCacheDir(), name);
        int rate = 44100, n = rate * seconds;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) (6000 * Math.sin(2 * Math.PI * 440 * i / rate)));
        Files.write(f.toPath(), b.array());
        return f;
    }

    void loadedAnew(String when) throws Exception {
        timed();
        Look.call(h.a, "commitClipSpeedToGaplessEngine", e.s.timeline().getClip(1));
        seen(when);
    }
}
