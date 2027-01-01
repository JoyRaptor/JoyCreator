package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.fx.FxGradeMigration;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * STATE walk (STU-pipstays): a small film over a blue one is seen only while it is due, also when its first picture comes after its end:
 * played past, and the playhead put into it and out again at once. It stayed on the preview until something was touched. The film underneath has
 * an effect card, so the GL preview runs and takes the small film's player. The exported film must not have it there either.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPipStaysTest {
    /** So short that no player has a picture of it in time. */
    private static final long LONG = 5000, FROM = 1000, TO = 1250;
    /** Played to its end before that picture comes: while it still played, the next moment took the small film away again. */
    private static final long SOON = 1600;

    private static FaditorProject project(String name, long ms, boolean small) throws Exception {
        FaditorProject p = StateWalkMaskHand.film(name, ms);
        Clip under = p.getTimeline().getClip(0);
        under.getEffectStack().setSaturation(0.7f);
        if (!FxGradeMigration.migrate(under.getEffectStack(), under.getOrCreateFx())) throw new AssertionError("no card was made");
        if (!small) return p;
        Clip c = StateWalkShapeHand.clip('A', (int) (TO - FROM));
        c.setAudioMuted(true);
        c.setLayerId("small");
        c.setOverlayStartMs(FROM);
        KeyframeSet at = new KeyframeSet();
        at.getOrCreate(KeyframeSet.X).put(FROM, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.Y).put(FROM, 0.5f, Easing.LINEAR);
        at.getOrCreate(KeyframeSet.SCALE).put(FROM, 0.5f, Easing.LINEAR);
        c.setOverlayTransform(at);
        p.getTimeline().addOverlayClip(c);
        p.getTimeline().getOrCreateTrackFlags("small").zIndex = 3;
        return p;
    }

    private interface Does { void run() throws Exception; }

    /**
     * The project opened anew, this done, and the preview once all has come to rest, 10 s after the small film's player had its first
     * picture. That one must come when the small film is over, or nothing was tried. A slow machine can play right over so short a film without
     * asking for its player at all (run 53115751245): then it is done again.
     */
    private static void isGone(StateWalkMaskHand h, String name, long ms, Bitmap bare, Does does) throws Exception {
        for (int go = 1; go <= 3; go++) if (wasTried(h, name, ms, bare, does)) return;
        throw new AssertionError("NOT TRIED: the small film's player never had a picture");
    }

    private static boolean wasTried(StateWalkMaskHand h, String name, long ms, Bitmap bare, Does does) throws Exception {
        h.open(project("pip stays " + name, ms, true));
        h.letGo();
        h.playhead(0);
        View layer = (View) Look.get(h.a, "overlayVideoLayer");
        if ((Boolean) Look.get(layer, "ownDrawn")) throw new AssertionError("NOT TRIED: the player had a picture before anything was done");
        AtomicLong came = new AtomicLong(-1);
        AtomicBoolean end = new AtomicBoolean();
        Thread eye = new Thread(() -> {
            while (!end.get() && came.get() < 0) {
                if ((Boolean) Look.get(layer, "ownDrawn") || (Boolean) Look.get(layer, "fxRouted")) came.set((Long) Look.get(layer, "currentTimeMs"));
                Look.sleep(1);
            }
        });
        eye.start();
        try {
            does.run();
            for (int i = 0; i < 300 && came.get() < 0; i++) Look.sleep(100);
        } finally {
            end.set(true);
            eye.join(5000);
        }
        Look.sleep(10_000);
        long now = (Long) Look.get(layer, "currentTimeMs");
        h.look.info(name + ": the player's first picture came with the playhead at " + came.get() + " ms, it rests at " + now);
        if (came.get() < 0) return false;
        if (now <= TO || came.get() != now) throw new AssertionError("NOT TRIED: the picture came before the playhead rested");
        Bitmap is = h.glance();
        h.save(is, name);
        h.playhead(now - 200);
        Bitmap touched = h.glance();
        h.save(touched, name + "-playhead-moved");
        h.look.info(name + ": once the playhead is moved it differs on " + StateWalkMaskHand.off(touched, bare));
        h.same(name, is, bare);
        return true;
    }

    /**
     * Nothing plays: the playhead is put into a small film, past it, and into it again, one place at a time. It is seen both times, and
     * where it should be as it slides, not where it was a step before: the same as when the preview is planned once more.
     */
    @Test public void steppedIntoAgainItIsThere() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-again")) {
            new StateWalkEditHand(h).s.ownFilms();
            h.open(project("pip again bare", LONG, false));
            Bitmap bare = h.preview(4000, "bare");
            FaditorProject p = project("pip again", LONG, true);
            Clip c = p.getTimeline().getOverlayClips().get(0);
            c.setOutPointMs(2000);
            c.getOverlayTransform().getOrCreate(KeyframeSet.X).put(FROM, 0.3f, Easing.LINEAR);
            c.getOverlayTransform().getOrCreate(KeyframeSet.X).put(3000, 0.7f, Easing.LINEAR);
            h.open(p);
            long[] at = {1200, 4000, 1200, 2600};
            for (int i = 0; i < at.length; i++) {
                long ms = at[i];
                String name = "step-" + (i + 1) + "-to-" + ms;
                h.look.step(name, () -> asPlannedAgain(h, name, ms, bare, ms != 4000));
            }
            h.end();
        }
    }

    /** The paused playhead put here, and the same place once the preview is planned again: one picture, with the thing in it or not. */
    private static void asPlannedAgain(StateWalkMaskHand h, String name, long ms, Bitmap bare, boolean there) throws Exception {
        asPlannedAgain(h, name, ms, h.preview(ms, name), bare, there);
    }

    private static void asPlannedAgain(StateWalkMaskHand h, String name, long ms, Bitmap is, Bitmap bare, boolean there) throws Exception {
        Look.call(h.a, "syncAdjustmentPreview", ms);
        Look.sleep(2500);
        Bitmap again = h.glance();
        h.save(again, name + "-planned-again");
        double then = StateWalkMaskHand.off(again, bare);
        h.look.info(name + ": it covers " + StateWalkMaskHand.off(is, bare) + ", planned again " + then
                + "; the two differ on " + StateWalkMaskHand.off(is, again));
        if (there ? then < 0.05 : then > StateWalkMaskHand.SAME) throw new AssertionError("NOT TRIED: planned again it covers " + then);
        h.same(name, is, again);
    }

    /** The playhead put past the film's end, as the editor puts it there itself: a bookmark's place ends with the film. */
    private static Bitmap past(StateWalkMaskHand h, long ms, String name) throws Exception {
        h.playhead(2000);
        Look.sleep(500);
        Look.call(h.a, "goPastFilm", ms);
        Look.sleep(4000);
        Bitmap is = h.glance();
        h.save(is, name);
        long at = (Long) Look.get(Look.get(h.a, "overlayVideoLayer"), "currentTimeMs");
        if (at != ms) throw new AssertionError("NOT TRIED: the small film is told " + at + ", not " + ms);
        return is;
    }

    /** The same where the film underneath is over already: a small film that comes and slides after the last clip, nothing playing. */
    @Test public void afterTheLastClipItIsThere() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-after-last")) {
            new StateWalkEditHand(h).s.ownFilms();
            FaditorProject p = project("pip after the last clip", 2000, true);
            Clip c = p.getTimeline().getOverlayClips().get(0);
            c.setOutPointMs(2000);
            c.setOverlayStartMs(3000);
            KeyframeSet at = new KeyframeSet();
            at.getOrCreate(KeyframeSet.X).put(3000, 0.3f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.X).put(5000, 0.7f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.Y).put(3000, 0.5f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.SCALE).put(3000, 0.5f, Easing.LINEAR);
            c.setOverlayTransform(at);
            h.open(p);
            h.letGo();
            Bitmap bare = past(h, 2500, "before-it");
            for (long ms : new long[]{3200, 4600}) {
                h.look.step("after-the-last-clip-" + ms, () -> asPlannedAgain(h, "after-the-last-clip-" + ms, ms, past(h, ms, "after-the-last-clip-" + ms), bare, true));
            }
            h.end();
        }
    }

    /** A sheet of two cells, a red one and a yellow one, half a second each, that the GL preview draws: pinned by a corner, or with an effect. */
    private static FaditorProject cells(String name, boolean pinned) throws Exception {
        FaditorProject p = project(name, LONG, false);
        File art = new File(Look.app().getFilesDir(), "TEST_walk_two_cells.png");
        Bitmap two = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(two);
        Paint ink = new Paint();
        ink.setColor(StateWalkMaskHand.RED);
        on.drawRect(0, 0, 200, 200, ink);
        ink.setColor(StateWalkMaskHand.YELLOW);
        on.drawRect(200, 0, 400, 200, ink);
        try (FileOutputStream out = new FileOutputStream(art)) { two.compress(Bitmap.CompressFormat.PNG, 100, out); }
        SpriteSheet sheet = new SpriteSheet("walk-two-cells", "Cells", Uri.fromFile(art).toString());
        sheet.setGrid(2, 1);
        SpriteSheet.Preset turn = new SpriteSheet.Preset("turn", "Turn");
        turn.fps = 2f;
        turn.frames.add(0);
        turn.frames.add(1);
        sheet.getPresets().add(turn);
        p.getSpriteSheets().add(sheet);
        SpriteOverlayItem s = SpriteOverlayItem.create(sheet.getId());
        s.getFrameTrack().put(FrameTrack.Key.ofPreset(0, "turn"));
        s.setTimeRange(0, LONG);
        s.setSizeFraction(0.6f);
        s.setCenter(0.5f, 0.5f);
        s.setLayerId("cells");
        if (pinned) {
            s.setCornerPin(0, 0, 0.05f);
        } else {
            EffectStack look = new EffectStack();
            look.setSaturation(0.9f);
            FxStack fx = new FxStack();
            if (!FxGradeMigration.migrate(look, fx)) throw new AssertionError("no card was made for the sprite");
            s.setFx(fx);
        }
        p.getTimeline().addSpriteOverlay(s);
        p.getTimeline().getOrCreateTrackFlags("cells").zIndex = 3;
        return p;
    }

    /** Nothing plays: a sprite the GL preview draws shows the cell of the place the playhead was put to, not the one of the step before. */
    @Test public void aSpriteShowsTheCellOfThisPlace() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-sprite-cell")) {
            h.open(project("sprite bare", LONG, false));
            Bitmap bare = h.preview(4000, "bare");
            for (boolean pinned : new boolean[]{true, false}) {
                String kind = pinned ? "pinned" : "with-effect";
                h.open(cells("sprite " + kind, pinned));
                for (long ms : new long[]{1250, 1750, 2250}) {
                    h.look.step(kind + "-cell-at-" + ms, () -> asPlannedAgain(h, kind + "-cell-at-" + ms, ms, bare, true));
                }
            }
            h.end();
        }
    }

    /**
     * Played over a cut with a small film on each side of it, left up to the cut, right from there on. How often each was seen while due is told,
     * not judged: how soon a player has its first picture is another matter. Neither may stand there once all is played.
     */
    @Test public void playedOverACutWithOneOnEachSide() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-cut")) {
            new StateWalkEditHand(h).s.ownFilms();
            FaditorProject none = overACut("pip cut bare", false);
            h.open(none);
            Bitmap bare = h.preview(500, "bare");
            h.open(overACut("pip cut", true));
            h.letGo();
            h.playhead(0);
            View layer = (View) Look.get(h.a, "overlayVideoLayer");
            View play = h.a.findViewById(R.id.btn_play_pause);
            Look.main(play::performClick);
            int[] looks = new int[2], seen = new int[2], other = new int[2];
            long end = android.os.SystemClock.uptimeMillis() + 90_000;
            long ms = 0, moved = android.os.SystemClock.uptimeMillis();
            while (android.os.SystemClock.uptimeMillis() < end) {
                long was = (Long) Look.get(layer, "currentTimeMs");
                Bitmap now = h.glance();
                long is = (Long) Look.get(layer, "currentTimeMs");
                if (is != ms) { ms = is; moved = android.os.SystemClock.uptimeMillis(); }
                if (ms > 0 && android.os.SystemClock.uptimeMillis() - moved > 6000) break;
                int side = was > 1200 && is < 4900 ? 0 : was > 5200 && is < 8900 ? 1 : -1;
                if (side < 0) continue;
                boolean left = half(now, bare, 0) > 0.1, right = half(now, bare, 1) > 0.1;
                looks[side]++;
                if (side == 0 ? left : right) seen[side]++;
                if (side == 0 ? right : left) other[side]++;
                h.look.info("played at " + was + " to " + is + " ms: left " + left + ", right " + right);
            }
            for (int s = 0; s < 2; s++) {
                h.look.info((s == 0 ? "before" : "after") + " the cut: seen in " + seen[s] + " of " + looks[s] + " looks, the other one in " + other[s]);
            }
            Look.sleep(8000);
            Bitmap rest = h.glance();
            h.save(rest, "played-out");
            h.look.step("nothing-stands-there-at-the-end", () -> h.same("played out", rest, bare));
            for (long at : new long[]{3000, 7000}) {
                h.look.step("paused-beside-the-cut-" + at, () -> asPlannedAgain(h, "paused-beside-the-cut-" + at, at, bare, true));
            }
            h.end();
        }
    }

    /** How much of the left (0) or right (1) half of the picture is unlike the one without small films. */
    private static double half(Bitmap now, Bitmap bare, int side) {
        return StateWalkMaskHand.off(wide(now, side), wide(bare, side));
    }

    private static Bitmap wide(Bitmap b, int side) {
        int w = StateWalkMaskHand.W / 2;
        return Bitmap.createScaledBitmap(Bitmap.createBitmap(b, side * w, 0, w, StateWalkMaskHand.H), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
    }

    /** Ten seconds of blue, cut in the middle, the second half a clip of its own; a small film from 1 to 5 s and one from 5 to 9 s. */
    private static FaditorProject overACut(String name, boolean small) throws Exception {
        FaditorProject p = project(name, 5000, false);
        Clip second = project(name + " second", 5000, false).getTimeline().getClip(0);
        p.getTimeline().addClip(second);
        for (int i = 0; small && i < 2; i++) {
            long from = i == 0 ? 1000 : 5000;
            Clip c = StateWalkShapeHand.clip('A', 4000);
            c.setAudioMuted(true);
            c.setLayerId("small" + i);
            c.setOverlayStartMs(from);
            KeyframeSet at = new KeyframeSet();
            at.getOrCreate(KeyframeSet.X).put(from, i == 0 ? 0.25f : 0.75f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.Y).put(from, 0.5f, Easing.LINEAR);
            at.getOrCreate(KeyframeSet.SCALE).put(from, 0.45f, Easing.LINEAR);
            c.setOverlayTransform(at);
            p.getTimeline().addOverlayClip(c);
            p.getTimeline().getOrCreateTrackFlags("small" + i).zIndex = 3 + i;
        }
        return p;
    }

    @Test public void itIsGoneAfterItsEnd() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-stays")) {
            new StateWalkEditHand(h).s.ownFilms();
            h.open(project("pip stays bare", LONG, false));
            Bitmap bare = h.preview(4000, "bare");
            h.look.step("played-past", () -> isGone(h, "played-past", SOON, bare, () -> {
                View play = h.a.findViewById(R.id.btn_play_pause);
                Look.main(play::performClick);
            }));
            h.look.step("stepped-over", () -> isGone(h, "stepped-over", LONG, bare, () -> {
                Look.call(h.a, "seekMarkerPosition", FROM + 100);
                Look.sleep(50);
                Look.call(h.a, "seekMarkerPosition", 4000L);
            }));
            h.look.step("there-while-due", () -> {
                double there = StateWalkMaskHand.off(h.preview(FROM + 100, "due"), bare);
                h.look.info("while it is due it covers " + there);
                if (there < 0.1) throw new AssertionError("it is not seen while it is due: " + there);
            });
            h.look.step("the-film-has-it-only-while-due", () -> {
                String film = h.export();
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
                    else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
                    for (long ms : new long[]{500, FROM + 100, TO + 150, 3000, LONG - 200}) {
                        Bitmap f = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                        if (f == null) throw new AssertionError("no frame at " + ms);
                        f = Bitmap.createScaledBitmap(f.copy(Bitmap.Config.ARGB_8888, false), StateWalkMaskHand.W, StateWalkMaskHand.H, true);
                        h.save(f, "film-" + ms);
                        double off = StateWalkMaskHand.off(f, bare);
                        h.look.info("the film at " + ms + " ms is unlike the one without it on " + off);
                        boolean due = ms >= FROM && ms <= TO;
                        if (due ? off < 0.1 : off > StateWalkMaskHand.SAME) throw new AssertionError("the film at " + ms + " ms " + (due ? "has not got it: " : "has it, or something else: ") + off);
                    }
                } finally { r.release(); }
            });
            h.end();
        }
    }
}
