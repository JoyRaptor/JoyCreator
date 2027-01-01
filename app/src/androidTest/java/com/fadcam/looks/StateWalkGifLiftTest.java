package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STATE walk, a moving GIF lifted from the film's track to a layer (STU-giflift): a square that is red, green and yellow for 400 ms each,
 * and nothing round it. On the layer the film under it shows round the square, paused, in the finished film and after the project is
 * opened again. It stands where every lifted clip stands, small at the top right, and one Undo puts the GIF back on the track.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifLiftTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFFE0C020};
    private static final int EACH = 400, W = StateWalkMaskHand.W, H = StateWalkMaskHand.H;
    private static final long[] AT = {300, 600, 1000, 1400};

    private StateWalkMaskHand h;
    private StateWalkFilmHand f;

    /** A square in the middle, a third as wide and as high as the picture; see-through round it. */
    static File gif(String name, int w, int high, int pictures, int ms) throws Exception {
        int[][] px = new int[COLOURS.length][w * high];
        for (int i = 0; i < px.length; i++) for (int y = high / 3; y < high * 2 / 3; y++) Arrays.fill(px[i], y * w + w / 3, y * w + w * 2 / 3, COLOURS[i]);
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            frames.add(px[i % px.length]);
            each.add(ms);
        }
        File out = new File(Look.app().getCacheDir(), name + ".gif");
        Files.write(out.toPath(), GifEncoder.encode(frames, each, w, high, 0));
        return out;
    }

    /**
     * The emulator's own decoder loses pictures on their way to an export, above all the first ones after a start or a cut (the eighth was the
     * last, run 53162311250): no moment compared with the finished film may be one of those.
     */
    static void lateEnough(StateWalkMaskHand h, long[] at) {
        Timeline t = h.project().getTimeline();
        long least = Long.MAX_VALUE;
        for (long ms : at) for (int i = 0; i < t.getClipCount(); i++) if (t.getClipStartMs(i) <= ms) least = Math.min(least, ms - t.getClipStartMs(i));
        h.look.info("the finished film is looked at no sooner than " + least + " ms after a start or a cut: the emulator's decoder may lose the first eight pictures there, and now and then a later one");
        if (least < 300) throw new AssertionError("a moment only " + least + " ms after a start or a cut tells nothing here");
    }

    private static int apart(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b));
    }

    /** Where the square of this colour is, its edges where more than half of a row or column of it is. */
    private static RectF square(Bitmap b, int colour) {
        int l = W, t = H, r = -1, u = -1;
        for (int x = 0; x < W; x++) { int n = 0; for (int y = 0; y < H; y++) if (apart(b.getPixel(x, y), colour) < 90) n++; if (n > H / 12) { l = Math.min(l, x); r = x; } }
        for (int y = 0; y < H; y++) { int n = 0; for (int x = 0; x < W; x++) if (apart(b.getPixel(x, y), colour) < 90) n++; if (n > W / 12) { t = Math.min(t, y); u = y; } }
        return r < 0 || u < 0 ? null : new RectF(l, t, r + 1, u + 1);
    }

    private static boolean near(RectF a, RectF b) {
        return a != null && b != null && Math.abs(a.left - b.left) < 9 && Math.abs(a.top - b.top) < 9 && Math.abs(a.right - b.right) < 9 && Math.abs(a.bottom - b.bottom) < 9;
    }

    /** Where the square is once its clip was lifted: the clip gets the place and the size of a picture in the picture. */
    private static RectF lifted() {
        float x = OverlayVideoPreviewView.DEFAULT_X * W, y = OverlayVideoPreviewView.DEFAULT_Y * H, w = OverlayVideoPreviewView.DEFAULT_SCALE * W / 6, high = OverlayVideoPreviewView.DEFAULT_SCALE * H / 6;
        return new RectF(x - w, y - high, x + w, y + high);
    }

    /** The square where it is due, and round it the film as it is without the GIF. */
    private void due(String when, Bitmap seen, int n, Bitmap bare) {
        RectF was = lifted();
        RectF is = square(seen, COLOURS[n]);
        int all = 0, other = 0;
        for (int y = 0; y < H; y += 2) for (int x = 0; x < W; x += 2) {
            if (x > was.left - 12 && x < was.right + 12 && y > was.top - 12 && y < was.bottom + 12) continue;
            all++;
            if (apart(seen.getPixel(x, y), bare.getPixel(x, y)) > 90) other++;
        }
        double share = other / (double) all;
        h.look.info(when + ": the square " + is + ", due " + was + "; round it " + Math.round(share * 1000) / 10.0 + "% is not the film");
        if (!near(is, was)) throw new AssertionError(when + " the square is " + is + ", due " + was);
        if (share > 0.03) throw new AssertionError(when + " the film does not show round the square: " + Math.round(share * 100) + "% is something else");
    }

    private Timeline timeline() { return h.project().getTimeline(); }

    private String told() {
        Timeline t = timeline();
        return StateWalkGifLiftHand.clips(t) + " clips, " + t.getOverlayClips().size() + " film layers, " + t.getSpriteOverlays().size() + " sprites";
    }

    /** When what was lifted begins, as a film layer or as a sprite. */
    private long begins() {
        for (SpriteOverlayItem s : timeline().getSpriteOverlays()) return s.getStartMs();
        for (Clip c : timeline().getOverlayClips()) return c.getOverlayStartMs();
        throw new AssertionError("nothing was lifted: " + told());
    }

    /** The Move drawer's arrow up. */
    private void byTheButton() {
        f.tapClip(0, 1500);
        h.press(h.a.findViewById(R.id.tool_move));
        Look.sleep(1000);
        h.look.tap(h.a.findViewById(R.id.move_layer_up));
    }

    private void drawerAway() {
        boolean[] up = {false};
        Look.main(() -> { View v = h.a.findViewById(R.id.move_layer_up); up[0] = v != null && v.isShown(); });
        if (up[0]) Look.back();
        Look.sleep(1500);
    }

    /** In a film without a layer: a film carried up becomes a layer as a GIF does, and a clip let go a little above the track falls back. */
    private void byTheFinger() {
        int steps = h.steps();
        String gif = timeline().getClip(0).getId(), film = timeline().getClip(1).getId();
        h.look.step("a-little-up-falls-back", () -> {
            carry(0, 4, "a-little-up");
            Look.sleep(2000);
            if (timeline().getClipCount() != 2 || !gif.equals(timeline().getClip(0).getId()) || h.steps() != steps) throw new AssertionError("let go a little above the track: " + told());
        });
        h.look.step("a-film-makes-a-layer", () -> {
            carry(1, 26, "held-film");
            Look.sleep(3000);
            h.look.info("the film carried up: " + told());
            h.look.shot("film-lifted");
            if (timeline().getClipCount() != 1 || timeline().getOverlayClips().size() != 1 || !film.equals(timeline().getOverlayClips().get(0).getId()))
                throw new AssertionError("the film carried up: " + told());
            if (h.steps() != steps + 1) throw new AssertionError("the film took " + (h.steps() - steps) + " steps");
        });
        h.letGo();
        h.undoTo(steps);
        Look.sleep(1500);
        if (timeline().getClipCount() != 2 || !timeline().getOverlayClips().isEmpty()) throw new AssertionError("after Undo of the film: " + told());
        carry(0, 26, "held");
    }

    /** Held until it lifts, and let go so many dp above the track. */
    private void carry(int clip, int above, String name) {
        h.letGo();
        h.playhead(timeline().getClipStartMs(clip));
        Look.sleep(800);
        float dp = Look.app().getResources().getDisplayMetrics().density;
        RectF bar = f.bar(clip);
        float x = bar.left + Math.min(60 * dp, bar.width() / 2), y = bar.centerY(), up = bar.top - above * dp;
        long down = SystemClock.uptimeMillis();
        Look.touch(down, MotionEvent.ACTION_DOWN, x, y);
        Look.sleep(1000);
        for (int i = 1; i <= 16; i++) { Look.touch(down, MotionEvent.ACTION_MOVE, x, y + (up - y) * i / 16); Look.sleep(25); }
        Look.sleep(500);
        try { h.look.shot(name); } catch (Exception e) { h.look.info("no picture of the held clip: " + e); }
        Look.touch(down, MotionEvent.ACTION_UP, x, up);
    }

    private void putIn(File gif) {
        h.playhead(0);
        Look.sleep(800);
        Look.call(h.a, "onImageAssetPicked", Uri.fromFile(gif));
        for (int i = 0; i < 120 && timeline().getClipCount() == 1; i++) Look.sleep(500);
        if (timeline().getClipCount() != 2) throw new AssertionError("the GIF is not on the track: " + told());
        Look.sleep(3000);
    }

    private interface Lift { void go(); }

    private void walk(String group, Lift lift) throws Exception {
        File gif = gif(group, 320, 180, 3, EACH);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films(group, "B4000"));
            Bitmap[] bare = h.previews("bare", AT);
            putIn(gif);
            RectF[] was = new RectF[COLOURS.length];
            h.look.step("on-the-track", () -> {
                for (int i = 0; i < was.length; i++) {
                    was[i] = square(h.preview(AT[i], "track"), COLOURS[i]);
                    h.look.info("on the track at " + AT[i] + " ms the square is " + was[i]);
                    if (was[i] == null) throw new AssertionError("no square at " + AT[i]);
                }
            });
            int steps = h.steps();
            lift.go();
            for (int i = 0; i < 40 && StateWalkGifLiftHand.clips(timeline()) == 2; i++) Look.sleep(500);
            Look.sleep(3000);
            h.look.shot("lifted");
            drawerAway();
            h.look.step("lifted", () -> {
                h.look.info("lifted: " + told() + ", from " + begins() + " ms, " + (h.steps() - steps) + " steps");
                if (StateWalkGifLiftHand.clips(timeline()) != 1 || timeline().getOverlayClips().size() + timeline().getSpriteOverlays().size() != 1) throw new AssertionError(told());
                if (begins() > 60) throw new AssertionError("it begins at " + begins());
                if (h.steps() != steps + 1) throw new AssertionError("it took " + (h.steps() - steps) + " steps");
            });
            long[] at = new long[AT.length];
            for (int i = 0; i < at.length; i++) at[i] = begins() + AT[i];
            Bitmap[] seen = h.previews("lifted", at);
            for (int i = 0; i < at.length; i++) {
                int k = i;
                h.look.step("paused-" + AT[i], () -> due("paused at " + AT[k], seen[k], k % 3, bare[k]));
            }
            h.look.step("one-undo", () -> {
                h.letGo();
                h.undoTo(steps);
                Look.sleep(1500);
                if (timeline().getClipCount() != 2 || !timeline().getOverlayClips().isEmpty() || !timeline().getSpriteOverlays().isEmpty()) throw new AssertionError("after Undo: " + told());
                if (!near(square(h.preview(AT[0], "undone"), COLOURS[0]), was[0])) throw new AssertionError("after Undo the GIF is not as it was");
                h.redoTo(steps + 1);
                Look.sleep(1500);
                due("done again", h.preview(at[1], "redone"), 1, bare[1]);
            });
            h.look.step("finished-film", () -> {
                lateEnough(h, at);
                h.filmIsThePreview(h.export(), "lifted", at, seen);
            });
            h.look.step("opened-again", () -> {
                h.leaveAndReopen();
                for (int i = 0; i < 2; i++) due("opened again at " + AT[i], h.preview(at[i], "again"), i, bare[i]);
            });
            h.end();
        } finally { gif.delete(); }
    }

    @Test public void byTheButtonInTheMoveDrawer() throws Exception { walk("walk-gif-lift-button", this::byTheButton); }

    @Test public void heldAndCarriedUp() throws Exception { walk("walk-gif-lift-carry", this::byTheFinger); }

    /** Cancel while its pictures are made ready: it lies where it was, and there is nothing to undo. */
    @Test public void cancelLeavesItOnTheTrack() throws Exception {
        String group = "walk-gif-lift-cancel";
        File gif = gif(group, 400, 225, 170, 40);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            f = new StateWalkFilmHand(h);
            h.open(StateWalkShapeHand.films(group, "B4000"));
            putIn(gif);
            int steps = h.steps();
            String id = timeline().getClip(0).getId();
            h.look.step("cancel", () -> {
                byTheButton();
                h.look.tap(h.look.want(h.a.getString(android.R.string.cancel), 8000));
                Look.sleep(6000);
                h.look.shot("cancelled");
                if (timeline().getClipCount() != 2 || !id.equals(timeline().getClip(0).getId()) || !timeline().getOverlayClips().isEmpty() || !timeline().getSpriteOverlays().isEmpty())
                    throw new AssertionError("after Cancel: " + told());
                if (h.steps() != steps) throw new AssertionError("Cancel left " + (h.steps() - steps) + " steps");
            });
            h.end();
        } finally { gif.delete(); }
    }
}