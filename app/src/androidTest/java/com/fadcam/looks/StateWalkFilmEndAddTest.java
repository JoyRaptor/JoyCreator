package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, adding at the film's end (STU-pauseshift): with the playhead at the very end a person adds a title, a picture and a
 * drawing sent from JoyBrush. Each is seen and can be edited right away, before the playhead moves.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkFilmEndAddTest {
    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private interface Add { void now() throws Exception; }

    /** The new object, added with the playhead at the end of a film of 2 s. */
    private TextOverlayItem added(String name, Add add) throws Exception {
        h.open(StateWalkShapeHand.films("end add " + name, "A2000"));
        h.letGo();
        h.playhead(2000);
        Look.sleep(2000);
        List<TextOverlayItem> had = new ArrayList<>(e.s.timeline().getTextOverlays());
        h.look.info(name + ": before, the playhead at " + e.s.head() + " of " + e.s.timeline().getTotalDurationMs());
        if (e.s.head() != 2000) throw new AssertionError("the playhead is not at the end: " + e.s.head());
        add.now();
        Look.sleep(2500);
        for (TextOverlayItem o : e.s.timeline().getTextOverlays()) if (!had.contains(o)) {
            h.look.info(name + ": added at " + o.getStartMs() + "-" + o.getEndMs() + ", the playhead at " + e.s.head() + " of " + e.s.timeline().getTotalDurationMs()
                    + ", " + e.s.told());
            return o;
        }
        throw new AssertionError(name + " was not added");
    }

    /** How much of the film's picture has this colour, now. */
    private double share(String name, int colour) throws Exception {
        Bitmap b = h.glance();
        h.save(b, name);
        h.look.shot(name + "-screen");
        int n = 0;
        for (int y = 0; y < b.getHeight(); y++) for (int x = 0; x < b.getWidth(); x++) {
            int c = b.getPixel(x, y);
            if (Math.abs(Color.red(c) - Color.red(colour)) < 40 && Math.abs(Color.green(c) - Color.green(colour)) < 40 && Math.abs(Color.blue(c) - Color.blue(colour)) < 40) n++;
        }
        double is = n / (double) (b.getWidth() * b.getHeight());
        h.look.info(name + ": its colour is on " + StateWalkEditHand.pct(is) + " of the picture");
        return is;
    }

    private void seen(String name, double is, double least) {
        if (is < least) throw new AssertionError(name + " is not seen: its colour is on " + StateWalkEditHand.pct(is));
    }

    /** A finger drags it at once: it goes along. */
    private void dragged(String name, TextOverlayItem o) {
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
            TextOverlayItem o = added("title", () -> { before[0] = share("title-before", Color.WHITE); e.s.tool(R.id.tool_text); });
            Look.ins().sendStringSync("MMMMMM");
            Look.sleep(1500);
            double is = share("title-typed", Color.WHITE);
            h.look.info("the title says \"" + o.getText() + "\"");
            if (!"MMMMMM".equals(o.getText())) throw new AssertionError("typed MMMMMM, the title says \"" + o.getText() + "\"");
            seen("the title", is - before[0], 0.004);
            h.letGo();
            seen("the title, let go", share("title-let-go", Color.WHITE) - before[0], 0.004);
        });
    }

    @Test public void aPicture() throws Exception { picture("picture", "onOverlayImagePicked", StateWalkMaskHand.YELLOW); }

    /** JoyBrush's drawing comes in by the same door as a picture on a new lane. */
    @Test public void aDrawing() throws Exception { picture("drawing", "onImageAsNewLayerPicked", StateWalkMaskHand.GREEN); }

    private void picture(String name, String door, int colour) throws Exception {
        walk("walk-end-add-" + name, () -> {
            Uri file = Uri.fromFile(StateWalkMaskHand.flat("end-add-" + name, colour));
            TextOverlayItem o = added(name, () -> Look.call(h.a, door, file));
            seen("the " + name, share(name + "-added", colour), 0.3);
            dragged(name, o);
            seen("the dragged " + name, share(name + "-after", colour), 0.2);
        });
    }
}