package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, the looks' colour tables (STU-lookprev), beside StateWalkFilterTest, which has Warm: the preview draws the table the film
 * draws, for every other look that has one, paused, scrubbed and playing; for a cropped clip, a still, half the strength and a clip
 * whose sliders have become effect cards.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLookTablesTest {
    private static final String[] LOOKS = {"Cinematic", "Cool", "Vivid", "Vintage"};
    private static final long[] AT = {1000, 3000, 5000, 7000};
    /** How far two pictures may lie apart, of 255, on the average point: half of Cool moves it by 10 and yet
     * no point by the walk's own limit. Encoded films read here lie 1 to 5 from the preview, up to 2.3 without a look. */
    private static final double NEAR = 6;
    /** From this row down no clip has its moving block: there the look alone is seen, whichever frame the decoder has come to. */
    private static final int CLEAR = 130;

    @Test public void eachLookIsInTheFilmAsInThePreview() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-tables")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            h.open(StateWalkShapeHand.films("look tables", "A2000 B2000 A2000 B2000"));
            Bitmap[] plain = e.sees("0-plain", AT);
            for (int i = 0; i < LOOKS.length; i++) {
                e.filterSheet(i, AT[i]);
                e.inSheet(LOOKS[i]);
                h.look.shot(LOOKS[i]);
                Look.back();
                Look.sleep(1000);
            }
            Bitmap[] seen = e.sees("1-looks", AT);
            for (int i = 0; i < LOOKS.length; i++) {
                int k = i;
                h.look.step("1-" + LOOKS[i] + "-shows", () -> e.changed(LOOKS[k], seen[k], plain[k], 0.1));
            }
            for (int i : new int[]{2, 1}) h.look.step("2-scrubbed-to-" + LOOKS[i], () -> {
                h.letGo();
                h.playhead(AT[i] + 1700);                       // in the next clip, which has another look
                for (long ms = AT[i] + 1600; ms >= AT[i]; ms -= 100) { scrub(e, ms); Look.sleep(40); }
                Look.sleep(3000);
                near(h, "scrubbed to " + LOOKS[i], e.s.now("2-scrubbed-" + LOOKS[i]), seen[i], CLEAR);
            });
            h.look.step("3-playing", () -> playing(h, e, seen, plain));
            String film = h.export();
            for (int i = 0; i < LOOKS.length; i++) film(h, e, film, "4-" + LOOKS[i], AT[i], seen[i]);
            h.end();
        }
    }

    @Test public void shapesStrengthAndCards() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-tables-made")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables made", "A2000 B2000");
            Clip cut = p.getTimeline().getClip(0), half = p.getTimeline().getClip(1);
            cut.setCustomCropBounds(0.2f, 0, 0.6f, 1);
            look(cut, LutManager.BUILTIN_WARM, 1);
            look(half, LutManager.BUILTIN_COOL, 0.5f);
            Clip still = new Clip(Uri.fromFile(StateWalkMaskHand.flat("blue", StateWalkMaskHand.BLUE)), 3_600_000);
            still.setImageClip(true);
            still.setOutPointMs(2000);
            look(still, LutManager.BUILTIN_TEAL_ORANGE, 1);
            p.getTimeline().addClip(still);
            // As older projects have it: the sliders became effect cards when it was reopened, so they come after the table.
            Clip cards = StateWalkShapeHand.clip('A', 2000);
            cards.getEffectStack().setContrast(0.2f);
            cards.getEffectStack().setSaturation(1.3f);
            if (!FxGradeMigration.migrate(cards.getEffectStack(), cards.getOrCreateFx())) throw new AssertionError("no cards were made");
            look(cards, LutManager.BUILTIN_PUNCHY, 1);
            p.getTimeline().addClip(cards);
            h.open(p);
            if (!h.project().getTimeline().getClip(3).getEffectStack().isFxMigrated()) throw new AssertionError("the last clip's sliders are no cards");
            Bitmap[] seen = e.sees("1-made", AT);
            h.look.step("1-black-beside-the-cropped-clip", () -> {
                for (int x : new int[]{8, StateWalkMaskHand.W - 8}) {
                    int c = seen[0].getPixel(x, StateWalkMaskHand.H / 2);
                    h.look.info("beside the cropped clip: " + Integer.toHexString(c));
                    if (Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c))) > 10) throw new AssertionError("beside the cropped clip stands " + Integer.toHexString(c));
                }
            });
            String film = h.export();
            String[] of = {"cropped", "half-strength", "still", "cards"};
            for (int i = 0; i < of.length; i++) film(h, e, film, "2-" + of[i], AT[i], seen[i]);
            h.end();
        }
    }

    /**
     * One order, the table and then the sliders: the colours pulled out under a warm look leave a plain grey. The other way round it is a
     * warm grey. The first clip by the Filter sheet, just now; the second as older projects have it, its sliders on cards.
     */
    @Test public void aLookAndSlidersTogether() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-tables-order")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables order", "A2000 B2000");
            Clip cards = p.getTimeline().getClip(1);
            cards.getEffectStack().setSaturation(0);
            if (!FxGradeMigration.migrate(cards.getEffectStack(), cards.getOrCreateFx())) throw new AssertionError("no cards were made");
            look(cards, LutManager.BUILTIN_WARM, 1);
            h.open(p);
            e.filterSheet(0, AT[0]);
            e.inSheet("Warm");
            e.pullInSheet("Saturation", 0);
            e.pullInSheet("Temperature", 0);      // the chip sets it too, and it colours the grey again
            h.look.shot("warm-and-no-colour");
            Look.back();
            Look.sleep(1000);
            long[] at = {AT[0], AT[1]};
            String[] of = {"sheet", "cards"};
            Bitmap[] seen = e.sees("1-order", at);
            for (int i = 0; i < 2; i++) { int k = i; h.look.step("1-" + of[i] + "-plain-grey", () -> grey(h, "preview, " + of[k], seen[k])); }
            String film = h.export();
            for (int i = 0; i < 2; i++) {
                int k = i;
                h.look.step("2-" + of[i] + "-the-film-is-the-preview", () -> {
                    Bitmap f = e.film(film, "2-" + of[k], new long[]{at[k]}, new Bitmap[]{seen[k]}, 0, 1, StateWalkMaskHand.SAME, false)[0];
                    near(h, of[k] + ", film against preview", f, seen[k], 0);
                    grey(h, "film, " + of[k], f);
                });
            }
            Look.sleep(8000);      // the notice that the film is saved lies over the button at the top for some seconds
            h.leaveAndReopen();
            e.same("3-reopened", at, e.sees("3-reopened", at), seen);
            h.end();
        }
    }

    /** Red, green and blue alike: how far they lie apart on the average point, of 255. */
    private static void grey(StateWalkMaskHand h, String name, Bitmap b) {
        double red = 0, blue = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            red += Color.red(c) - Color.green(c);
            blue += Color.blue(c) - Color.green(c);
        }
        double n = b.getWidth() * (double) b.getHeight();
        String line = String.format(java.util.Locale.ROOT, "%s: red lies %.1f and blue %.1f from green, of 255", name, red / n, blue / n);
        h.look.info(line);
        if (Math.max(Math.abs(red), Math.abs(blue)) / n > 4) throw new AssertionError(line);
    }

    /** Reopened, its cards all taken off, only the table left, and nothing else in the project that needs the GL preview. */
    @Test public void onlyTheTableIsLeft() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-tables-only")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            e.s.ownFilms();
            FaditorProject p = StateWalkShapeHand.films("look tables only", "A2000");
            p.setTrueLayerOrder(false);
            look(p.getTimeline().getClip(0), LutManager.BUILTIN_WARM, 1).setFxMigrated(true);
            h.open(p);
            Bitmap seen = e.see(AT[0], "1-only");
            film(h, e, h.export(), "2-only", AT[0], seen);
            h.end();
        }
    }

    private static EffectStack look(Clip c, String table, float strength) {
        EffectStack s = c.getEffectStack();
        s.setLutEnabled(true);
        s.setLutId(table);
        s.setLutIntensity(strength);
        return s;
    }

    private static void film(StateWalkMaskHand h, StateWalkEditHand e, String film, String name, long at, Bitmap seen) {
        h.look.step(name + "-the-film-is-the-preview", () -> near(h, name + ", film against preview",
                e.film(film, name, new long[]{at}, new Bitmap[]{seen}, 0, 1, StateWalkMaskHand.SAME, false)[0], seen, 0));
    }

    /** From this row down: the colour that lies furthest apart, of 255, on the average point. */
    private static double apart(Bitmap a, Bitmap b, int top) {
        double[] by = new double[3];
        for (int y = top; y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            by[0] += Math.abs(Color.red(p) - Color.red(q));
            by[1] += Math.abs(Color.green(p) - Color.green(q));
            by[2] += Math.abs(Color.blue(p) - Color.blue(q));
        }
        return Math.max(by[0], Math.max(by[1], by[2])) / StateWalkMaskHand.W / (StateWalkMaskHand.H - top);
    }

    private static void near(StateWalkMaskHand h, String name, Bitmap b, Bitmap want, int top) {
        String line = String.format(java.util.Locale.ROOT, "%s: %.1f of 255 apart on the average point", name, apart(b, want, top));
        h.look.info(line);
        if (apart(b, want, top) > NEAR) throw new AssertionError(line);
    }

    /** What a finger on the timeline does. */
    private static void scrub(StateWalkEditHand e, long ms) {
        EditorTimelineView t = e.s.strip();
        Look.main(() -> {
            try {
                Method m = EditorTimelineView.class.getDeclaredMethod("updatePlayheadFromX", float.class, long.class);
                m.setAccessible(true);
                m.invoke(t, t.getWidth() / 2f, ms);
            } catch (ReflectiveOperationException x) { throw new AssertionError(x); }
        });
    }

    /** Played from the start: the screen always has the paused colours of one of the looks, whichever frame a slow decoder has come to. */
    private static void playing(StateWalkMaskHand h, StateWalkEditHand e, Bitmap[] seen, Bitmap[] plain) throws Exception {
        View play = h.a.findViewById(R.id.btn_play_pause);
        h.letGo();
        h.playhead(0);
        Look.sleep(2000);
        Look.main(play::performClick);
        List<String> wrong = new ArrayList<>();
        java.util.Set<String> met = new java.util.TreeSet<>();
        for (int i = 0; i < 60; i++) {
            long from = e.s.head();
            if (from > 7600) break;
            Bitmap b = e.s.now("3-playing-" + i);
            long to = e.s.head();
            int is = 0;
            for (int k = 1; k < seen.length; k++) if (apart(b, seen[k], CLEAR) < apart(b, seen[is], CLEAR)) is = k;
            String line = String.format(java.util.Locale.ROOT, "playing %d, the playhead at %d to %d ms, %s: %.1f of 255 from the paused look, %.1f from the plain clip",
                    i, from, to, LOOKS[is], apart(b, seen[is], CLEAR), apart(b, plain[is], CLEAR));
            h.look.info(line);
            if (apart(b, seen[is], CLEAR) > NEAR) wrong.add(line);
            else met.add(LOOKS[is]);
        }
        Look.main(() -> { if (((com.fadcam.ui.faditor.player.FaditorPlayerManager) Look.get(h.a, "playerManager")).isPlaying()) play.performClick(); });
        Look.sleep(1500);
        h.look.info("looks met while playing: " + met);
        if (met.size() < 3) wrong.add("only these looks were met while playing: " + met);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }
}
