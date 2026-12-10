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
public class AvatarSceneTakeTest {

    /** Two characters in a scene each record a take, then play together on one clock. */
    @Test
    public void twoCharactersRecordAndPlayTogether() throws Exception {
        File out = Emu.dir("scenetakes");
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the director's chair button", chair);
            Log.i(Emu.TAG, "TAKETEST chair found " + chairState(chair) + " menuOpen=" + menuOpen(a[0]));
            Emu.tap(chair);
            Log.i(Emu.TAG, "TAKETEST chair tapped " + chairState(chair));
            Emu.sleep(600);
            Log.i(Emu.TAG, "TAKETEST 600 ms after the tap: Scene chip " + (byText(root, "Scene") != null) + ", menuOpen=" + menuOpen(a[0]));
            if (byText(root, "Scene") == null) {                               // no retry: what happened to the tap is the finding
                Emu.sleep(5000);
                Log.i(Emu.TAG, "TAKETEST 5.6 s after the tap: Scene chip " + (byText(root, "Scene") != null) + ", menuOpen=" + menuOpen(a[0]) + " " + chairState(chair));
                shot(out, "FAIL-chair-menu");
            }
            Emu.tap(mustText(root, "Scene"));
            Emu.sleep(600);
            Emu.tap(mustText(root, "Character"));
            Emu.sleep(1000);
            Emu.tap(must(root, "Make a new scene on a set"));
            Emu.sleep(900);
            Log.i(Emu.TAG, "TAKETEST chair, Scene, Character, new scene done");
            assertTrue("Meadow", click("Meadow"));
            Emu.sleep(2500);
            Log.i(Emu.TAG, "TAKETEST Meadow chosen");
            Emu.tap(mustText(root, "Arrange"));
            Emu.sleep(1000);
            // a new scene brings in the character the room had in hand (Topps): add Pip to make it two (AVA-f: adding Topps as well
            // made three, whose group shot is "Everyone", not "Two-shot")
            for (String who : new String[]{"Pip"}) {
                Log.i(Emu.TAG, "TAKETEST tap + Character for " + who);
                Emu.tap(mustText(root, "+ Character"));
                Emu.sleep(1500);
                boolean ok = false;
                for (int k = 0; k < 15 && !ok; k++) {                  // the list is read off the main thread: wait for it
                    ok = click(who);
                    if (!ok) Emu.sleep(1000);
                    Log.i(Emu.TAG, "TAKETEST click " + who + " try " + k + " -> " + ok);
                }
                if (!ok) shot(out, "FAIL-add-" + who);                                        // what is on the screen when the sheet has no such name
                assertTrue(who, ok);
                Emu.sleep(3000);
            }
            // both characters' files must have come in (on a slow emulator a file takes seconds; a person sees them arrive)
            long t0 = System.currentTimeMillis();
            while (System.currentTimeMillis() - t0 < 120000 && docCount(a[0]) < 2) Emu.sleep(500);
            Log.i(Emu.TAG, "TAKETEST both files in after " + (System.currentTimeMillis() - t0) + " ms: " + docCount(a[0]));
            Emu.sleep(1500);
            shot(out, "1-two-characters");
            Emu.tap(mustText(root, "Perform"));
            Emu.sleep(2000);
            shot(out, "2-perform-in-the-scene");
            Log.i(Emu.TAG, "TAKETEST in Perform");
            // the first one in hand records a pass with the room's own Record button, once one IS in hand: the cast's loader can
            // still be working after both files are in (AVA-f: Record tapped before the hand arrived made no take, half the runs)
            long h0 = System.currentTimeMillis();
            while (System.currentTimeMillis() - h0 < 60000 && handId(a[0]) == null) Emu.sleep(500);
            Log.i(Emu.TAG, "TAKETEST hand " + handId(a[0]) + " after " + (System.currentTimeMillis() - h0) + " ms");
            assertNotNull("a character is in hand before Record", handId(a[0]));
            View rec = byDesc(root, "Record a pass");
            assertNotNull("the room's Record button works in a scene (Perform's panel)", rec);
            Log.i(Emu.TAG, "TAKETEST tap Record (start)");
            Emu.tap(rec);
            Emu.sleep(3000);
            Log.i(Emu.TAG, "TAKETEST tap Record (stop)");
            Emu.tap(must(root, "Record a pass"));
            Emu.sleep(1500);
            assertEquals("one take in the scene", 1, takes(a[0]));
            // the other one takes the hand and records
            String first = handName(a[0]), other = "Topps".equals(first) ? "Pip" : "Topps";
            Log.i(Emu.TAG, "TAKETEST first take by " + first + ", now " + other);
            View next = byDesc(root, "Take " + other + " in hand");
            assertNotNull(other + " card on the Character part", next);
            intoView(next);
            Emu.tap(next);
            Emu.sleep(1500);
            Log.i(Emu.TAG, "TAKETEST tap Record 2 (start)");
            Emu.tap(must(root, "Record a pass"));
            Emu.sleep(3000);
            Log.i(Emu.TAG, "TAKETEST tap Record 2 (stop)");
            Emu.tap(must(root, "Record a pass"));
            Emu.sleep(1500);
            assertEquals("two takes in the scene", 2, takes(a[0]));
            shot(out, "3-two-takes");
            View play = byDesc(root, "Play the whole scene");
            assertNotNull("the strip's Play the whole scene", play);
            intoView(play);                                                    // AVA-f: with three on the strip the card is past the right edge; a tap there is lost
            Emu.tap(play);
            Emu.sleep(1500);
            shot(out, "4-playing-together");
            assertTrue("the scene is playing", call(a[0], "playingAll"));
            View stop = must(root, "Stop the scene");
            intoView(stop);
            Emu.tap(stop);
            Emu.sleep(1000);
            assertFalse("the scene stopped", call(a[0], "playingAll"));
            // shots: the Shots part turns the frame on; a two-shot and a close-up on Topps move the camera
            Emu.tap(mustText(root, "Shots"));
            Emu.sleep(1500);
            tapShown(root, "Two-shot");
            Emu.sleep(2500);
            shot(out, "5-two-shot");
            tapShown(root, "Close on Topps");
            Emu.sleep(2500);
            shot(out, "6-close-on-topps");
            tapShown(root, "Wide. Tap to go there");
            Emu.sleep(2000);
            shot(out, "7-wide-again");
            // the camera by hand: drag the empty stage, then keep the view as a shot of the scene
            int shotsBefore = shotCount(a[0]);
            // one quick flick: the finger goes down, ONE move event past the slop arrives, the finger comes up (what a slow device hands over
            // for a fast flick; the adb swipe delivers however many moves the emulator manages, which made this check come and go)
            long f0 = android.os.SystemClock.uptimeMillis();
            Emu.touch(f0, f0, android.view.MotionEvent.ACTION_DOWN, 140, 480);
            Emu.touch(f0, f0 + 40, android.view.MotionEvent.ACTION_MOVE, 340, 560);
            Emu.touch(f0, f0 + 80, android.view.MotionEvent.ACTION_UP, 340, 560);
            Emu.sleep(1500);
            shot(out, "8-camera-by-hand");
            assertEquals("the camera is by hand", "free", shotKeyNow(a[0]));
            Emu.shell("input touchscreen swipe 1020 1000 300 1000 400");      // the Shots strip scrolls: bring its last card (the +) into view
            Emu.sleep(800);
            shot(out, "8b-strip-scrolled");
            View keep = must(root, "Keep the view the camera has now");
            Emu.ins().runOnMainSync(keep::performClick);                       // the card itself (where it sits on the strip is looked at in the picture)
            Emu.sleep(1500);
            assertEquals("the kept view is a shot of the scene", shotsBefore + 1, shotCount(a[0]));
            shot(out, "9-view-kept");
        }
    }

    private static View must(View root, String desc) {
        View v = byDesc(root, desc);
        if (v == null) {
            try {
                android.graphics.Bitmap s = Emu.screen();
                Emu.save(s, new File(Emu.dir("scenetakes"), "FAIL-" + System.nanoTime() + ".png"));
            } catch (Exception ignored) {
            }
        }
        assertNotNull("no shown view described \"" + desc + "\"", v);
        return v;
    }

    private static View mustText(View root, String text) {
        View v = byText(root, text);
        for (int i = 0; i < 20 && v == null; i++) {                      // a card is rebuilt while a character's file is still coming in: give it time
            Emu.sleep(500);
            v = byText(root, text);
        }
        assertNotNull("no tappable text \"" + text + "\"", v);
        return v;
    }

    private static int shotCount(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        int[] v = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object sc = r.getClass().getMethod("scene").invoke(r);
                v[0] = ((org.json.JSONArray) sc.getClass().getMethod("shots").invoke(sc)).length();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static String shotKeyNow(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = (String) r.getClass().getMethod("shotKey").invoke(r);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    /** Where a view is and how big, for the log: a tap at the middle of a view that has not been laid out yet lands in a corner. */
    private static String chairState(View v) {
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        return "at " + at[0] + "," + at[1] + " size " + v.getWidth() + "x" + v.getHeight() + " shown=" + v.isShown() + " alpha=" + v.getAlpha();
    }

    private static boolean menuOpen(AvatarRoomActivity a) throws Exception {
        Object ui = field(a, "sceneUi");
        if (ui == null) return false;
        Field f = ui.getClass().getDeclaredField("menuOpen");
        f.setAccessible(true);
        boolean[] r = new boolean[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                r[0] = f.getBoolean(ui);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    /** How many characters' files the scene has in. */
    private static int docCount(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        int[] v = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = r.getClass().getDeclaredField("docs");
                f.setAccessible(true);
                v[0] = ((java.util.Map<?, ?>) f.get(r)).size();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    /** Scrolls the strip the way a finger would until {@code v} is wholly on the screen (a tap only lands on what is shown). */
    private static void intoView(View v) {
        Emu.ins().runOnMainSync(() -> v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(600);
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        int w = v.getResources().getDisplayMetrics().widthPixels;
        Log.i(Emu.TAG, "TAKETEST into view: x " + at[0] + ".." + (at[0] + v.getWidth()) + " of " + w);
        assertTrue("\"" + v.getContentDescription() + "\" is on the screen", at[0] >= 0 && at[0] + v.getWidth() <= w);
    }

    /** {@link #must}, scrolled onto the screen, then tapped: the Shots strip runs past the right edge. */
    private static void tapShown(View root, String desc) {
        View v = must(root, desc);
        intoView(v);
        Emu.tap(v);
    }

    /** The name of the scene's character in hand (null: nobody yet). */
    private static String handName(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object h = r.getClass().getMethod("hand").invoke(r);
                Object sc = r.getClass().getMethod("scene").invoke(r);
                org.json.JSONObject it = h == null ? null : (org.json.JSONObject) sc.getClass().getMethod("item", String.class).invoke(sc, h);
                v[0] = it == null ? null : it.optString("name");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    /** The scene's character in hand (null: nobody yet). */
    private static String handId(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = (String) r.getClass().getMethod("hand").invoke(r);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static int takes(AvatarRoomActivity a) throws Exception {
        Object r = field(a, "sceneRoom");
        int[] v = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = r.getClass().getDeclaredField("takes");
                f.setAccessible(true);
                v[0] = ((java.util.Map<?, ?>) f.get(r)).size();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static boolean call(AvatarRoomActivity a, String method) throws Exception {
        Object r = field(a, "sceneRoom");
        boolean[] v = new boolean[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = (Boolean) r.getClass().getMethod(method).invoke(r);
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
