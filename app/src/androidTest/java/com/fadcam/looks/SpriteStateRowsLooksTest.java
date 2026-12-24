package com.fadcam.looks;

import static com.fadcam.looks.Look.call;
import static com.fadcam.looks.Look.main;
import static com.fadcam.looks.Look.sleep;
import static org.junit.Assert.assertEquals;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.PreviewZoom;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.Set;

/**
 * STATE row "Sprite Lab preview zoom and Fit, key-colour picker samples the right pixel, Name from clips / Copy names to"
 * (HYG5-a, 12-24). One TEST project with two 4 x 2 sheets of eight different colours, the first two cells of sheet A
 * swapped. Buttons are touched; verdicts are read from the sheet. The project is removed at the end.
 */
@RunWith(AndroidJUnit4.class)
public final class SpriteStateRowsLooksTest {
    private static final int CELL = 96;
    private final Look look = new Look("state-sprite");

    @Test public void zoomKeyPickerAndClipNames() throws Exception {
        ProjectStorage storage = new ProjectStorage(Look.app());
        FaditorProject p = new FaditorProject("TEST state sprite");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        assets.mkdirs();
        for (int i = 0; i < 2; i++) {
            SpriteSheet s = SpriteSheet.create("TEST " + (char) ('A' + i), Uri.fromFile(picture(new File(assets, "s" + i + ".png"))).toString());
            s.setGrid(4, 2);
            if (i == 0) {
                s.swapCells(0, 1);
                SpriteSheet.Preset walk = new SpriteSheet.Preset("TEST-walk", "TEST Walk");
                Collections.addAll(walk.frames, 0, 2);
                s.getPresets().add(walk);
            }
            p.getSpriteSheets().add(s);
        }
        SpriteSheetEditorActivity a = null;
        try {
            if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
            Look.app().startActivity(new Intent(Look.app(), SpriteSheetEditorActivity.class)
                    .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, p.getId())
                    .putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, p.getSpriteSheets().get(0).getId())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            sleep(5000);
            Object front = Look.resumed();
            if (!(front instanceof SpriteSheetEditorActivity)) throw new AssertionError("Sprite Lab is not in front: " + front);
            a = (SpriteSheetEditorActivity) front;
            steps(a);
        } finally {
            if (a != null) main(a::finish);
            sleep(1800);
            storage.delete(p.getId());
        }
        assertEquals("failed steps (see OwedLook)", 0, look.failures());
    }

    private void steps(SpriteSheetEditorActivity a) {
        look.step("zoom-and-fit", () -> {
            section(a, "play");
            Object preview = Look.get(a, "preview");
            PreviewZoom zoom = (PreviewZoom) call(preview, "zoomState");
            if (!zoom.isFit()) throw new AssertionError("not at Fit to start with: " + zoom.zoom());
            press(R.string.sprite_zoom_in);
            press(R.string.sprite_zoom_in);
            look.shot("zoomed");
            assertEquals("two presses of +", 2f, zoom.zoom(), 0.001f);
            press(R.string.sprite_zoom_out);
            assertEquals("one press of -", 1.5f, zoom.zoom(), 0.001f);
            look.want("150%", 3000);
            press(R.string.sprite_zoom_fit);
            look.shot("fit");
            if (!zoom.isFit()) throw new AssertionError("the readout did not go back to Fit: " + zoom.zoom());
        });
        // Slot 1 of the grid shows cell 2's drawing after the swap: the picker must take the colour that is SEEN.
        look.step("key-picker-takes-what-is-seen", () -> {
            section(a, "slice");
            tapText("Bg key");
            View grid = (View) Look.get(a, "gridView");
            float[] at = new float[2];
            main(() -> {
                SpriteSheetRenderer rend = (SpriteSheetRenderer) Look.get(grid, "renderer");
                RectF box = new RectF(0, 0, rend.sourceWidth(), rend.sourceHeight());
                ((Matrix) Look.get(grid, "viewMatrix")).mapRect(box);
                at[0] = box.left + box.width() / 8f;
                at[1] = box.top + box.height() / 4f;
            });
            Rect r = Look.placeNow(grid);
            look.shot("picking");
            Look.tapAt(r.left + at[0], r.top + at[1]);
            sleep(2000);
            look.shot("keyed");
            int key = sheet(a).getBgKeyColor(), seen = colour(1), under = colour(0);
            look.info("key " + Integer.toHexString(key) + ", seen " + Integer.toHexString(seen) + ", cell's own " + Integer.toHexString(under));
            if (key == 0) throw new AssertionError("no key colour was picked");
            if (far(key, seen) > 12) throw new AssertionError("picked " + Integer.toHexString(key) + ", the art under the finger is " + Integer.toHexString(seen));
            tapText("Clear bg key");
            assertEquals("cleared again", 0, sheet(a).getBgKeyColor());
        });
        look.step("name-from-clips", () -> {
            section(a, "slice");
            tapText(Look.app().getString(R.string.sprite_name_from_clips));
            look.shot("named");
            assertEquals("TEST Walk 1", sheet(a).cellName(0));
            assertEquals("TEST Walk 2", sheet(a).cellName(2));
            assertEquals("a frame in no clip stays unnamed", null, sheet(a).cellName(3));
            call(a, "undo");
            sleep(1500);
            assertEquals("one Undo takes the names back", null, sheet(a).cellName(0));
            assertEquals(null, sheet(a).cellName(2));
        });
        look.step("copy-names-to", () -> {
            main(() -> sheet(a).setCellName(5, "TEST copied"));
            section(a, "slice");
            tapText(Look.app().getString(R.string.sprite_copy_names_to));
            look.shot("copy-sheet");
            tapText(Look.app().getString(R.string.sprite_copy_button));
            look.shot("copied");
            FaditorProject open = (FaditorProject) Look.get(a, "project");
            assertEquals("the other sheet has the name", "TEST copied", open.getSpriteSheets().get(1).cellName(5));
        });
    }

    // ── helpers ─────────────────────────────────────────────────────────

    private static SpriteSheet sheet(SpriteSheetEditorActivity a) { return (SpriteSheet) Look.get(a, "sheet"); }

    /** Shows a section with its folded groups open. */
    @SuppressWarnings("unchecked")
    private static void section(SpriteSheetEditorActivity a, String id) {
        Set<String> open = (Set<String>) Look.get(a, "openGroups");
        main(() -> Collections.addAll(open, "align", "cellEd", "seq", "sheets", "slice1"));
        call(a, "showSection", id);
        sleep(900);
    }

    /** A touch on the button with these words (or this hover label), scrolled into view first. */
    private void tapText(String words) {
        View v = look.want(words, 8000);
        main(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        sleep(700);
        // a finger can only press what is drawn: a button cut off by its row has no visible rectangle
        boolean[] seen = {false};
        main(() -> {
            Rect shown = new Rect();
            seen[0] = v.getGlobalVisibleRect(shown) && shown.height() == v.getHeight();
        });
        if (!seen[0]) throw new AssertionError("'" + words + "' is not on screen (cut off or covered by its row)");
        look.tap(v);
        sleep(900);
    }

    private void press(int label) { tapText(Look.app().getString(label)); }

    private static int colour(int cell) { return Color.HSVToColor(new float[]{(cell * 40f) % 360f, .8f, .9f}); }

    private static int far(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)),
                Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
    }

    private static File picture(File f) throws Exception {
        Bitmap b = Bitmap.createBitmap(4 * CELL, 2 * CELL, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        for (int i = 0; i < 8; i++) {
            p.setColor(colour(i));
            float x = (i % 4) * CELL, y = (i / 4) * CELL;
            c.drawRect(x + 4, y + 4, x + CELL - 4, y + CELL - 4, p);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        return f;
    }
}
