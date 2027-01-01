package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STATE walk, a lost GIF found again (STU-giftrack): one GIF, cut in three pieces on the film's track and standing on a layer too, is
 * replaced once. All three pieces move, the layer shows the GIF, and one Undo takes it back. Cancel leaves it as lost as it was.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifRelinkTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0};
    private static final int EACH = 400, BEFORE = 2000, PIECE = 1500;

    private StateWalkMaskHand h;
    private StateWalkEditHand e;
    private Uri lost;

    private static File gif(String name, int w, int high, int pictures, int ms) throws Exception {
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        int[][] px = new int[COLOURS.length][w * high];
        for (int i = 0; i < px.length; i++) Arrays.fill(px[i], COLOURS[i]);
        for (int i = 0; i < pictures; i++) {
            frames.add(px[i % px.length]);
            each.add(ms);
        }
        File f = new File(Look.app().getCacheDir(), name + ".gif");
        Files.write(f.toPath(), GifEncoder.encode(frames, each, w, high, 0));
        return f;
    }

    private static boolean near(int is, int want) {
        return Math.abs(Color.red(is) - Color.red(want)) + Math.abs(Color.green(is) - Color.green(want)) + Math.abs(Color.blue(is) - Color.blue(want)) < 90;
    }

    private FaditorProject project(String group) throws Exception {
        File gone = new File(Look.app().getCacheDir(), "TEST-lost-" + group + ".gif");
        gone.delete();
        lost = Uri.fromFile(gone);
        FaditorProject p = StateWalkShapeHand.films(group, "B" + BEFORE);
        for (int i = 0; i < 3; i++) {
            Clip c = new Clip(lost, 3 * PIECE);
            c.setImageClip(true);
            c.setAudioMuted(true);
            c.setOutPointMs((i + 1) * PIECE);
            c.setInPointMs(i * PIECE);
            p.getTimeline().addClip(c);
        }
        TextOverlayItem o = StateWalkMaskHand.picture(p, "the GIF on a layer", StateWalkMaskHand.YELLOW, 0.12f, 0.5f, 0.14f, 1, 0, BEFORE + 3 * PIECE);
        o.setImageUri(lost.toString());
        return p;
    }

    /** Every piece and the layer still name the lost file. */
    private void asLost(String when) {
        Timeline t = e.s.timeline();
        for (int i = 1; i <= 3; i++)
            if (!lost.equals(t.getClip(i).getSourceUri())) throw new AssertionError(when + ", piece " + i + " is " + t.getClip(i).getSourceUri());
        if (!lost.toString().equals(t.getTextOverlays().get(0).getImageUri())) throw new AssertionError(when + ", the layer is " + t.getTextOverlays().get(0).getImageUri());
    }

    private void replaceWith(File f) {
        Look.call(h.a, "handleRelinkPick", 1, Uri.fromFile(f));
        h.look.tap(h.look.want(h.a.getString(R.string.faditor_relink_confirm_yes), 8000));
    }

    @Test public void oneLostGifInThreePiecesAndOnALayer() throws Exception {
        String group = "walk-gif-relink";
        File found = gif(group, 320, 180, 3, EACH);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.open(project(group));
            asLost("before");
            int steps = h.steps();
            replaceWith(found);
            Timeline t = e.s.timeline();
            for (int i = 0; i < 60 && lost.equals(t.getClip(3).getSourceUri()); i++) Look.sleep(500);
            Look.sleep(3000);
            h.look.shot("replaced");
            h.look.step("nothing-is-missing", () -> {
                View[] row = {null};
                Look.main(() -> row[0] = Look.first(v -> Look.says(v, "MISSING", false)));
                if (row[0] != null) throw new AssertionError("the catalog still tells of a missing file");
            });
            for (String card : new String[]{"Done", "Later"}) {   // the catalog comes back with what is found now, then an offer to gather the files
                View[] on = {null};
                Look.main(() -> on[0] = Look.first(v -> Look.says(v, card, true)));
                if (on[0] != null) h.look.tap(on[0]);
                Look.sleep(1500);
            }
            for (int i = 1; i <= 3; i++) {
                int piece = i;
                h.look.step("piece-" + i, () -> {
                    Clip c = t.getClip(piece);
                    h.look.info("piece " + piece + ": a picture " + c.isImageClip() + ", " + c.getInPointMs() + "-" + c.getOutPointMs() + ", " + c.getSourceUri());
                    if (c.getInPointMs() != (piece - 1) * PIECE || c.getOutPointMs() != piece * PIECE) throw new AssertionError("cut anew: " + c.getInPointMs() + "-" + c.getOutPointMs());
                    for (int into : new int[]{300, 1000}) {
                        int inGif = (piece - 1) * PIECE + into;
                        Bitmap b = h.preview(BEFORE + inGif, "piece-" + piece + "-" + into);
                        int is = b.getPixel(b.getWidth() / 2, b.getHeight() / 2), want = COLOURS[inGif / EACH % 3];
                        if (!near(is, want)) throw new AssertionError("at " + inGif + " ms #" + Integer.toHexString(is) + ", due #" + Integer.toHexString(want));
                    }
                });
            }
            h.look.step("the-layer-shows-the-gif", () -> {
                String uri = t.getTextOverlays().get(0).getImageUri();
                if (uri == null || !uri.endsWith(".gif")) throw new AssertionError("the layer is " + uri);
                Bitmap b = h.preview(1000, "layer");
                int is = b.getPixel(Math.round(b.getWidth() * 0.12f), b.getHeight() / 2);
                if (!near(is, COLOURS[0])) throw new AssertionError("the layer is #" + Integer.toHexString(is));
            });
            h.look.step("one-undo", () -> {
                if (h.steps() != steps + 1) throw new AssertionError("it took " + (h.steps() - steps) + " steps");
                h.undoTo(steps);
                Look.sleep(1000);
                asLost("after Undo");
            });
            h.end();
        } finally { found.delete(); }
    }

    private int selected() { return (int) Look.get(h.a, "selectedClipIndex"); }

    private boolean card() {
        boolean[] up = {false};
        Look.main(() -> { View v = (View) Look.get(h.a, "missingOverlayView"); up[0] = v != null && v.isShown(); });
        return up[0];
    }

    /** What the preview shows where it stands, untouched. */
    private void shows(String when, boolean missing, int want) throws Exception {
        Look.sleep(3000);
        h.look.shot(when.replace(' ', '-'));
        if (card() != missing) throw new AssertionError(when + (missing ? " there is no MISSING card" : " the MISSING card is still there"));
        if (missing) return;
        Bitmap b = h.glance();
        int is = b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
        h.look.info(when + ": #" + Integer.toHexString(is));
        if (!near(is, want)) throw new AssertionError(when + " #" + Integer.toHexString(is) + ", due #" + Integer.toHexString(want));
    }

    private void replaceAndClose(File found) {
        replaceWith(found);
        Timeline t = e.s.timeline();
        for (int i = 0; i < 60 && lost.equals(t.getClip(3).getSourceUri()); i++) Look.sleep(500);
        Look.sleep(3000);
        for (String name : new String[]{"Done", "Later"}) {
            View[] on = {null};
            Look.main(() -> on[0] = Look.first(v -> Look.says(v, name, true)));
            if (on[0] != null) h.look.tap(on[0]);
            Look.sleep(1500);
        }
    }

    /** The playhead on the first lost piece: the card goes with the replace, comes back with Undo and goes with Redo. */
    @Test public void undoAndRedoWhereItStands() throws Exception {
        String group = "walk-gif-relink-undo";
        File found = gif(group, 320, 180, 3, EACH);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.open(project(group));
            h.letGo();
            h.playhead(BEFORE + 600);
            int steps = h.steps();
            h.look.step("lost", () -> shows("before", true, 0));
            replaceAndClose(found);
            h.look.step("replaced", () -> shows("replaced", false, COLOURS[1]));
            h.look.step("undo", () -> { h.undoTo(steps); asLost("after Undo"); shows("after Undo", true, 0); });
            h.look.step("redo", () -> { h.redoTo(steps + 1); shows("after Redo", false, COLOURS[1]); });
            h.end();
        } finally { found.delete(); }
    }

    /** With a layer chosen, and with nothing: that stays so, the playhead stays, and nothing opens. */
    @Test public void whatIsChosenStays() throws Exception {
        stays(new String[]{"layer", "nothing"}, new int[]{1000, 1000}, null);
    }

    /** With nothing chosen and the playhead inside a later clip, on the very place where two meet, at the film's very end, and past it, where only a sound runs on. */
    @Test public void nothingChosenFurtherOn() throws Exception {
        stays(new String[]{"nothing-later", "nothing-seam", "nothing-end", "nothing-past"},
                new int[]{BEFORE + 600, BEFORE + PIECE, BEFORE + 3 * PIECE, BEFORE + 3 * PIECE + 1000}, new int[]{COLOURS[1], COLOURS[0], COLOURS[2], Color.BLACK});
    }

    private void stays(String[] cases, int[] at, int[] seen) throws Exception {
        for (int n = 0; n < cases.length; n++) {
            String which = cases[n];
            boolean layer = which.equals("layer");
            int stands = at[n], colour = seen == null ? 0 : seen[n];
            String group = "walk-gif-relink-" + which;
            File found = gif(group, 320, 180, 3, EACH);
            try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
                h = hand;
                e = new StateWalkEditHand(h);
                FaditorProject p = project(group);
                String id = p.getTimeline().getTextOverlays().get(0).getId();
                if (which.equals("nothing-past")) {
                    AudioClip s = new AudioClip(StateWalkShapeHand.clip('A', 2000).getSourceUri(), 2000);
                    s.setLabel("runs on");
                    s.setLayerId("audio");
                    s.setOffsetMs(BEFORE + 3 * PIECE);
                    p.getTimeline().addAudioClip(s, false);
                }
                h.open(p);
                h.letGo();
                h.playhead(stands);
                if (layer) Look.main(() -> ((com.fadcam.ui.faditor.timeline.EditorTimelineView) Look.get(h.a, "editorTimeline")).selectLayerItemById(id));
                else Look.call(h.a, "selectSegment", -1);
                Look.sleep(1000);
                String chosen = h.chosen();
                int clip = selected();
                long head = e.s.head();
                h.look.info("before: chosen " + (chosen != null) + ", clip " + clip + ", playhead " + head + ", clips " + e.s.timeline().getClipCount() + ", the film " + e.s.timeline().getVideoTrackDurationMs());
                h.look.step("before", () -> {
                    if (Math.abs(head - stands) > 1) throw new AssertionError("the playhead is at " + head + ", not " + stands);
                    if (layer ? !id.equals(chosen) : clip != -1) throw new AssertionError("the walk chose nothing it meant to");
                });
                replaceAndClose(found);
                h.look.shot("replaced");
                h.look.step("as-before", () -> {
                    h.look.info("after: chosen " + (h.chosen() != null) + ", clip " + selected() + ", playhead " + e.s.head());
                    if (!java.util.Objects.equals(chosen, h.chosen())) throw new AssertionError("the layer chosen is " + h.chosen() + ", not " + chosen);
                    if (selected() != clip) throw new AssertionError("the clip selected is " + selected() + ", not " + clip);
                    if (Math.abs(e.s.head() - head) > 1) throw new AssertionError("the playhead went from " + head + " to " + e.s.head());
                    com.fadcam.ui.faditor.tools.ObjectDrawer d = (com.fadcam.ui.faditor.tools.ObjectDrawer) Look.get(h.a, "objectDrawer");
                    if (d != null && d.isShowing()) throw new AssertionError("a drawer opened");
                });
                if (seen != null) h.look.step("the-gif-is-seen", () -> shows("with nothing chosen", false, colour));
                h.end();
            } finally { found.delete(); }
        }
    }

    @Test public void cancelLeavesItLost() throws Exception {
        String group = "walk-gif-relink-cancel";
        File found = gif(group, 1280, 720, 60, 1000);   // a minute of film to make: time to press
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            FaditorProject p = project(group);
            h.open(p);
            int steps = h.steps();
            File assets = new File(Look.app().getFilesDir(), "faditor/projects/" + p.getId() + "/assets");
            String[] had = assets.list();
            replaceWith(found);
            h.look.step("cancel", () -> {
                h.look.tap(h.look.want(h.a.getString(android.R.string.cancel), 8000));
                Look.sleep(6000);
                h.look.shot("cancelled");
                asLost("after Cancel");
                if (h.steps() != steps) throw new AssertionError("Cancel left " + (h.steps() - steps) + " steps");
                String[] has = assets.list();
                int more = (has == null ? 0 : has.length) - (had == null ? 0 : had.length);
                if (more != 0) throw new AssertionError("Cancel left files: " + Arrays.toString(has));
            });
            h.end();
        } finally { found.delete(); }
    }
}