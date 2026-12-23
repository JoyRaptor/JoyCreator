package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * A scene in hand on the four stages, with real taps (AVA-1 slice 3, row 3): new scene on a set, Set up, Arrange (a character comes in), Motion, Perform with the frame, leave. A screenshot after every step. Old header: 
 * the frame turns on and shows its shape, that the chair opens Scene / Character / Shots, that the strip shows and shares its width,
 * that Shots turn the frame on, that a shot card changes the camera, that a long press on the frame opens its sheet and a shape
 * chosen there changes the frame (an upright frame takes the strip from the side). A screenshot after every step.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneExportTest {

    /** The room's export button with a scene open: One frame makes a real picture of the scene; the Joy Creator file is the scene itself. */
    @Test
    public void exportAPictureAndTheSceneFile() throws Exception {
        File out = Emu.dir("sceneexport");
        StringBuilder log = new StringBuilder();
        android.content.Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        File share = new File(app.getCacheDir(), "avatar-share");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = findDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the director's chair button", chair);
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            Emu.tap(chair);
            Emu.sleep(600);
            shot(out, "0a-chair-open");                        // (each setup step pictured: a failure here shows what was on screen)
            Emu.tap(byText(root, "Scene"));
            Emu.sleep(1200);
            shot(out, "0b-scene-chip");
            Emu.tap(byDesc(root, "Make a new scene on a set"));
            Emu.sleep(900);
            shot(out, "0c-the-sets");
            boolean night = false;
            for (int k = 0; k < 10 && !night; k++) {
                night = click("Night");
                if (!night) Emu.sleep(300);
            }
            assertTrue("Night (the sets' card row: see 0c-the-sets.png)", night);
            Emu.sleep(2500);
            Emu.tap(byText(root, "Arrange"));
            Emu.sleep(1000);
            Emu.tap(byText(root, "+ Character"));
            boolean ok = false;
            for (int k = 0; k < 15 && !ok; k++) {
                Emu.sleep(1000);
                ok = click("Topps");
            }
            assertTrue("Topps", ok);
            Emu.sleep(3000);
            Emu.tap(byText(root, "Perform"));
            Emu.sleep(2000);
            Emu.tap(byDesc(root, "Show the frame"));
            Emu.sleep(1500);
            app.getSharedPreferences("avatar_export", android.content.Context.MODE_PRIVATE).edit().clear().commit();
            // one frame
            Emu.tap(byDesc(root, "Export:"));
            Emu.sleep(1200);
            shot(out, "1-export-sheet");
            assertNotNull("the scene's export sheet opens", node("Export this scene"));
            // lane I, checklist item 40: the character's three-way switch sheet, with What goes ticks for the scene
            for (String k : new String[]{"Video", "One frame", "Editable copy"}) {
                android.view.accessibility.AccessibilityNodeInfo n = Emu.find("=" + k, 3000);
                assertNotNull(k + " is one of the switch's three", n);
                assertFalse(k + " is not a tick box", n.isCheckable());
                assertEquals(k + " lit only when chosen", k.startsWith("Video"), n.isSelected());
            }
            android.view.accessibility.AccessibilityNodeInfo topps = Emu.find("=Topps", 3000), theSet = Emu.find("=The set", 3000);
            assertTrue("a tick for each character (Topps)", topps != null && topps.isCheckable() && topps.isChecked());
            assertTrue("a tick for The set", theSet != null && theSet.isCheckable() && theSet.isChecked());
            android.view.accessibility.AccessibilityNodeInfo cancel = Emu.find("=Cancel", 1200);        // (the kit's X is the only "Cancel": an image button)
            assertTrue("the sheet closes by its X (the kit's image button) and has no Cancel button", cancel != null && String.valueOf(cancel.getClassName()).endsWith("ImageButton"));
            android.view.accessibility.AccessibilityNodeInfo send = Emu.find("=Send to Studio", 3000), go = Emu.find("=Make the video", 3000);
            assertTrue("Send to Studio and the go button are both there", send != null && go != null);
            android.graphics.Rect rs = new android.graphics.Rect(), rg = new android.graphics.Rect();
            send.getBoundsInScreen(rs);
            go.getBoundsInScreen(rg);
            // the dialog kit's row rule (UI-DIALOGS §K, the owner's 12-04 pick, the same on every sheet): Send to Studio sits beside the
            // go button when both fit at 14 or 12 sp in the room left of Joybot; when they do not, the two stack, each the row's full
            // width, Send to Studio first, the go button under it. Both are always there to tap.
            boolean beside = Math.abs(rs.centerY() - rg.centerY()) < rs.height() / 2;
            if (beside) {
                assertTrue("beside: Send to Studio is left of the go button (" + rs + " / " + rg + ")", rs.right <= rg.centerX() && rs.centerX() < rg.centerX());
            } else {
                float dpx = app.getResources().getDisplayMetrics().density;
                assertTrue("stacked: Send to Studio is above the go button, not over it (" + rs + " / " + rg + ")", rs.bottom <= rg.top);
                assertTrue("stacked: one under the other, the gap the kit's (" + (rg.top - rs.bottom) + " px)",
                        Math.abs((rg.top - rs.bottom) - com.fadcam.ui.dialogkit.DialogGeometry.GAP * dpx) <= 3 * dpx);
                assertTrue("stacked: each the row's full width (" + rs + " / " + rg + ")",
                        Math.abs(rs.left - rg.left) <= 2 * dpx && Math.abs(rs.right - rg.right) <= 2 * dpx);
                // and stacked only because the two do not fit side by side even at 12 sp in that width (the kit's own sum)
                android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                paint.setTypeface(com.fadcam.ui.dialogkit.KitButtons.body(app, 600));
                paint.setTextSize(12f * app.getResources().getDisplayMetrics().scaledDensity);
                float pad = 2 * com.fadcam.ui.dialogkit.DialogGeometry.labelPad(com.fadcam.ui.dialogkit.DialogGeometry.LEAN) * dpx,
                        min = com.fadcam.ui.dialogkit.DialogGeometry.BUTTON_MIN_W * dpx;
                float need = Math.max(min, paint.measureText(String.valueOf(send.getText())) + pad)
                        + Math.max(min, paint.measureText(String.valueOf(go.getText())) + pad)
                        - com.fadcam.ui.dialogkit.DialogGeometry.seamOverlap(com.fadcam.ui.dialogkit.DialogGeometry.BUTTON_H,
                        com.fadcam.ui.dialogkit.DialogGeometry.LEAN, com.fadcam.ui.dialogkit.DialogGeometry.GAP) * dpx;
                assertTrue("stacked only when the two do not fit beside each other at 12 sp (need " + Math.round(need) + " px, row " + rs.width() + " px)",
                        need > rs.width() - 2 * dpx);
            }
            Log.i(Emu.TAG, "Send to Studio and the go button: " + (beside ? "beside" : "stacked") + " (" + rs + " / " + rg + ")");
            // the set ticked off is left out of the file
            Emu.tapText("=The set", 3000);
            Emu.sleep(500);
            Emu.tapText("=Editable copy", 3000);
            Emu.sleep(500);
            Emu.tapText("=Share the copy", 3000);
            File noSet = waitFor(share, ".scene.json", 25);
            assertNotNull("the scene file without its set was made", noSet);
            String noSetText = new String(java.nio.file.Files.readAllBytes(noSet.toPath()), "UTF-8");
            assertFalse("the set ticked off: no backdrop in the file", noSetText.contains("\"kind\":\"back\""));
            assertTrue("the character stays", noSetText.contains("\"kind\":\"cast\""));
            assertTrue("deleted", noSet.delete());
            Emu.sleep(2500);                                     // (the file is there before the share sheet: a Back too early is the scene's, and closes it)
            Emu.shell("input keyevent 4");                       // out of the share sheet
            Emu.sleep(1500);
            Emu.tap(byDesc(root, "Export:"));
            Emu.sleep(1200);
            Emu.tapText("=One frame", 3000);
            Emu.sleep(500);
            shot(out, "1b-export-frame");
            Emu.tapText("=Share the picture", 3000);
            File png = waitFor(share, ".png", 20);
            assertNotNull("a picture was made", png);
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(png.getPath());
            assertNotNull("the picture reads", b);
            int distinct = 0;
            java.util.HashSet<Integer> seen = new java.util.HashSet<>();
            for (int y = 0; y < b.getHeight(); y += Math.max(1, b.getHeight() / 24))
                for (int x = 0; x < b.getWidth(); x += Math.max(1, b.getWidth() / 24)) seen.add(b.getPixel(x, y));
            distinct = seen.size();
            Log.i(Emu.TAG, "export frame " + b.getWidth() + "x" + b.getHeight() + " distinct colours " + distinct);
            assertTrue("the picture is the scene, not a blank (distinct colours " + distinct + ")", distinct > 6 && b.getWidth() > 200);
            Emu.save(b, new File(out, "2-the-frame-exported.png"));
            Emu.sleep(2500);                                     // (the file is there before the share sheet: a Back too early is the scene's, and closes it)
            Emu.shell("input keyevent 4");                       // out of the share sheet
            Emu.sleep(1500);
            // the scene's own file
            Emu.tap(byDesc(root, "Export:"));
            Emu.sleep(1200);
            Emu.tapText("=Editable copy", 3000);
            Emu.sleep(500);
            assertTrue("Share the copy", click("Share the copy"));
            File js = waitFor(share, ".scene.json", 25);
            assertNotNull("the scene file was made (the folder is chosen, so it was kept first)", js);
            String text = new String(java.nio.file.Files.readAllBytes(js.toPath()), "UTF-8");
            assertTrue("it is a scene that carries its character", text.contains("joycreator.scene/1") && text.contains("\"characters\""));
            Emu.shell("input keyevent 4");
        }
    }

    private static File waitFor(File dir, String ending, int seconds) {
        for (int i = 0; i < seconds * 2; i++) {
            File[] l = dir.listFiles();
            if (l != null) for (File f : l) if (f.getName().endsWith(ending) && f.length() > 100) return f;
            Emu.sleep(500);
        }
        return null;
    }

    private static String sceneText(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object scene = r.getClass().getMethod("scene").invoke(r);
                v[0] = (String) scene.getClass().getMethod("text").invoke(scene);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static boolean open(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        boolean[] v = new boolean[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = (Boolean) r.getClass().getMethod("isOpen").invoke(r);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        assertNotNull("no screenshot", s);
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    /** Waits up to 5 s for it (a chip row may still be sliding in after the tap before) and fails naming it when it never comes. */
    private static View byDesc(View root, String prefix) {
        for (int i = 0; i < 25; i++) {
            View v = findDesc(root, prefix);
            if (v != null) return v;
            Emu.sleep(200);
        }
        Log.i(Emu.TAG, "FAIL  not on the screen: a button described \"" + prefix + "\"");
        throw new AssertionError("not on the screen: a button described \"" + prefix + "\"");
    }

    private static View findDesc(View root, String prefix) {
        View[] out = new View[1];
        Emu.ins().runOnMainSync(() -> {
            for (View v : all(root)) {
                CharSequence d = v.getContentDescription();
                if (d != null && d.toString().startsWith(prefix) && v.isShown()) { out[0] = v; return; }
            }
        });
        return out[0];
    }

    /** A tappable thing with this text (the chair's chips, the sheet's buttons), not a label that only says it. */
    private static View byText(View root, String text) {
        for (int i = 0; i < 25; i++) {
            View[] out = new View[1];
            Emu.ins().runOnMainSync(() -> {
                for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) { out[0] = v; return; }
            });
            if (out[0] != null) return out[0];
            Emu.sleep(200);
        }
        Log.i(Emu.TAG, "FAIL  not on the screen: a button saying \"" + text + "\"");
        throw new AssertionError("not on the screen: a button saying \"" + text + "\"");
    }

    private static boolean hasText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown()) return true;
        return false;
    }

    /** The strip is the layout the scene classes tagged. */
    private static View stripView(View root) {
        for (View v : all(root)) if ("scene-strip".equals(v.getTag()) && v.isShown()) return v;
        return null;
    }

    private static int stripParts(View root) {
        View s = stripView(root);
        return s instanceof ViewGroup ? ((ViewGroup) s).getChildCount() : 0;
    }

    /** A node of whatever window is in front (a dialog is its own window, not part of the room's views). */
    private static android.view.accessibility.AccessibilityNodeInfo node(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return null;
        List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo n = node(text);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = f.get(o);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }
}
