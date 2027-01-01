package com.fadcam.looks;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectBundle;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * STATE walk, a GIF pasted or picked as a new layer (STU-gifpaste): it moves, paused and in the finished film, with what lies under it
 * showing round its square. One Undo takes it away; Cancel adds nothing; one of a single picture, or too big for a sheet, is a picture.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifPasteTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFFE0C020};
    private static final long[] AT = {300, 600, 1000, 1400};

    private StateWalkMaskHand h;

    private interface Walk { void go(File gif) throws Exception; }

    private Timeline timeline() { return h.project().getTimeline(); }

    private String told() { return timeline().getSpriteOverlays().size() + " sprites, " + timeline().getTextOverlays().size() + " pictures, " + h.steps() + " steps"; }

    private void is(String when, int sprites, int pictures, int steps) {
        h.look.info(when + ": " + told());
        if (timeline().getSpriteOverlays().size() != sprites || timeline().getTextOverlays().size() != pictures || h.steps() != steps) throw new AssertionError(when + ": " + told());
    }

    /** Copied in another app; then Add image, and its row Paste picture. */
    private void paste(File gif) {
        h.letGo();
        h.playhead(0);
        Look.sleep(800);
        Uri link = FileProvider.getUriForFile(Look.app(), Look.app().getPackageName() + ".provider", gif);
        Look.main(() -> ((ClipboardManager) Look.app().getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newUri(Look.app().getContentResolver(), "a GIF", link)));
        addSheet();
        h.press(h.look.want(h.a.getString(R.string.studio_addasset_paste_picture), 8000));
    }

    /** Add, and its tile Add image. */
    private void addSheet() {
        h.tool("Add");
        h.press(h.look.want("Add image", 6000));
        Look.sleep(1000);
    }

    private void with(String group, int w, int high, int pictures, int ms, Walk walk) throws Exception {
        File made = StateWalkGifLiftTest.gif(group, w, high, pictures, ms);
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            h.open(StateWalkShapeHand.films(group, "B4000"));
            walk.go(made);
            h.end();
        } finally { made.delete(); }
    }

    /** The square shows this colour in the middle of the picture, and the film is seen beside it. */
    private void due(String when, Bitmap seen, int n, Bitmap bare) {
        int is = seen.getPixel(StateWalkMaskHand.W / 2, StateWalkMaskHand.H / 2), x = StateWalkMaskHand.W / 5, y = StateWalkMaskHand.H / 2;
        h.look.info(when + ": in the middle #" + Integer.toHexString(is) + ", due #" + Integer.toHexString(COLOURS[n])
                + "; beside it #" + Integer.toHexString(seen.getPixel(x, y)) + ", the film #" + Integer.toHexString(bare.getPixel(x, y)));
        if (apart(is, COLOURS[n]) >= 90) throw new AssertionError(when + " #" + Integer.toHexString(is) + " in the middle, due #" + Integer.toHexString(COLOURS[n]));
        if (apart(seen.getPixel(x, y), bare.getPixel(x, y)) >= 90) throw new AssertionError(when + " the film does not show beside the square");
    }

    private static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }

    @Test public void aPastedOneMoves() throws Exception {
        with("walk-gif-paste", 320, 180, 3, 400, gif -> {
            Bitmap[] bare = h.previews("bare", AT);
            paste(gif);
            for (int i = 0; i < 40 && h.steps() == 0; i++) Look.sleep(500);
            Look.sleep(3000);
            h.look.shot("pasted");
            h.look.step("one-sprite-one-step", () -> is("pasted", 1, 0, 1));
            Bitmap[] seen = h.previews("pasted", AT);
            for (int i = 0; i < AT.length; i++) {
                int k = i;
                h.look.step("paused-" + AT[i], () -> due("paused at " + AT[k], seen[k], k % 3, bare[k]));
            }
            h.look.step("one-undo", () -> {
                h.letGo();
                h.undoTo(0);
                is("undone", 0, 0, 0);
                h.redoTo(1);
                is("done again", 1, 0, 1);
            });
            h.look.step("finished-film", () -> {
                StateWalkGifLiftTest.lateEnough(h, AT);
                h.filmIsThePreview(h.export(), "pasted", AT, seen);
            });
            h.look.step("packed-and-opened-as-another", () -> {
                h.leaveAndReopen();
                due("opened again", h.preview(AT[1], "again"), 1, bare[1]);
                ProjectStorage s = new ProjectStorage(Look.app());
                com.fadcam.ui.faditor.project.ProjectConsolidator.Result whole = com.fadcam.ui.faditor.project.ProjectConsolidator.consolidateProject(Look.app(), s.load(h.project().getId()), null);   // as the app does before it packs
                if (whole == null || !whole.ok) throw new AssertionError("its files were not copied in: " + (whole == null ? null : whole.error));
                File zip = new File(Look.app().getCacheDir(), "TEST-walk-gif-paste.zip");
                ProjectBundle.ExportResult out = ProjectBundle.exportToZip(Look.app(), h.project().getId(), zip);
                if (!out.ok) throw new AssertionError("it was not packed: " + out.error);
                ProjectBundle.ImportResult in = ProjectBundle.importFromFile(Look.app(), zip);
                zip.delete();
                if (!in.ok) throw new AssertionError("it was not opened: " + in.error);
                try {
                    FaditorProject other = s.load(in.newProjectId);
                    SpriteOverlayItem sprite = other.getTimeline().getSpriteOverlays().get(0);
                    File sheet = null;
                    for (com.fadcam.ui.faditor.sprite.SpriteSheet one : other.getSpriteSheets()) if (one.getId().equals(sprite.getSheetId())) sheet = new File(Uri.parse(one.getSheetUri()).getPath());
                    h.look.info("the other project's sheet: " + sheet);
                    if (sheet == null || !sheet.getPath().startsWith(s.projectDir(in.newProjectId).getPath())) throw new AssertionError("its sheet is not its own: " + sheet);
                    File own = new File(Uri.parse(h.project().getSpriteSheets().get(0).getSheetUri()).getPath());
                    if (!Arrays.equals(Files.readAllBytes(own.toPath()), Files.readAllBytes(sheet.toPath()))) throw new AssertionError("the sheet is not the same");
                } finally { s.delete(in.newProjectId); }
            });
        });
    }

    /** Picked from files as a new layer: the same way in. */
    @Test public void aPickedOneMovesToo() throws Exception {
        with("walk-gif-pick", 320, 180, 3, 400, gif -> h.look.step("picked", () -> {
            h.playhead(0);
            Look.sleep(800);
            Look.call(h.a, "onImageAsNewLayerPicked", Uri.fromFile(gif));
            for (int i = 0; i < 40 && h.steps() == 0; i++) Look.sleep(500);
            Look.sleep(2000);
            is("picked", 1, 0, 1);
        }));
    }

    @Test public void cancelAddsNothing() throws Exception {
        with("walk-gif-paste-cancel", 400, 225, 150, 40, gif -> h.look.step("cancel", () -> {
            paste(gif);
            h.look.tap(h.look.want(h.a.getString(android.R.string.cancel), 8000));
            Look.sleep(8000);
            is("cancelled", 0, 0, 0);
            File[] left = new File(new ProjectStorage(Look.app()).projectDir(h.project().getId()), "assets").listFiles((d, n) -> n.startsWith("sheet-"));
            if (left != null && left.length > 0) throw new AssertionError(left.length + " sheets are left");
        }));
    }

    @Test public void oneOfASinglePictureIsAPicture() throws Exception {
        with("walk-gif-paste-one", 320, 180, 1, 400, gif -> h.look.step("one", () -> {
            paste(gif);
            for (int i = 0; i < 40 && h.steps() == 0; i++) Look.sleep(500);
            Look.sleep(1500);
            is("pasted", 0, 1, 1);
        }));
    }

    /** 66 pictures of 640 x 360 fit on a sheet, 70 do not. */
    @Test public void oneTooBigIsAPictureAndSaysSo() throws Exception {
        with("walk-gif-paste-big", 640, 360, 70, 100, gif -> h.look.step("big", () -> {
            paste(gif);
            h.look.want(h.a.getString(R.string.gif_film_stands), 40000);
            h.look.shot("told");
            is("pasted", 0, 1, 1);
        }));
    }
}