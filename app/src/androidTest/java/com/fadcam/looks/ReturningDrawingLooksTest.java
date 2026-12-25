package com.fadcam.looks;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * A returning user's drawing: a new TEST drawing, a photo brought onto it, painted on, made into an animation and sent
 * to Studio. The photo is handed to JoyBrush as its picker would hand it over; the phone's picker is not touched.
 * Only the TEST drawing and any project this run made are removed.
 */
@RunWith(AndroidJUnit4.class)
public final class ReturningDrawingLooksTest {

    private final Look look = new Look("returning-drawing");
    private Activity room;
    private File photo;

    @Test
    public void drawingToStudio() throws Exception {
        ProjectStorage storage = new ProjectStorage(Look.app());
        List<String> before = new ArrayList<>();
        for (ProjectStorage.ProjectSummary s : storage.listProjects()) before.add(s.id);
        String carryOn = DrawingLibrary.lastOpened(Look.app());
        String file = DrawingLibrary.create(Look.app());
        if (file == null) throw new AssertionError("no new drawing");
        String name = "TEST returning " + System.currentTimeMillis() % 1_000_000;
        try {
            if (!DrawingLibrary.rename(Look.app(), file, name)) throw new AssertionError("could not name it TEST");
            look.step("1-a-new-drawing", () -> open(file));
            look.step("2-a-photo-onto-it", this::photo);
            look.step("3-paint-on-it", this::paint);
            look.step("4-make-it-move", this::animate);
            look.step("5-send-to-studio", this::send);
        } finally {
            Activity a = Look.resumed();
            if (a != null) Look.main(a::finish);
            if (room != null) Look.main(room::finish);
            Look.sleep(8000);
            String why = DrawingLibrary.delete(Look.app(), file);
            if (why != null) look.info("TEST drawing '" + name + "' left in the list: " + why);
            if (carryOn != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), carryOn));
            for (ProjectStorage.ProjectSummary s : storage.listProjects()) {
                if (before.contains(s.id)) continue;
                // made during this run; kept only if it could be someone's work
                if (s.name.startsWith("TEST ") || s.name.equals("Animation")) {
                    look.info("removed the project this run made (" + s.name + "): " + storage.delete(s.id));
                } else {
                    look.info("a new project '" + s.name + "' was left alone");
                }
            }
            if (photo != null) photo.delete();
        }
    }

    private void open(String file) throws Exception {
        Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        look.wantPart("Joybot — ask it", 30_000);
        Look.sleep(5000);
        room = Look.resumed();
        look.shot("new-drawing");
    }

    private void photo() throws Exception {
        photo = new File(Look.app().getCacheDir(), "TEST_returning_photo.png");
        Bitmap b = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.rgb(30, 120, 90));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.rgb(240, 120, 60));
        c.drawCircle(600, 450, 320, p);
        try (OutputStream o = new FileOutputStream(photo)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        Look.call(room, "importPictures", Collections.singletonList(Uri.fromFile(photo)), 0, null);
        Look.sleep(6000);
        look.shot("photo-being-placed");
        look.tree("photo-being-placed");
        View[] tick = new View[1];
        Look.main(() -> tick[0] = Look.first(v -> v.isShown() && (Look.says(v, "Done", true)
                || Look.says(v, "Put it down", false) || Look.says(v, "Apply", true))));
        if (tick[0] != null) look.tap(tick[0]);
        else look.info("no tick found by its words; the photo may still be in hand");
        Look.sleep(3000);
        look.shot("photo-put-down");
    }

    private Rect canvas() {
        View canvas = (View) Look.get(room, "canvas");
        return Look.placeNow(canvas);
    }

    /** One finger stroke across the page: what a person with no pen does. */
    private void paint() throws Exception {
        Rect r = canvas();
        Look.swipe(r.left + r.width() * 0.3f, r.top + r.height() * 0.4f, r.left + r.width() * 0.7f,
                r.top + r.height() * 0.55f, 700);
        Look.sleep(2000);
        look.shot("after-a-stroke");
    }

    private void animate() throws Exception {
        look.tap(look.wantPart("Tools — boards", 8000));
        Look.sleep(1500);
        look.shot("boards-and-guides");
        look.tap(look.want("Animation board", 8000));
        Look.sleep(2000);
        look.shot("animation-board-chosen");
        Rect r = canvas();
        Look.swipe(r.left + r.width() * 0.25f, r.top + r.height() * 0.3f, r.left + r.width() * 0.75f,
                r.top + r.height() * 0.65f, 700);
        Look.sleep(2000);
        look.tap(look.want("Apply", 8000));
        Look.sleep(3000);
        look.shot("animation-board");
        for (int i = 0; i < 3; i++) {
            click("Add a frame");
            Look.sleep(1500);
        }
        look.shot("four-frames");
    }

    private void send() throws Exception {
        look.tap(look.wantPart("Joybot — ask it", 8000));
        Look.sleep(2500);
        View[] export = new View[1];
        Look.main(() -> export[0] = Look.first(v -> v.isShown() && Look.says(v, "Export…", true)));
        if (export[0] == null) {
            look.tap(look.wantPart("Files:", 5000));
            Look.sleep(1500);
        }
        look.tap(look.want("Export…", 8000));
        Look.sleep(2000);
        look.shot("export-menu");
        look.tap(look.wantPart("Choose a format", 8000));
        Look.sleep(2500);
        look.shot("export-sheet");
        click("Send to Studio");
        Look.sleep(2000);
        look.shot("send-to-studio-chosen");
        clickLowest("Export");      // the sheet's own button stands under everything else that says Export
        long end = System.currentTimeMillis() + 60_000;
        while (!(Look.resumed() instanceof FaditorEditorActivity) && System.currentTimeMillis() < end) Look.sleep(1000);
        Look.sleep(6000);
        look.shot("in-studio");
        look.tree("in-studio");
        if (!(Look.resumed() instanceof FaditorEditorActivity)) throw new AssertionError("Studio did not open");
    }

    private void clickLowest(String words) {
        AccessibilityNodeInfo root = Look.ins().getUiAutomation().getRootInActiveWindow();
        if (root == null) throw new AssertionError("no window to look in for " + words);
        AccessibilityNodeInfo best = null;
        int low = -1;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (n.isClickable() && r.bottom > low) { best = n; low = r.bottom; }
        }
        if (best == null || !best.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            throw new AssertionError("nothing to press says " + words);
        }
    }

    /** Presses a control that a view draws itself, by the words a screen reader is given for it. */
    private void click(String words) {
        AccessibilityNodeInfo root = Look.ins().getUiAutomation().getRootInActiveWindow();
        if (root == null) throw new AssertionError("no window to look in for " + words);
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) {
            AccessibilityNodeInfo hit = n;
            while (hit != null && !hit.isClickable()) hit = hit.getParent();
            if (hit != null && hit.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        }
        throw new AssertionError("nothing to press says " + words);
    }
}
