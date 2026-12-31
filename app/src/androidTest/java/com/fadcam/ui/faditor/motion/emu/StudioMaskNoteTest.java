package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STU-maskwhere, first part: a mask alone on a picture shows while editing (it is drawn as the film draws it, see
 * {@code StudioEveryEffectTest#masksAndKeys}), so the picture's Mask tab must not say it shows only in the film.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioMaskNoteTest {
    private FaditorEditorActivity a;
    private FaditorProject p;
    private EditorTimelineView t;
    private int shots;
    private String bobId, hatId;
    private final List<String> wrong = new ArrayList<>();

    @Test public void theMaskTabDoesNotSayFilmOnly() throws Exception {
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 1000L));
            Thread.sleep(700);
            onMain(() -> t.selectLayerItemById(hatId));
            Thread.sleep(900);
            onMain(() -> invoke(a, "showTextOverlayEditor", new Class<?>[]{TextOverlayItem.class}, hat()));
            Thread.sleep(1500);
            shot("drawer");
            press(a.getString(R.string.faditor_mask_title), 0);
            Thread.sleep(1200);
            shot("mask-tab");
            String old = "Masks on an image are applied when you export";
            boolean says = false;
            for (android.view.accessibility.AccessibilityWindowInfo w : MotionEmu.ins().getUiAutomation().getWindows()) {
                if (w.getRoot() != null && !w.getRoot().findAccessibilityNodeInfosByText(old).isEmpty()) says = true;
            }
            check("the Mask tab is open", !named(a.getString(R.string.faditor_mask_title)).isEmpty(), "no Mask tab");
            check("it does not say a mask shows only in the film", !says, "it says: " + old);
        }
        MotionEmu.log("MASKNOTE " + (wrong.isEmpty() ? "PASS" : "FAIL " + wrong));
        assertTrue("the picture's Mask tab: " + wrong, wrong.isEmpty());
    }

    private TextOverlayItem hat() {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (o.getId().equals(hatId)) return o;
        throw new AssertionError("the hat is gone");
    }





    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : ": " + got));
        if (!ok) wrong.add(what + ": " + got);
    }

    private static List<AccessibilityNodeInfo> named(String words) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        // Every window: the name box brings the keyboard up, and the keyboard is then the active one.
        android.app.UiAutomation ui = MotionEmu.ins().getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo info = ui.getServiceInfo();
        if (info != null && (info.flags & android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
            info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            ui.setServiceInfo(info);
        }
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (android.view.accessibility.AccessibilityWindowInfo w : ui.getWindows()) if (w.getRoot() != null) roots.add(w.getRoot());
        if (roots.isEmpty() && ui.getRootInActiveWindow() != null) roots.add(ui.getRootInActiveWindow());
        for (AccessibilityNodeInfo root : roots) {
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) {
                if (words.contentEquals(String.valueOf(n.getText())) || words.contentEquals(String.valueOf(n.getContentDescription()))) out.add(n);
            }
        }
        return out;
    }

    private static void press(String words, int which) {
        int i = 0;
        for (AccessibilityNodeInfo n : named(words)) {
            for (AccessibilityNodeInfo c = n; c != null; c = c.getParent()) {
                if (!c.isClickable()) continue;
                if (i++ == which && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                break;
            }
        }
        throw new AssertionError("nothing to press says " + words);
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(Locale.US, "%02d-%s", ++shots, what));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }

    private void project() throws Exception {
        p = new FaditorProject("TEST-masknote");
        Timeline tl = p.getTimeline();
        Clip film = new Clip(Uri.fromFile(png("ground", 360, 640, (c, q) -> c.drawColor(0xFF31465A))), 3_600_000);
        film.setImageClip(true);
        film.setInPointMs(0);
        film.setOutPointMs(6000);
        tl.addClip(film);
        File bob = png("bob", 400, 500, (c, q) -> {
            q.setColor(0xFFE8B070);
            c.drawCircle(200, 80, 70, q);
            q.setColor(0xFF3C78C8);
            c.drawRoundRect(130, 140, 270, 380, 40, 40, q);
        });
        File hat = png("hat", 300, 200, (c, q) -> {
            q.setColor(0xFFC83C50);
            c.drawRoundRect(80, 10, 220, 160, 20, 20, q);
            c.drawRoundRect(10, 145, 290, 185, 20, 20, q);
        });
        bobId = picture(tl, bob, "Bob", 0.45f, 0.6f, 0.42f, 0, 5000).getId();
        hatId = picture(tl, hat, "Hat", 0.2f, 0.45f, 0.12f, 200, 4800).getId();
    }

    private static TextOverlayItem picture(Timeline tl, File f, String name, float x, float y, float size, long from, long to) {
        TextOverlayItem o = TextOverlayItem.createImage(Uri.fromFile(f).toString(), x, y, size);
        o.setName(name);
        o.setTimeRange(from, to);
        o.setLayerId("L" + tl.getTextOverlays().size());
        tl.addTextOverlay(o);
        return o;
    }

    private interface Draw { void on(Canvas c, Paint q); }

    private static File png(String name, int w, int h, Draw d) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_masknote_" + name + ".png");
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.on(new Canvas(b), new Paint(Paint.ANTI_ALIAS_FLAG));
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return f;
    }
}
