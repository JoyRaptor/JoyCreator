package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk, film and cuts: what the StateWalkCut and StateWalkSpeed tests do to the film's own clips, on top of
 * {@link StateWalkMaskHand}. Clips are tapped, their ends pulled and the clips carried on the timeline itself.
 *
 * <p>Two filmed clips whose every picture tells its number: a block goes two film pixels further each frame, orange in film A (to the
 * right, in the middle), blue in film B (to the left, higher up). So a picture is read as "A, frame 57" and held against what the
 * cuts, trims and speeds say must be there.</p>
 */
final class StateWalkFilmHand {
    static final int FPS = 30, A_MS = 4000, B_MS = 3000;

    final StateWalkMaskHand h;

    StateWalkFilmHand(StateWalkMaskHand h) { this.h = h; }

    /** Film A, then film B, seven seconds; a yellow picture that stands and a green one that moves by keys lie low over the first half. */
    static FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject("TEST walk " + name);
        p.getTimeline().addClip(clip("A", 0, A_MS));
        p.getTimeline().addClip(clip("B", 1, B_MS));
        p.setTrueLayerOrder(true);
        StateWalkMaskHand.picture(p, "still", StateWalkMaskHand.YELLOW, 0.3f, 0.88f, 0.2f, 1, 500, 3500);
        StateWalkMaskHand.slides(StateWalkMaskHand.picture(p, "moving", StateWalkMaskHand.GREEN, 0.2f, 0.88f, 0.2f, 9, 500, 3500), StateWalkMaskHand.X, 0.2f, 0.8f);
        return p;
    }

    /** Film A, but this long: up to 8600 ms, then its block is at the right edge. */
    static Clip longA(int ms) throws Exception { return clip("A_" + ms + "_", 0, ms); }

    private static Clip clip(String film, int variant, int ms) throws Exception {
        File f = new File(Look.app().getFilesDir(), "TEST_walk_film_" + film + "2.mp4");
        if (!f.exists()) {
            File part = new File(f.getPath() + ".part");
            StateWalkFilmMaker.make(part, FPS, ms * FPS / 1000, variant == 1);
            if (!part.renameTo(f)) throw new AssertionError("the test's film " + film + " was not made");
        }
        Clip c = new Clip(Uri.fromFile(f), ms);
        c.setOutPointMs(ms);
        return c;
    }

    // ── what the project holds ───────────────────────────────────────────

    Timeline timeline() { return h.project().getTimeline(); }

    static boolean isA(Clip c) { return c.getSourceUri().toString().matches(".*walk_(film|shape)_A.*"); }

    /** How many clips there are without the black one Studio adds itself where something lasts longer than the film. */
    int clips() { return com.fadcam.ui.faditor.pick.FilmState.realCount(timeline()); }

    static double length(Clip c) { return (c.getOutPointMs() - c.getInPointMs()) / (double) c.getSpeedMultiplier(); }

    double length() {
        double all = 0;
        for (int i = 0; i < clips(); i++) all += length(timeline().getClip(i));
        return all;
    }

    double startOf(int clip) {
        double at = 0;
        for (int i = 0; i < clip; i++) at += length(timeline().getClip(i));
        return at;
    }

    String told() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < timeline().getClipCount(); i++) {
            Clip c = timeline().getClip(i);
            s.append(isA(c) ? "A " : "B ").append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(" at ").append(c.getSpeedMultiplier()).append("x; ");
        }
        return s + "together " + timeline().getTotalDurationMs() + " ms";
    }

    /** The clips in order, as "A 0-2000 1.0x". */
    void order(String what, String films) {
        StringBuilder is = new StringBuilder();
        for (int i = 0; i < clips(); i++) is.append(isA(timeline().getClip(i)) ? 'A' : 'B');
        h.look.info(what + ": " + told());
        if (!films.contentEquals(is)) throw new AssertionError(what + ": the clips are " + is + ", not " + films + " (" + told() + ")");
    }

    // ── the hand, on the film's row ──────────────────────────────────────

    EditorTimelineView strip() { return (EditorTimelineView) Look.get(h.a, "editorTimeline"); }

    private static float dp() { return Look.app().getResources().getDisplayMetrics().density; }

    /** A clip's bar, in screen pixels. */
    RectF bar(int clip) {
        RectF[] r = {null};
        Look.main(() -> {
            EditorTimelineView t = strip();
            r[0] = new RectF((RectF) ((List<?>) Look.get(t, "segRects")).get(clip));
            int[] at = new int[2];
            t.getLocationOnScreen(at);
            r[0].offset(at[0] - (Float) Look.get(t, "scrollOffsetPx"), at[1]);
        });
        return r[0];
    }

    int picked() {
        int[] i = {-1};
        Look.main(() -> i[0] = (Integer) Look.get(strip(), "selectedIndex"));
        return i[0];
    }

    /** One tap on a clip, this long after its start; it is chosen and the playhead goes there. */
    void tapClip(int clip, double after) {
        if (picked() == clip) { h.letGo(); Look.call(h.a, "selectSegment", -1); Look.sleep(600); }
        h.playhead(Math.round(startOf(clip) + after));
        if (picked() == clip) { h.look.info("clip " + clip + " was already chosen under the playhead"); return; }
        RectF r = bar(clip);
        float x = r.left + (float) (r.width() * after / length(timeline().getClip(clip)));
        Look.tapAt(x, r.centerY());
        Look.sleep(1500);
        if (picked() != clip) throw new AssertionError("a tap on clip " + clip + " chose " + picked());
    }

    /** One end of a clip pulled by this much of the film ({@code ms} below 0: to the left). */
    void pullEnd(int clip, boolean right, double ms) {
        double long_ = length(timeline().getClip(clip)), was = long_;
        tapClip(clip, right ? long_ - 700 : 700);
        RectF r = bar(clip);
        float handle = 5.5f * dp(), x = right ? r.right - handle : r.left + handle;
        Look.swipe(x, r.centerY(), x + (float) (ms * r.width() / long_), r.centerY(), 900);
        Look.sleep(2000);
        double by = length(timeline().getClip(clip)) - was, want = right ? ms : -ms;
        h.look.info("clip " + clip + "'s " + (right ? "end" : "start") + " pulled by " + Math.round(ms) + " ms: it is " + Math.round(by) + " ms longer; " + told());
        if (Math.abs(by - want) > 250) throw new AssertionError("the clip became " + Math.round(by) + " ms longer, the finger said " + Math.round(want));
    }

    /** A clip held until it lifts, carried up and over, and let down into the film before the clip that is {@code before} now. */
    void carry(int clip, int before) { carry(clip, before, 0, 70); }

    /** The same, held so many dp under its middle, and carried so many dp up. */
    void carry(int clip, int before, float under, float high) {
        h.letGo();
        int n = clips();
        h.playhead(Math.round(length() / 2));
        View t = strip();
        android.graphics.Rect on = Look.placeNow(t);
        for (int go = 0; go < 4 && (bar(0).left < on.left + 56 * dp() || bar(n - 1).right > on.right - 24 * dp()); go++) {
            RectF r = bar(0);
            Look.pinch(on.exactCenterX(), r.centerY(), on.width() * 0.5f, on.width() * 0.3f);
            Look.sleep(1500);
        }
        RectF from = bar(clip);
        float x = from.centerX(), y = from.centerY() + under * dp(), to = before < n ? bar(before).left : bar(n - 1).right, up = y - high * dp();
        long down = SystemClock.uptimeMillis();
        Look.touch(down, MotionEvent.ACTION_DOWN, x, y);
        Look.sleep(1000);
        for (int i = 1; i <= 12; i++) { Look.touch(down, MotionEvent.ACTION_MOVE, x, y + (up - y) * i / 12); Look.sleep(25); }
        for (int i = 1; i <= 20; i++) { Look.touch(down, MotionEvent.ACTION_MOVE, x + (to - x) * i / 20, up); Look.sleep(25); }
        for (int i = 1; i <= 12; i++) { Look.touch(down, MotionEvent.ACTION_MOVE, to, up + (y - up) * i / 12); Look.sleep(25); }
        Look.sleep(500);
        try { h.look.shot("carried"); } catch (Exception e) { h.look.info("no picture of the carried clip: " + e); }
        Look.touch(down, MotionEvent.ACTION_UP, to, y);
        Look.sleep(2500);
    }

    void split(long ms, int clip) {
        int had = clips();
        tapClip(clip, ms - startOf(clip));
        h.playhead(ms);
        h.tool("Split");
        if (clips() != had + 1) throw new AssertionError("Split at " + ms + " made " + clips() + " clips of " + had);
    }

    /** The Speed tool, one of its chips, and the sheet put away with Back. */
    void speed(int clip, String chip, float is) throws Exception {
        tapClip(clip, length(timeline().getClip(clip)) / 2);
        Look.sleep(1500);
        View tool = h.a.findViewById(R.id.tool_speed);
        h.press(tool);
        h.look.want("Playback speed", 6000);
        View[] c = {null};
        Look.main(() -> c[0] = Look.first(v -> v.hasOnClickListeners() && v != tool && !inside(v, tool) && Look.says(v, chip, true)));
        if (c[0] == null) throw new AssertionError("the Speed sheet has no " + chip);
        // The row of chips is wider than the screen: swiped along, as a finger would.
        for (int go = 0; go < 4; go++) {
            android.graphics.Rect r = Look.placeNow(c[0]);
            int wide = Look.app().getResources().getDisplayMetrics().widthPixels;
            if (r.right <= wide - 16 * dp()) break;
            Look.swipe(wide * 0.75f, r.exactCenterY(), wide * 0.35f, r.exactCenterY(), 500);
            Look.sleep(1200);
        }
        h.look.tap(c[0]);
        h.look.shot("speed-" + chip);
        Look.back();
        Look.sleep(1500);
        if (timeline().getClip(clip).getSpeedMultiplier() != is) throw new AssertionError(chip + " touched, the clip runs at " + timeline().getClip(clip).getSpeedMultiplier());
    }

    private static boolean inside(View v, View of) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == of) return true;
        return false;
    }

    // ── the eye ──────────────────────────────────────────────────────────

    /** Which film a picture is of and which of its frames; {@code film} is 0 when neither block is in it. */
    static final class Seen {
        char film;
        double frame;

        @Override public String toString() { return film == 0 ? "no film" : String.format(Locale.US, "%s frame %.1f", film, frame); }
    }

    static Seen read(Bitmap picture) {
        Bitmap b = Bitmap.createScaledBitmap(picture.copy(Bitmap.Config.ARGB_8888, false), 640, 360, true);
        Seen a = block(b, 'A', 130, 230), other = block(b, 'B', 30, 115);
        return a.film != 0 && (other.film == 0 || a.film == 'A' && other.film == 0) ? a : other.film != 0 && a.film == 0 ? other : new Seen();
    }

    /** The block's place from its two sides: the middle of them does not move when compression softens both. */
    private static Seen block(Bitmap b, char film, int top, int bottom) {
        double[] own = new double[640];
        int[] p = new int[640 * (bottom - top)];
        b.getPixels(p, 0, 640, 0, top, 640, bottom - top);
        for (int i = 0; i < p.length; i++) {
            int by = Color.red(p[i]) - Color.blue(p[i]);
            if (film == 'B') by = -by;
            if (by > 60) own[i % 640]++;
        }
        int first = -1, last = -1;
        for (int x = 0; x < 640; x++) if (own[x] > (bottom - top) * 0.5) { if (first < 0) first = x; last = x; }
        Seen s = new Seen();
        if (first < 0 || last - first < 100 || last - first > 140) return s;
        double left = (first + last + 1) / 2.0 - 60;
        s.film = film;
        s.frame = film == 'A' ? (left - 20) / 2 : (460 - left) / 2;
        return s;
    }

    /** What must show at this moment by the clips' own cuts and speeds. */
    Seen due(double ms) {
        double at = 0;
        int n = clips();
        for (int i = 0; i < n; i++) {
            Clip c = timeline().getClip(i);
            double is = length(c);
            if (ms < at + is || i == n - 1) {
                Seen s = new Seen();
                s.film = isA(c) ? 'A' : 'B';
                s.frame = Math.floor((c.getInPointMs() + Math.min(ms - at, is - 1) * c.getSpeedMultiplier()) * FPS / 1000 + 0.02);
                return s;
            }
            at += is;
        }
        throw new AssertionError("no clips");
    }

    /** A picture is the one due, within {@code slack} frames; the film it is of must be right. */
    void isDue(String what, Bitmap picture, double ms, double slack) {
        Seen is = read(picture), want = due(ms);
        String line = what + " at " + Math.round(ms) + " ms: " + is + ", due " + want;
        h.look.info(line);
        if (is.film != want.film || Math.abs(is.frame - want.frame) > slack) throw new AssertionError(line);
    }

    /** The paused preview at this moment. One that is not the frame due is looked at again for eight seconds: slow is not wrong. */
    Bitmap preview(String name, double slack, long at) throws Exception {
        Bitmap b = h.preview(at, name);
        for (int i = 0; i < 4; i++) {
            Seen is = read(b), want = due(at);
            if (is.film == want.film && Math.abs(is.frame - want.frame) <= slack) return b;
            h.look.info(name + " at " + at + " ms: " + is + " and not yet " + want);
            Look.sleep(2000);
            b = now(name + "-later-" + at);
        }
        return b;
    }

    /** The film's part of the screen as it is, nothing moved. */
    private Bitmap now(String name) throws Exception {
        android.graphics.Rect on = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        RectF c = (RectF) Look.call(h.a, "computeCanvasRect");
        Bitmap screen = Look.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(screen, on.left + Math.round(c.left), on.top + Math.round(c.top),
                Math.round(c.width()), Math.round(c.height())), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(h.look.dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return b;
    }

    /** The paused preview at these moments, each of them the frame due. */
    Bitmap[] previews(String name, double slack, long... at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) b[i] = preview(name, slack, at[i]);
        for (int i = 0; i < at.length; i++) {
            int k = i;
            h.look.step(name + "-" + at[i], () -> isDue(name, b[k], at[k], slack));
        }
        return b;
    }

    /** When each frame of a film is shown, in ms, as the file itself says. */
    private static List<Double> clock(String film) throws Exception {
        android.media.MediaExtractor x = new android.media.MediaExtractor();
        List<Double> at = new ArrayList<>();
        try {
            if (film.startsWith("content:")) x.setDataSource(Look.app(), Uri.parse(film), null);
            else x.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).startsWith("video/")) x.selectTrack(i);
            }
            while (x.getSampleTime() >= 0) { at.add(x.getSampleTime() / 1000.0); x.advance(); }
        } finally { x.release(); }
        java.util.Collections.sort(at);
        return at;
    }

    /** Every frame of a film from {@code from} to {@code to}, read one after the other, with its time. */
    List<Seen> frames(String film, double from, double to, List<Double> times) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        List<Seen> all = new ArrayList<>();
        List<Double> at = clock(film);
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < at.size(); i++) {
                if (at.get(i) < from || at.get(i) > to) continue;
                Bitmap b = r.getFrameAtIndex(i);
                if (b == null) throw new AssertionError("frame " + i + " of the film cannot be read");
                Seen s = read(b);
                b.recycle();
                all.add(s);
                times.add(at.get(i));
                said.append(Math.round(at.get(i))).append(' ').append(s.film == 0 ? '-' : s.film).append(Math.round(s.frame * 10) / 10.0).append(", ");
            }
            h.look.info("the film has " + at.size() + " frames; from " + Math.round(from) + " to " + Math.round(to) + " ms: " + said);
        } finally { r.release(); }
        return all;
    }

    /** The two films the test made: every frame there and in its place, or nothing after this can be trusted. */
    void ownFilms() {
        for (char film : new char[]{'A', 'B'}) h.look.step("0-own-film-" + film, () -> {
            List<Seen> seen = frames(new File(Look.app().getFilesDir(), "TEST_walk_film_" + film + "2.mp4").getPath(), 0, 5000, new ArrayList<>());
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < seen.size(); i++) if (seen.get(i).film != film || Math.abs(seen.get(i).frame - i) > 0.6) wrong.add(i + " is " + seen.get(i));
            if (seen.size() != (film == 'A' ? A_MS : B_MS) * FPS / 1000 || !wrong.isEmpty()) throw new AssertionError(seen.size() + " frames; " + wrong);
        });
    }
}