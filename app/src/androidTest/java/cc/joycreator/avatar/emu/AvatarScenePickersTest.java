package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Parity checklist items 37, 38, 39 (lane E): the scene's pickers and Set up as the pilot's, on the emulator, with a picture of
 * each step (pictures/scene-pickers/) for the draft pairs.
 * <ol>
 * <li>37: "A new scene" is a row of picture cards, one per set (Plain, Meadow, Room, Night, Studio), with the pilot's note.</li>
 * <li>38: the strip's character card shows the character's picture; "Add a character" (the pilot's title) is picture cards.</li>
 * <li>39: Set up has Add to the scene (Character, Object, Backdrop, Foreground), the set's picture cards, "In this scene" rows with
 * pictures, the scene's own card.</li>
 * </ol>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarScenePickersTest {

    @Test
    public void pickersAndSetUpAsThePilot() throws Exception {
        File out = Emu.dir("scene-pickers");
        Emu.ins().getTargetContext().startActivity(new android.content.Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(4000);
        final AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
        View root = a.getWindow().getDecorView();
        View chair = null;
        for (int i = 0; i < 60 && chair == null; i++) {
            chair = byDesc(root, "The director");
            if (chair == null) Emu.sleep(1000);
        }
        assertNotNull("the director's chair button", chair);
        Emu.closeFirstRunDoor(a);                          // (a cleared app opens with it over the panel)
        Emu.sleep(2000);
        final Object ui = field(a, "sceneUi");
        Emu.ins().runOnMainSync(() -> {
            try {
                ui.getClass().getMethod("newScene").invoke(ui);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(2500);                                                  // (the set pictures are painted off the main thread)
        shot(out, "1-new-scene-sheet");
        // 37: one picture card per set, the pilot's note
        check("the pilot's note under the set cards", (node("Pick a set to start on")) != null);
        int sets = 0;
        for (String s : new String[]{"Start on the plain dark stage", "Start on the Meadow set", "Start on the Room set", "Start on the Night set", "Start on the Studio set"})
            if (node(s) != null) sets++;
        check("a picture card for each set (Plain, Meadow, Room, Night, Studio)" + " (" + sets + ")", sets == 5);
        {   // AVA-q: the row says there is more, as the pilot's: the card after the last whole one peeks at the sheet's edge
            float dp = a.getResources().getDisplayMetrics().density;
            int peek = 0, whole = 0;
            for (String s : new String[]{"Start on the plain dark stage", "Start on the Meadow set", "Start on the Room set", "Start on the Night set", "Start on the Studio set"}) {
                android.view.accessibility.AccessibilityNodeInfo n = node(s);
                if (n == null || !n.isVisibleToUser()) continue;
                android.graphics.Rect r = new android.graphics.Rect();
                n.getBoundsInScreen(r);
                if (r.width() >= Math.round(100 * dp)) whole++;
                else if (r.width() >= Math.round(12 * dp)) peek = r.width();
            }
            Log.i(Emu.TAG, "SCENEPICKERS set cards whole " + whole + ", next peeks " + peek + " px");
            check("the next set card peeks past the whole ones, so the row says it scrolls (whole " + whole + ", peek " + peek + " px)", peek > 0);
        }
        if (!click("Start on the Meadow set")) {
            check("Meadow's card", false);
            click("Meadow");                                            // (the old sheet: a list of words)
        }
        boolean open = false;
        for (int i = 0; i < 30 && !open; i++) {
            Emu.sleep(500);
            open = !"".equals(sceneName(a));
        }
        if (!open) {                                                    // (old code: no card opened one) open Meadow directly, so 38 and 39 are still checked
            Log.i(Emu.TAG, "SCENEPICKERS no card opened a scene: opening Meadow by room.create");
            Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            Emu.sleep(800);
            final Object room = field(a, "sceneRoom");
            Emu.ins().runOnMainSync(() -> {
                try {
                    room.getClass().getMethod("create", String.class, String.class).invoke(room, "meadow", "Scene 1");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            for (int i = 0; i < 30 && !open; i++) {
                Emu.sleep(500);
                open = !"".equals(sceneName(a));
            }
        }
        assertTrue("a scene is in hand", open);
        Emu.sleep(2000);
        // 38: the strip's character card carries the character's picture
        if (byDesc(root, "Take Topps in hand") == null) {
            Emu.tap(chair);
            Emu.sleep(1500);
            View chChip = byText(root, "Character");
            if (chChip != null) Emu.tap(chChip);
            Emu.sleep(1500);
        }
        View card = null;
        for (int i = 0; i < 20 && (card == null || picOf(card) == null); i++) {
            card = byDesc(root, "Take Topps in hand");
            Emu.sleep(500);
        }
        shot(out, "2-strip-character-card");
        check("Topps's card on the strip", (card) != null);
        check("Topps's card on the strip shows his picture", (picOf(card)) != null);
        // 36: in a scene the round buttons stand below the picture (the pilot pushes the picture up clear of them), the chips have icons
        View fb = byDesc(root, "Show the frame");
        if (fb == null) fb = byDesc(root, "The frame is on");
        String over = overPicture(a, chair) + overPicture(a, fb);
        check("the chair and the frame button stand off the scene's picture" + over, over.isEmpty());
        boolean wasOpen = byText(root, "Shots") != null;
        if (!wasOpen) Emu.tap(chair);
        Emu.sleep(1200);
        shot(out, "2b-scene-chair-open");
        for (String k : new String[]{"Scene", "Character", "Shots"}) {
            View chip = byText(root, k);
            check("the chair's " + k + " chip has its icon", chip instanceof TextView && ((TextView) chip).getCompoundDrawablesRelative()[0] != null);
        }
        if (!wasOpen) Emu.tap(chair);
        Emu.sleep(800);
        // 39: Set up of the scene
        // AVA-e path tabs: a character in hand puts its tab after the scene's, whose tab then puts it down; the scene's own panel
        // (Set up with Leave, the scene's head) is back after that tap, as a finger does it
        // (Perform has no path row: Set up first, then the scene's tab puts Topps down)
        Emu.tap(mustText(root, "Set up"));
        Emu.sleep(2500);
        Emu.closeFirstRunDoor(a);                                // (a fresh Topps's Set up opens the first-run door over the panel)
        View putDown = byDesc(root, "Put down ");
        Log.i(Emu.TAG, "SCENEPICKERS the scene's tab " + (putDown != null ? "puts Topps down" : "is not there (nothing in hand)"));
        if (putDown != null) {
            Emu.tap(putDown);
            Emu.sleep(1500);
        }
        shot(out, "3-scene-set-up");
        // 39 header (lane I, PILOT_14): the panel head is the scene's own tab (its name with the director's chair), not the character's
        String sceneNow = sceneName(a);
        check("the panel head's tab is the scene's name (" + sceneNow + "), where you are", (byDesc(root, sceneNow + ": where you are")) != null);
        check("the panel head is not the character's (no Topps tab)", (byDesc(root, "Topps: where you are")) == null);
        // 39 (lane L, PILOT_14): the Scenes tile stands LEFT of the scene's tab and the four-way row, level with the head's top (where the body
        // map stands on a character), not under the tabs; the one-line hint is under the row, to the tile's right; the Character add chip is green
        View tile = byDesc(root, "Scenes: change scene");
        View head = byDesc(root, sceneNow + ": where you are");
        View setUpTab = byText(root, "Set up");
        View hint = null;
        for (View v : all(root)) if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().startsWith("Bring things in")) hint = v;
        if (tile == null || head == null || setUpTab == null || hint == null) check("the scene head's parts are found (tile, tab, Set up, hint)", false);
        else {
            int[] t = new int[2], h = new int[2], u = new int[2], n = new int[2];
            tile.getLocationOnScreen(t);
            head.getLocationOnScreen(h);
            setUpTab.getLocationOnScreen(u);
            hint.getLocationOnScreen(n);
            check("the Scenes tile is left of the scene's tab (" + t[0] + " vs " + h[0] + ")", t[0] + tile.getWidth() <= h[0] + 2);
            check("the Scenes tile is left of the four-way row (" + t[0] + " vs " + u[0] + ")", t[0] + tile.getWidth() <= u[0] + 2);
            check("the Scenes tile's top is level with the scene's tab, not under the row (" + t[1] + " vs " + h[1] + ")", Math.abs(t[1] - h[1]) <= tile.getHeight() / 2 && t[1] < u[1]);
            check("the hint stands under the row, right of the tile (" + n[0] + "," + n[1] + ")", n[0] >= t[0] + tile.getWidth() && n[1] > u[1]);
        }
        final Object roomNow = field(a, "sceneRoom");                    // nothing taken (the pilot: the Character chip is go-coloured only then)
        Emu.ins().runOnMainSync(() -> {
            try {
                java.lang.reflect.Method m = roomNow.getClass().getDeclaredMethod("select", String.class);
                m.setAccessible(true);
                m.invoke(roomNow, (Object) null);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(1200);
        shot(out, "3b-scene-set-up-nothing-taken");
        View addChar = byDesc(root, "Bring a character into the scene");
        check("the Character add chip is the green go chip, not cyan", addChar != null && greenChip(addChar));
        for (String d : new String[]{"Bring a character into the scene", "A picture from a file that stands", "A picture from a file behind", "A picture from a file in front"})
            check("Add to the scene: " + d, (byDesc(root, d)) != null);
        View night = byDesc(root, "Put Night behind");
        check("the set's picture cards", (night) != null);
        check("the Night card shows the Night set", (picOf(night)) != null);
        View row = null;
        for (int i = 0; i < 10 && (row == null || picOf(row) == null); i++) {
            row = byDesc(root, "Take Topps in hand");
            Emu.sleep(500);
        }
        check("Topps in the In this scene list", (row) != null);
        check("Topps's row in In this scene shows his picture", (picOf(row)) != null);
        check("the scene's own card (Scenes)", (byDesc(root, "Scenes: change scene")) != null);
        // 38: Add a character, the pilot's picture cards
        View addCh = byDesc(root, "Bring a character into the scene");
        if (addCh == null) addCh = byText(root, "+ Character");
        if (addCh != null) Emu.tap(addCh);
        Emu.sleep(2500);
        shot(out, "4-add-a-character");
        check("the sheet has the pilot's title", (node("Add a character")) != null);
        check("Topps's card", (node("Bring Topps into the scene")) != null);
        check("Pip's card", (node("Bring Pip into the scene")) != null);
        boolean drawn = false;                                          // the cards carry the characters' pictures (drawn off the main thread)
        for (int i = 0; i < 40 && !drawn; i++) {
            drawn = colourIn("Bring Topps into the scene") && colourIn("Bring Puddle into the scene");
            if (!drawn) Emu.sleep(500);
        }
        shot(out, "4b-add-a-character-pictures");
        check("Topps's and Puddle's cards show their pictures", drawn);
        Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        Emu.sleep(800);
        // the Scenes sheet from the scene's own card
        View scenesCard = byDesc(root, "Scenes: change scene");
        if (scenesCard != null) Emu.tap(scenesCard);
        Emu.sleep(2000);
        shot(out, "5-scenes-sheet");
        Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        assertEquals("parity checks that failed", "", String.join("; ", bad));
        Log.i(Emu.TAG, "SCENEPICKERS passed");
    }

    private final List<String> bad = new ArrayList<>();

    /** A soft check: every one is tried, and the test fails at the end naming all that failed (so old code shows each gap). */
    private void check(String what, boolean ok) {
        Log.i(Emu.TAG, "SCENEPICKERS " + (ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad.add(what);
    }

    // ── helpers ──
    private static String sceneName(AvatarRoomActivity a) throws Exception {
        Object room = field(a, "sceneRoom");
        final String[] n = {""};
        Emu.ins().runOnMainSync(() -> {
            try {
                Object sc = room.getClass().getMethod("scene").invoke(room);
                if (sc != null) n[0] = String.valueOf(sc.getClass().getMethod("name").invoke(sc));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return n[0];
    }

    /** The first ImageView inside {@code v} showing a picture, or null. */
    private static Object picOf(View v) {
        final Object[] r = {null};
        if (v == null) return null;
        Emu.ins().runOnMainSync(() -> {
            for (View c : all(v)) if (c instanceof ImageView && ((ImageView) c).getDrawable() != null) {
                r[0] = ((ImageView) c).getDrawable();
                break;
            }
        });
        return r[0];
    }

    /** "" when {@code v} does not overlap the scene's picture on the glass (SceneRoom.picRect, in SceneUi's pixels); else how. */
    private static String overPicture(AvatarRoomActivity a, View v) throws Exception {
        if (v == null) return " (button not found)";
        final Object room = field(a, "sceneRoom"), ui = field(a, "sceneUi");
        java.lang.reflect.Field f = room.getClass().getDeclaredField("picRect");
        f.setAccessible(true);
        final String[] r = {""};
        Emu.ins().runOnMainSync(() -> {
            try {
                float[] p = (float[]) f.get(room);
                if (p == null) {
                    r[0] = " (no picture rectangle)";
                    return;
                }
                int[] u = new int[2], b = new int[2];
                ((View) ui).getLocationOnScreen(u);
                v.getLocationOnScreen(b);
                android.graphics.RectF pic = new android.graphics.RectF(p[0] + u[0], p[1] + u[1], p[2] + u[0], p[3] + u[1]);
                android.graphics.RectF btn = new android.graphics.RectF(b[0] + 1, b[1] + 1, b[0] + v.getWidth() - 1, b[1] + v.getHeight() - 1);
                if (android.graphics.RectF.intersects(pic, btn)) r[0] = " (" + v.getContentDescription().toString().split(":")[0] + " " + btn.toShortString() + " over picture " + pic.toShortString() + ")";
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    /**
     * True when the card labelled {@code text} shows colour in its upper part (a character's picture), not only the card's grey
     * ground: over 3% of its pixels are clearly coloured. Read off the screen, since the sheet is its own window.
     */
    private static boolean colourIn(String text) {
        android.view.accessibility.AccessibilityNodeInfo n = node(text);
        while (n != null && !n.isClickable()) n = n.getParent();
        if (n == null) return false;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        Bitmap s = Emu.screen();
        if (s == null || r.isEmpty()) return false;
        int x0 = Math.max(0, r.left), y0 = Math.max(0, r.top), x1 = Math.min(s.getWidth(), r.right), y1 = Math.min(s.getHeight(), r.top + r.height() * 6 / 10);
        int coloured = 0, all = 0;
        for (int y = y0; y < y1; y += 2)
            for (int x = x0; x < x1; x += 2) {
                int p = s.getPixel(x, y), rr = (p >> 16) & 255, gg = (p >> 8) & 255, bb = p & 255;
                if (Math.max(rr, Math.max(gg, bb)) - Math.min(rr, Math.min(gg, bb)) > 60) coloured++;
                all++;
            }
        s.recycle();
        Log.i(Emu.TAG, "SCENEPICKERS colour in " + text + ": " + coloured + " of " + all);
        return all > 0 && coloured * 100 > all * 3;
    }

    /** True when the chip's top edge (above its words) is Studio's go green: green clearly over red and blue (cyan has no red and much blue). */
    private static boolean greenChip(View v) {
        int[] p = new int[2];
        v.getLocationOnScreen(p);
        Bitmap s = Emu.screen();
        if (s == null) return false;
        long r = 0, g = 0, b = 0, n = 0;
        for (int x = p[0] + v.getWidth() * 4 / 10; x < p[0] + v.getWidth() * 6 / 10; x += 2) {
            int px = s.getPixel(Math.min(s.getWidth() - 1, x), Math.min(s.getHeight() - 1, p[1] + 4));
            r += (px >> 16) & 255;
            g += (px >> 8) & 255;
            b += px & 255;
            n++;
        }
        s.recycle();
        if (n == 0) return false;
        Log.i(Emu.TAG, "SCENEPICKERS Character chip top edge rgb " + r / n + "," + g / n + "," + b / n);
        return g / n > r / n + 40 && g / n > b / n + 40;
    }

    private static void shot(File out, String name) throws Exception {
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

    private static View byText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        return null;
    }

    private static View mustText(View root, String text) {
        View v = null;
        for (int i = 0; i < 20 && v == null; i++) {
            v = byText(root, text);
            if (v == null) Emu.sleep(250);
        }
        assertNotNull("no tappable text " + text, v);
        return v;
    }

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
        java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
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
