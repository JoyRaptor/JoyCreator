package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, adding at the film's end (STU-pauseshift): with the playhead at the very end a person adds a title, a picture and a
 * drawing sent from JoyBrush, a sprite and a small video. Each is seen and can be edited right away, before the playhead moves, and
 * still when it is put to the same place again; also over a film with a look, which the GL picture draws. One Undo, one Redo.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndAddTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private interface Add { void now() throws Exception; }

    /** A look (Invert) over all of the film: the new thing, on a lane over it, keeps its own colour. */
    private boolean withLook;

    private FaditorProject film(String name) throws Exception {
        FaditorProject p = StateWalkShapeHand.films("end add " + name, "A2000");
        if (withLook) {
            AdjustmentLayer l = new AdjustmentLayer();
            l.setLayerId("effect");
            l.setStartMs(0);
            l.setDurationMs(2000);
            l.getFx().add("invert");
            p.getTimeline().addAdjustmentLayer(l);
        }
        return p;
    }

    private void atTheEnd(String name) throws Exception {
        h.open(film(name));
        h.letGo();
        h.playhead(2000);
        Look.sleep(2000);
        if (e.s.head() != 2000) throw new AssertionError("the playhead is not at the end: " + e.s.head());
    }

    private void told(String name, long from, long to) {
        h.look.info(name + ": added at " + from + "-" + (to == Long.MAX_VALUE ? "open" : to) + ", the playhead at " + e.s.head() + " of "
                + e.s.timeline().getTotalDurationMs() + ", " + e.s.told());
    }

    /** The playhead put where it is already: what the next tick of the clock does too. */
    private void again() { h.playhead(2000); Look.sleep(1500); }

    /** The new object, added with the playhead at the end of a film of 2 s. */
    private TextOverlayItem added(String name, Add add) throws Exception {
        atTheEnd(name);
        List<TextOverlayItem> had = new ArrayList<>(e.s.timeline().getTextOverlays());
        add.now();
        Look.sleep(2500);
        for (TextOverlayItem o : e.s.timeline().getTextOverlays()) if (!had.contains(o)) {
            told(name, o.getStartMs(), o.getEndMs());
            return o;
        }
        throw new AssertionError(name + " was not added");
    }

    private interface Wanted { boolean is(double share); }

    /** How much of the film's picture has this colour: once it is as wanted, or after 20 seconds. Slow is not wrong; how long it took is written. */
    private double share(String name, int colour, Wanted wanted) throws Exception {
        long since = android.os.SystemClock.elapsedRealtime(), took = 0;
        Bitmap b = h.glance();
        while (!wanted.is(part(b, colour)) && took < 20_000) {
            Look.sleep(250);
            b = h.glance();
            took = android.os.SystemClock.elapsedRealtime() - since;
        }
        h.save(b, name);
        h.look.shot(name + "-screen");
        double is = part(b, colour);
        h.look.info(name + ": its colour is on " + StateWalkEditHand.pct(is) + " of the picture" + (took == 0 ? "" : ", asked for " + took + " ms"));
        return is;
    }

    private static double part(Bitmap b, int colour) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            if (Math.abs(Color.red(c) - Color.red(colour)) < 40 && Math.abs(Color.green(c) - Color.green(colour)) < 40 && Math.abs(Color.blue(c) - Color.blue(colour)) < 40) n++;
        }
        return n / (double) (b.getWidth() * b.getHeight());
    }

    private void seen(String name, double is, double least) {
        if (is < least) throw new AssertionError(name + " is not seen: its colour is on " + StateWalkEditHand.pct(is));
    }

    /** A finger drags it at once: it goes along. */
    private void dragged(String name, TextOverlayItem o) throws Exception {
        float x = o.getCenterX(), y = o.getCenterY();
        h.dragPicture(0.5f, 0.5f, 0.75f, 0.6f);
        Look.sleep(1500);
        h.look.info(name + ": dragged from " + x + ", " + y + " to " + o.getCenterX() + ", " + o.getCenterY());
        h.look.shot(name + "-dragged");
        if (Math.abs(o.getCenterX() - x) < 0.05f) throw new AssertionError(name + " could not be dragged");
    }

    private void walk(String group, Look.Body body) throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.look.step("added-at-the-end", body);
            h.end();
        }
    }

    @Test public void aTitle() throws Exception {
        walk("walk-end-add-title", () -> {
            double[] before = {0};
            TextOverlayItem o = added("title", () -> { before[0] = share("title-before", Color.WHITE, x -> true); e.s.tool(R.id.tool_text); });
            Look.ins().sendStringSync("MMMMMM");
            Look.sleep(1500);
            double is = share("title-typed", Color.WHITE, x -> x - before[0] >= 0.004);
            h.look.info("the title says \"" + o.getText() + "\"");
            if (!"MMMMMM".equals(o.getText())) throw new AssertionError("typed MMMMMM, the title says \"" + o.getText() + "\"");
            seen("the title", is - before[0], 0.004);
            h.letGo();
            seen("the title, let go", share("title-let-go", Color.WHITE, x -> x - before[0] >= 0.004) - before[0], 0.004);
        });
    }

    @Test public void aPicture() throws Exception { picture("picture", "onOverlayImagePicked", StateWalkMaskHand.YELLOW); }

    /** JoyBrush's drawing comes in by the same door as a picture on a new lane. */
    @Test public void aDrawing() throws Exception { picture("drawing", "onImageAsNewLayerPicked", StateWalkMaskHand.GREEN); }

    private void picture(String name, String door, int colour) throws Exception {
        walk("walk-end-add-" + name, () -> {
            Uri file = Uri.fromFile(StateWalkMaskHand.flat("end-add-" + name, colour));
            int[] steps = {0};
            TextOverlayItem o = added(name, () -> { steps[0] = h.steps(); Look.call(h.a, door, file); });
            seen("the " + name, share(name + "-added", colour, x -> x >= 0.3), 0.3);
            StringBuilder crept = new StringBuilder();
            for (int go = 1; go <= 2; go++) {      // Undo, Redo, Undo again, Redo
                String no = go == 1 ? "" : "-again";
                h.undoTo(steps[0]);
                Look.sleep(1500);
                if (share(name + "-undone" + no, colour, x -> x <= 0.02) > 0.02 || e.s.timeline().getTotalDurationMs() != 2000) {
                    throw new AssertionError("after Undo the " + name + " is still there, or the film is " + e.s.timeline().getTotalDurationMs() + " long");
                }
                if (!withLook) lastPicture(name + "-undone-last" + no);   // the film's own, never black; a look changes its colours
                crept.append(" Undo ").append(e.s.head());
                h.redoTo(steps[0] + 1);
                Look.sleep(1500);
                crept.append(" Redo ").append(e.s.head());
                h.look.info(name + ": the playhead after" + crept);
                seen("after" + crept + " the " + name, share(name + "-redone" + no, colour, x -> x >= 0.3), 0.3);
            }
            if (!crept.toString().equals(" Undo 2000 Redo 2000 Undo 2000 Redo 2000")) throw new AssertionError("the playhead moved from 2000:" + crept);
            again();
            seen("later the " + name, share(name + "-later", colour, x -> x >= 0.3), 0.3);
            dragged(name, o);
            seen("the dragged " + name, share(name + "-after", colour, x -> x >= 0.2), 0.2);
        });
    }

    /** The film's last picture on the screen, never black. */
    private void lastPicture(String name) throws Exception {
        long film = e.s.timeline().getTotalDurationMs(), last = film - 3, since = android.os.SystemClock.elapsedRealtime();
        h.look.info(name + ": the playhead stands at " + e.s.head() + " of " + film);
        Bitmap b = e.s.now(name);
        while (!StateWalkShapeHand.read(b).is(e.s.due(last), 0.6) && android.os.SystemClock.elapsedRealtime() - since < 20_000) { Look.sleep(500); b = e.s.now(name); }
        h.look.shot(name + "-screen");
        e.s.isDue(name, b, last, 0.6);
    }

    private android.view.View play() { return h.a.findViewById(R.id.btn_play_pause); }

    private boolean rolls() {
        boolean[] r = {false};
        Look.main(() -> r[0] = "pause".contentEquals(((android.widget.TextView) play()).getText()));
        return r[0];
    }

    /** Play from the film's end begins at its front; then stopped. */
    private void playBeginsAnew(String name) {
        long from = e.s.head(), at = from;
        Look.main(() -> play().performClick());
        for (int k = 0; k < 600 && (at >= from - 400 || at <= 0); k++) { Look.sleep(20); at = e.s.head(); }
        h.look.info(name + ": Play from " + from + ", soon after the playhead is at " + at + (rolls() ? ", playing" : ", not playing"));
        boolean anew = at > 0 && at < from - 400;
        Look.main(() -> { if ("pause".contentEquals(((android.widget.TextView) play()).getText())) play().performClick(); });
        Look.sleep(1500);
        if (!anew) throw new AssertionError(name + ": Play from " + from + " did not begin at the front, the playhead is at " + at);
    }

    /** Where a drawing added at the end stands: not a moment before its start, from its start on, and when the film plays into it. */
    @Test public void aDrawingsPlace() throws Exception {
        walk("walk-end-add-place", () -> {
            int green = StateWalkMaskHand.GREEN;
            Uri file = Uri.fromFile(StateWalkMaskHand.flat("end-add-place", green));
            int[] steps = {0};
            TextOverlayItem o = added("place", () -> { steps[0] = h.steps(); Look.call(h.a, "onImageAsNewLayerPicked", file); });
            seen("the drawing", share("place-added", green, x -> x >= 0.3), 0.3);
            h.playhead(o.getStartMs() - 1);
            double before = share("place-a-moment-before", green, x -> x <= 0.02);
            if (before > 0.02) throw new AssertionError("the drawing begins at " + o.getStartMs() + " and is seen at " + e.s.head());
            h.playhead(o.getStartMs());
            seen("the drawing at its start", share("place-at-its-start", green, x -> x >= 0.3), 0.3);
            h.playhead(1200);
            Look.main(() -> play().performClick());
            for (int k = 0; k < 600 && e.s.head() < 2600; k++) Look.sleep(20);
            Look.main(() -> play().performClick());
            h.look.info("played into it, stopped at " + e.s.head());
            seen("the drawing after playing into it", share("place-played", green, x -> x >= 0.3), 0.3);
            h.playhead(2000);
            h.undoTo(steps[0]);
            long stood = e.s.head();
            lastPicture("place-undone");
            playBeginsAnew("place-undone");
            if (stood != 2000) throw new AssertionError("after Undo the playhead stood at " + stood + " of 2000");
        });
    }

    /** Redo of a delete of the last clip, with the playhead in that clip, and with it exactly on the cut: the film's last picture, never black. */
    @Test public void aDeleteRedone() throws Exception {
        walk("walk-end-add-delete", () -> {
            StringBuilder stood = new StringBuilder();
            for (long at : new long[]{3000, 2000}) {
                String name = "delete-from-" + at;
                h.open(StateWalkShapeHand.films("end add " + name, "A2000 B2000"));
                e.s.choose(1);
                int steps = h.steps();
                h.tool("Delete");
                if (e.s.clips() != 1 || h.steps() != steps + 1) throw new AssertionError("Delete left " + e.s.clips() + " clips and " + h.steps() + " steps");
                h.undoTo(steps);
                Look.sleep(1500);
                h.letGo();
                h.playhead(at);
                Look.sleep(2000);
                h.redoTo(steps + 1);
                Look.sleep(1500);
                if (e.s.timeline().getTotalDurationMs() != 2000) throw new AssertionError("the film is " + e.s.timeline().getTotalDurationMs() + " long");
                stood.append(" from ").append(at).append(" to ").append(e.s.head());
                lastPicture(name);
                playBeginsAnew(name);
            }
            h.look.info("the playhead after the redone delete:" + stood);
            if (!stood.toString().equals(" from 3000 to 2000 from 2000 to 2000")) throw new AssertionError("the playhead is not at the film's end, 2000:" + stood);
        });
    }

    @Test public void aPictureOverALook() throws Exception {
        withLook = true;
        picture("picture-look", "onImageAsNewLayerPicked", StateWalkMaskHand.YELLOW);
    }

    /** A sprite of one picture is born open to the end: the film does not grow for it. */
    @Test public void aSprite() throws Exception { sprite("sprite"); }

    @Test public void aSpriteOverALook() throws Exception { withLook = true; sprite("sprite-look"); }

    private void sprite(String name) throws Exception {
        walk("walk-end-add-" + name, () -> {
            atTheEnd(name);
            SpriteSheet sheet = SpriteSheet.create("TEST yellow", Uri.fromFile(StateWalkMaskHand.flat("end-add-sprite", StateWalkMaskHand.YELLOW)).toString());
            sheet.setGrid(1, 1);
            Look.main(() -> h.project().getSpriteSheets().add(sheet));
            SpriteOverlayItem o = (SpriteOverlayItem) Look.call(h.a, "placeSpriteOnVideo", sheet, null);
            Look.sleep(2500);
            told(name, o.getStartMs(), o.getEndMs());
            seen("the " + name, share(name + "-added", StateWalkMaskHand.YELLOW, x -> x >= 0.01), 0.01);
            again();
            seen("later the " + name, share(name + "-again", StateWalkMaskHand.YELLOW, x -> x >= 0.01), 0.01);
            float x = o.getCenterX();
            h.dragPicture(0.5f, 0.5f, 0.75f, 0.6f);
            Look.sleep(1500);
            h.look.info(name + ": dragged from " + x + " to " + o.getCenterX());
            if (Math.abs(o.getCenterX() - x) < 0.05f) throw new AssertionError(name + " could not be dragged");
        });
    }

    /** The film does not grow for a small video either, however long it is. */
    @Test public void aSmallVideo() throws Exception { smallVideo("video"); }

    @Test public void aSmallVideoOverALook() throws Exception { withLook = true; smallVideo("video-look"); }

    private void smallVideo(String name) throws Exception {
        walk("walk-end-add-" + name, () -> {
            Clip b = StateWalkShapeHand.clip('B', 2000);
            atTheEnd(name);
            Bitmap before = h.glance();
            Look.call(h.a, "onOverlayVideoPicked", b.getSourceUri());
            for (int k = 0; k < 100 && e.s.timeline().getOverlayClips().isEmpty(); k++) Look.sleep(200);
            if (e.s.timeline().getOverlayClips().isEmpty()) throw new AssertionError("the small video was not added");
            Look.sleep(4000);
            Clip o = e.s.timeline().getOverlayClips().get(0);
            told(name, o.getOverlayStartMs(), o.getOverlayStartMs() + o.getTrimmedDurationMs());
            changed(name + "-added", before);
            again();
            Look.sleep(1500);
            Bitmap there = changed(name + "-again", before);
            h.dragPicture(0.5f, 0.5f, 0.75f, 0.6f);
            Look.sleep(2000);
            changed(name + "-dragged", there);
        });
    }

    private Bitmap changed(String name, Bitmap from) throws Exception {
        Bitmap b = h.glance();
        h.save(b, name);
        h.look.shot(name + "-screen");
        double off = StateWalkMaskHand.off(b, from);
        h.look.info(name + ": changes " + StateWalkEditHand.pct(off) + " of the picture");
        if (off < 0.05) throw new AssertionError(name + ": nothing is to be seen of it, " + StateWalkEditHand.pct(off));
        return b;
    }
}