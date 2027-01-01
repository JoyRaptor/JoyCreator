package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;

import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.util.Locale;
import java.util.concurrent.Callable;

/**
 * What the walks of the looks' colour tables share (StateWalkLookTables, StateWalkLookPlay, StateWalkLookShapes, StateWalkLookOrder).
 * They were one class until 12-31, which took longer than the 15 minutes the cloud gives a class.
 *
 * <p>Everything that takes time is said in the log as it begins and as it ends, with its seconds ("TIME" lines): what began and did
 * not end is where a walk stands still. The export's own progress is in the app's "EXPORT_PACE" lines.</p>
 */
final class StateWalkLookHand implements AutoCloseable {
    static final String[] LOOKS = {"Cinematic", "Cool", "Vivid", "Vintage"};
    static final long[] AT = {1000, 3000, 5000, 7000};
    /** How far two pictures may lie apart, of 255, on the average point: half of Cool moves it by 10 and yet
     * no point by the walk's own limit. Encoded films read here lie 1 to 5 from the preview, up to 2.3 without a look. */
    static final double NEAR = 6;
    /** From this row down no clip has its moving block: there the look alone is seen, whichever frame the decoder has come to. */
    static final int CLEAR = 130;

    final StateWalkMaskHand h;
    final StateWalkEditHand e;
    private final String group;

    StateWalkLookHand(String group) {
        this.group = group;
        h = new StateWalkMaskHand(group);
        e = new StateWalkEditHand(h);
    }

    @Override public void close() { h.close(); }

    /** Said as it begins and as it ends. */
    <T> T timed(String what, Callable<T> body) throws Exception {
        long from = SystemClock.elapsedRealtime();
        h.look.say("TIME  " + group + ": begins: " + what);
        boolean ended = false;
        try {
            T t = body.call();
            ended = true;
            return t;
        } finally {
            double s = (SystemClock.elapsedRealtime() - from) / 1000.0;
            h.look.say(String.format(Locale.ROOT, "TIME  %s: %s: %s, %.1f s", group, ended ? "ended" : "broke off", what, s));
        }
    }

    void time(String what, Look.Body body) throws Exception {
        timed(what, () -> { body.run(); return null; });
    }

    void step(String name, Look.Body body) throws Exception { time("step " + name, () -> h.look.step(name, body)); }

    void ownFilms() throws Exception { time("own films", () -> e.s.ownFilms()); }

    void open(FaditorProject p) throws Exception { time("open the project", () -> h.open(p)); }

    Bitmap see(long ms, String name) throws Exception { return timed("look at " + name + " at " + ms, () -> e.see(ms, name)); }

    Bitmap[] sees(String name, long... at) throws Exception {
        Bitmap[] b = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++) b[i] = see(at[i], name);
        return b;
    }

    String export() throws Exception { return timed("export", () -> h.export()); }

    /** Four clips, each given its look by the Filter sheet; without and with them, paused: {plain, seen}. */
    Bitmap[][] eachLookChosen() throws Exception { return eachLookChosen("A2000 B2000 A2000 B2000", AT); }

    /** These four clips, seen at these moments, one in each. */
    Bitmap[][] eachLookChosen(String clips, long... at) throws Exception {
        ownFilms();
        open(StateWalkShapeHand.films("look tables", clips));
        Bitmap[] plain = sees("0-plain", at);
        for (int i = 0; i < LOOKS.length; i++) {
            int k = i;
            time("choose " + LOOKS[i], () -> {
                e.filterSheet(k, at[k]);
                e.inSheet(LOOKS[k]);
                h.look.shot(LOOKS[k]);
                Look.back();
                Look.sleep(1000);
            });
        }
        Bitmap[] seen = sees("1-looks", at);
        for (int i = 0; i < LOOKS.length; i++) {
            int k = i;
            step("1-" + LOOKS[i] + "-shows", () -> e.changed(LOOKS[k], seen[k], plain[k], 0.1));
        }
        return new Bitmap[][]{plain, seen};
    }

    void film(String film, String name, long at, Bitmap seen) throws Exception {
        step(name + "-the-film-is-the-preview", () -> near(name + ", film against preview",
                e.film(film, name, new long[]{at}, new Bitmap[]{seen}, 0, 1, StateWalkMaskHand.SAME, false)[0], seen, 0));
    }

    static EffectStack look(Clip c, String table, float strength) {
        EffectStack s = c.getEffectStack();
        s.setLutEnabled(true);
        s.setLutId(table);
        s.setLutIntensity(strength);
        return s;
    }

    /** From this row down: the colour that lies furthest apart, of 255, on the average point. */
    static double apart(Bitmap a, Bitmap b, int top) {
        double[] by = new double[3];
        for (int y = top; y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            by[0] += Math.abs(Color.red(p) - Color.red(q));
            by[1] += Math.abs(Color.green(p) - Color.green(q));
            by[2] += Math.abs(Color.blue(p) - Color.blue(q));
        }
        return Math.max(by[0], Math.max(by[1], by[2])) / StateWalkMaskHand.W / (StateWalkMaskHand.H - top);
    }

    void near(String name, Bitmap b, Bitmap want, int top) {
        String line = String.format(Locale.ROOT, "%s: %.1f of 255 apart on the average point", name, apart(b, want, top));
        h.look.info(line);
        if (apart(b, want, top) > NEAR) throw new AssertionError(line);
    }
}
