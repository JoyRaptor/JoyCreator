package com.fadcam.looks;

import android.graphics.Bitmap;
import android.view.Choreographer;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, a title changed with its drawer open (row 382): after a touch of the case button the picture shows the old words or the
 * new ones, never both; none for one frame of the screen at most (the limit accepted for the hand-over). The title is drawn by the effects chain until the change and by its own view after it, and the chain's next
 * picture takes up to some seconds on the emulator, so there the moment between the two can be looked at. A look takes about a second there, so the app's own frames are counted too:
 * in each, whether the title's view is seen and whether the chain's picture has words.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkCaseDoubleTest {
    private static final String CASE = "Letter case: %s. Tap to change.";
    private static final String[] CASES = {"Normal case", "Capitalise first letters", "All caps", "Small caps", "Normal case"};
    /** Run 52957268643: a clean look is at most 9 points from the old words or the new, a doubled one 75 to 381. */
    private static final int LOOKS = 16, MOST = 40;

    /** Every frame of the app from a change on: is the title in the chain's picture, is its own view seen. */
    private static final class Frames implements Choreographer.FrameCallback {
        private final List<ViewGroup> layers = new ArrayList<>();
        private final TextureView chain;
        private final TextOverlayItem title;
        final StringBuilder said = new StringBuilder();
        int full, none, both, own, longestNone, longestBoth;
        long noneMs;
        private int run;
        private long first, since, last;
        private String was = "";
        private boolean on;

        Frames(StateWalkMaskHand h, TextOverlayItem title) {
            this.title = title;
            chain = h.a.findViewById(R.id.fx_preview_view);
            for (String name : new String[]{"overlayLayer", "overlayLayerBelow"}) if (Look.get(h.a, name) instanceof ViewGroup) layers.add((ViewGroup) Look.get(h.a, name));
            Look.main(() -> { full = words(); on = true; Choreographer.getInstance().postFrameCallback(this); });
        }

        private int words() {
            Bitmap b = chain.isAvailable() && chain.isShown() ? chain.getBitmap(StateWalkTitleHand.W, StateWalkTitleHand.H) : null;
            return b == null ? 0 : StateWalkTitleHand.white(b, 0f, 1f);
        }

        private boolean own() {
            for (ViewGroup g : layers) for (int i = 0; i < g.getChildCount(); i++) {
                View v = g.getChildAt(i);
                if (v.getTag() == title && v.isShown() && v.getAlpha() > 0f) return true;
            }
            return false;
        }

        @Override public void doFrame(long ns) {
            if (!on) return;
            long ms = ns / 1_000_000;
            if (first == 0) first = ms;
            boolean own = own(), chained = words() > full / 3;
            String is = own ? chained ? "BOTH" : "own" : chained ? "chain" : "NONE";
            if ("NONE".equals(was)) noneMs += ms - last;
            last = ms;
            if (!is.equals(was)) { end(ms); was = is; since = ms; run = 0; }
            run++;
            if ("own".equals(is)) this.own++;
            if ("NONE".equals(is)) { none++; longestNone = Math.max(longestNone, run); }
            if ("BOTH".equals(is)) { both++; longestBoth = Math.max(longestBoth, run); }
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void end(long ms) {
            if (run > 0) said.append(was).append(' ').append(run).append(" (").append(since - first).append('-').append(ms - first).append(" ms), ");
        }

        void stop() { Look.main(() -> { on = false; end(last); }); }
    }

    /** Points white in one of the two and not in the other, where the title is. */
    private static int apart(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = Math.round(0.3f * StateWalkTitleHand.H); y < 0.7f * StateWalkTitleHand.H; y++) for (int x = 0; x < StateWalkTitleHand.W; x++) {
            if (StateWalkTitleHand.isWhite(a.getPixel(x, y)) != StateWalkTitleHand.isWhite(b.getPixel(x, y))) n++;
        }
        return n;
    }

    @Test public void neverBoth() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-case-double")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject project = StateWalkTitleHand.films("case double", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(project);
            TextOverlayItem o = t.addTitle(500, "the wide river");
            int[] compared = {0};
            for (int c = 1; c < CASES.length; c++) {
                String was = CASES[c - 1], is = CASES[c];
                h.playhead(600);
                t.drawer(o, 0.5f, 0.5f, "Text");
                // The chain gives the title up only while its keyboard is up, and since d76c65bdbf one tap opens the drawer without it: a tap on the words.
                h.touchPicture(0.5f, 0.5f);
                Look.sleep(3000);
                Bitmap old = h.glance();
                Frames f = new Frames(h, o);
                h.pressInDrawer(String.format(CASE, was));
                List<Bitmap> seen = new ArrayList<>();
                for (int i = 0; i < LOOKS; i++) seen.add(h.glance());
                f.stop();
                Look.sleep(12000);
                Bitmap now = h.glance();
                h.look.want(String.format(CASE, is), 5000);
                t.save(old, c + "-old");
                t.save(now, c + "-new");
                h.look.info(is + ": the app's frames: " + f.said + "at first " + f.full + " white points in the chain's picture; none " + f.none + " frames, " + f.noneMs + " ms; both " + f.both);
                h.look.step(c + "-each-frame", () -> {
                    if (f.full < 100) throw new AssertionError("before the change the chain did not draw the title, nothing was tried");
                    if (f.own == 0) throw new AssertionError("the title never went from the chain to its own view, nothing was tried");
                    if (f.longestNone > 1 || f.longestBoth > 1) throw new AssertionError(is + ": without a title for " + f.longestNone + " frames running (" + f.noneMs + " ms), with two for " + f.longestBoth);
                });
                int all = apart(old, now), worst = 0, at = -1, bare = 0;
                StringBuilder said = new StringBuilder();
                for (int i = 0; i < LOOKS; i++) {
                    int a = apart(seen.get(i), old), b = apart(seen.get(i), now);
                    said.append(a).append('/').append(b).append(' ');
                    // No words at all: this look fell on the one frame each-frame allows (run 53014116257, look 0 of Small caps).
                    if (StateWalkTitleHand.white(seen.get(i), 0.3f, 0.7f) < 60) { bare++; t.save(seen.get(i), c + "-bare-" + i); continue; }
                    if (Math.min(a, b) > worst) { worst = Math.min(a, b); at = i; }
                }
                if (at >= 0) t.save(seen.get(at), c + "-worst-" + at);
                h.look.info(is + ": old and new are " + all + " points apart; each look from the old/from the new: " + said);
                int most = worst, look = at, empty = bare;
                h.look.info(is + ": looks with no title " + empty + " of " + LOOKS);
                h.look.step(c + "-one-bare-look-at-most", () -> { if (empty > 1) throw new AssertionError(is + ": " + empty + " looks with no title"); });
                // All caps and Small caps can stand close together: too little apart says nothing.
                if (all > 120) {
                    compared[0]++;
                    h.look.step(c + "-never-both", () -> {
                        if (most > MOST) throw new AssertionError(is + ": look " + look + " is neither the old words nor the new, " + most + " points of " + all);
                    });
                }
                Bitmap open = now;
                Bitmap closed = h.preview(600, c + "-closed");
                h.look.step(c + "-open-is-closed", () -> {
                    int off = apart(open, closed);
                    h.look.info(is + ": the open drawer's words are " + off + " points from the closed preview's");
                    if (StateWalkTitleHand.white(open, 0.3f, 0.7f) > 1.25f * StateWalkTitleHand.white(closed, 0.3f, 0.7f)) throw new AssertionError(is + ": more white with the drawer open");
                });
            }
            h.look.step("enough-compared", () -> { if (compared[0] < 3) throw new AssertionError(compared[0] + " changes compared"); });
            h.end();
        }
    }
}
