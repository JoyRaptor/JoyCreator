package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
public class AvatarSceneRoomTest {

    @Test
    public void sceneOnTheFourStages() throws Exception {
        File out = Emu.dir("sceneroom");
        Emu.turn();
        // started by its intent, not ActivityScenario.launch: on the tablet the room never gives the idle screen launch waits for
        // (the 12-05 cards run sat 25 minutes in it; this one sat 34 with no picture)
        Emu.ins().getTargetContext().startActivity(new android.content.Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        AvatarRoomActivity[] a = new AvatarRoomActivity[1];
        try {
            Emu.sleep(4000);
            a[0] = Emu.resumed(AvatarRoomActivity.class, 60_000);
            View root = a[0].getWindow().getDecorView();
            look = new LookSweep(a[0].getResources().getDisplayMetrics().density, root.getWidth());
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {                     // a slow emulator takes its time to lay the room out
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the director's chair button", chair);
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            // one real tap: Emu.tap waits until the room's window can take a touch (the 12-05 misses were taps Android dropped while the
            // screen was frozen at boot, "no touchable window"; the old retry of three taps and a performClick is gone)
            Emu.tap(chair);
            Emu.tap(mustText(root, "Scene"));
            Emu.sleep(1200);
            shot(out, "1-scene-part-on-the-strip");
            assertEquals("the chair's menu (Scene / Character / Shots) sits over other buttons of the room", "", chipsOverButtons(root));
            View add = byDesc(root, "Make a new scene on a set");
            assertNotNull("the New scene add card on the Scene part", add);
            Emu.tap(add);
            Emu.sleep(900);
            assertNotNull("the set sheet opens", node("Pick a set to start on"));
            shot(out, "2-new-scene-sheet");
            assertTrue("Meadow in the sheet", click("Meadow"));
            Emu.sleep(2500);
            assertTrue("a scene is in hand", open(a[0]));
            Emu.sleep(1500);
            // the emulator has no Joy Creator folder chosen, so the saved card is a phone check; the room says so instead
            shot(out, "3-meadow-in-perform");
            Emu.tap(byDesc(root, "Show the frame"));
            Emu.sleep(1500);
            shot(out, "4-meadow-frame-on");
            Emu.tap(mustText(root, "Set up"));
            Emu.sleep(1500);
            assertNotNull("Set up shows the set's picture cards", byDesc(root, "Put Night behind"));
            shot(out, "5-set-up");
            final View night = byDesc(root, "Put Night behind");     // (below the panel's fold on a phone: bring it into view first, as a finger scrolls)
            Emu.ins().runOnMainSync(() -> night.requestRectangleOnScreen(new android.graphics.Rect(0, 0, night.getWidth(), night.getHeight()), true));
            Emu.sleep(600);
            Emu.tap(night);
            Emu.sleep(1500);
            shot(out, "6-night");
            Emu.tap(mustText(root, "Arrange"));
            Emu.sleep(1200);
            View addCh = byText(root, "+ Character");
            assertNotNull("the + Character chip in Arrange", addCh);
            Emu.tap(addCh);
            Emu.sleep(1500);
            assertNotNull("who comes in sheet", node("Add a character"));
            // a new scene starts with the room's character standing in it (audit A item 8, the pilot's scene.create): count from there
            final int born = castCount(a[0]);
            shot(out, "7-who-comes-in");
            assertTrue("Topps", click("Topps"));
            Emu.sleep(3500);
            shot(out, "8-topps-in-the-scene");
            // the room's Undo is the scene's while a scene is open: it takes Topps back out (not an edit of some character)
            assertEquals("Topps is in the scene", born + 1, castCount(a[0]));
            View undo = byDesc(root, "Undo");
            assertNotNull("the Undo button says what it undoes in the scene", undo);
            Emu.tap(undo);
            Emu.sleep(1500);
            assertEquals("Undo took Topps back out of the scene", born, castCount(a[0]));
            shot(out, "8b-undone");
            View redo = byDesc(root, "Redo");
            assertNotNull("the Redo button follows the scene's history", redo);
            Emu.tap(redo);
            Emu.sleep(2500);
            assertEquals("Redo brought Topps back", born + 1, castCount(a[0]));
            Emu.tap(mustText(root, "Motion"));
            Emu.sleep(1200);
            shot(out, "9-motion");
            Emu.tap(mustText(root, "Perform"));
            Emu.sleep(2500);
            shot(out, "10-perform-with-topps");
            // hold the frame button: its sheet (a dialog, its own window) and the look of it
            View fb = byDesc(root, "The frame is on");
            assertNotNull("the frame button says the frame is on", fb);
            Emu.ins().runOnMainSync(fb::performLongClick);
            Emu.sleep(1200);
            assertNotNull("the frame's sheet opens on a long press", node("The shape"));
            shot(out, "10b-frame-sheet");
            assertTrue("Done closes the sheet", click("Done"));
            Emu.sleep(1200);
            Emu.tap(mustText(root, "Set up"));
            Emu.sleep(1200);
            Emu.closeFirstRunDoor(a[0]);                         // (a fresh Topps's Set up opens the first-run door over the panel)
            View leave = mustText(root, "Leave");                                   // (below the panel's fold on a phone: brought into view first, as a finger scrolls)
            Emu.ins().runOnMainSync(() -> leave.requestRectangleOnScreen(new android.graphics.Rect(0, 0, leave.getWidth(), leave.getHeight()), true));
            Emu.sleep(600);
            View leaveNow = mustText(root, "Leave");                 // (the card may be built again after Set up: tap the Leave that is on screen now, not the one found before the scroll)
            int[] at = new int[2];
            Emu.ins().runOnMainSync(() -> leaveNow.getLocationOnScreen(at));
            Log.i(Emu.TAG, "SCENEROOM Leave at " + at[0] + "," + at[1] + " " + leaveNow.getWidth() + "x" + leaveNow.getHeight() + " shown " + leaveNow.isShown() + (leaveNow == leave ? "" : " (the card was built again)"));
            shot(out, "11-before-leave");
            Emu.tap(leaveNow);
            Emu.sleep(2000);
            shot(out, "12-after-leave");
            assertFalse("left the scene", open(a[0]));
            shot(out, "11-back-on-the-empty-scene");
            assertFalse("the room closed", a[0].isFinishing());
            Log.i(Emu.TAG, "scene look sweep\n" + (look.report().isEmpty() ? "  all on Studio's look\n" : look.report()));
            assertEquals("the scene's cards are not on Studio's look:\n" + look.report(), 0, look.found.size());
        } finally {
            if (a[0] != null) Emu.ins().runOnMainSync(() -> a[0].finish());
        }
    }

    private static int castCount(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        int[] v = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object sc = r.getClass().getMethod("scene").invoke(r);
                v[0] = ((java.util.List<?>) sc.getClass().getMethod("cast").invoke(sc)).size();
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

    /** Studio's look measured on every picture (look part 3: the scene's cards were never held to it). */
    private LookSweep look;

    private void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        assertNotNull("no screenshot", s);
        if (look != null) Emu.ins().runOnMainSync(() -> look.views(name));
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    /** A tappable thing with this text (the chair's chips, the sheet's buttons), not a label that only says it. */
    private static View byText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        return null;
    }

    /**
     * The open chair's chips must not sit over another button (look, pick, hold ...: with the chips see-through their icons showed
     * through "Character" and "Shots", 12-05 scene cards). Names the buttons the chips cover, "" when none.
     */
    private static String chipsOverButtons(View root) {
        StringBuilder sb = new StringBuilder();
        String[] names = {"Scene", "Character", "Shots"};
        final List<View> all = all(root);
        final Object[] done = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            List<View> chips = new ArrayList<>();
            for (String n : names) {
                View c = byText(root, n);
                if (c != null) chips.add(c);
            }
            for (View c : chips) {
                int[] a = new int[2];
                c.getLocationOnScreen(a);
                android.graphics.Rect cr = new android.graphics.Rect(a[0], a[1], a[0] + c.getWidth(), a[1] + c.getHeight());
                for (View v : all) {
                    if (chips.contains(v) || !v.isShown() || !v.hasOnClickListeners() || v.getWidth() < 8 || v.getHeight() < 8) continue;
                    if (v.getWidth() >= root.getWidth() * 0.9f) continue;          // a whole-screen layer is not a button
                    int[] b = new int[2];
                    v.getLocationOnScreen(b);
                    android.graphics.Rect vr = new android.graphics.Rect(b[0], b[1], b[0] + v.getWidth(), b[1] + v.getHeight());
                    if (android.graphics.Rect.intersects(cr, vr) && !(v instanceof TextView && ((TextView) v).getText().length() > 0 && chips.contains(v)))
                        sb.append(((TextView) c).getText()).append(" over ").append(v.getClass().getSimpleName()).append(' ')
                                .append(v.getContentDescription() == null ? "" : v.getContentDescription()).append("; ");
                }
            }
            done[0] = sb.toString();
        });
        return sb.toString();
    }

    /** Like byText, but a card rebuilt while a character's file is still coming in gets time to come back. */
    private static View mustText(View root, String text) {
        View v = byText(root, text);
        for (int i = 0; i < 30 && v == null; i++) {
            Emu.sleep(500);
            v = byText(root, text);
        }
        assertNotNull("no tappable text \"" + text + "\"", v);
        return v;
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
