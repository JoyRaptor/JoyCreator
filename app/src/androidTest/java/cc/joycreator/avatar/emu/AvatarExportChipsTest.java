package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * AVA-s (the owner's decision of 12-10): a scene's Export keeps its centred card, and What goes is picture chips instead of tick boxes.
 * A scene with two characters (Topps, Pip) on Meadow; Export; every chip shows a real picture (Topps's is the room's own cast picture)
 * and its name, starts lit cyan, says on hover what a tap does, and is a tick box to a screen reader. Taps grey Pip and the set, then
 * Topps out and back; the scene file shared holds Topps alone and no set; reopened, the sheet starts all in again, and Send to Studio
 * with Pip and the set out hands Studio Topps alone. A screenshot at each step in files/avatar-emu/exportchips.
 * <p>
 * Planted faults ({@code -e fault}): {@code chips} blanks every chip's picture and kills its tap (the test must fail on the
 * pictures); {@code deadtap} only kills the taps (the test must fail on the chip staying lit).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarExportChipsTest {
    private static final String SET = "The set";

    @Test
    public void exportChipsShowPicturesAndDecideWhatGoes() throws Exception {
        File out = Emu.dir("exportchips");
        android.content.Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        File share = new File(app.getCacheDir(), "avatar-share");
        File drops = new File(app.getFilesDir(), "avatar_scene_drops");
        final String fault = Emu.fault();
        Log.i(Emu.TAG, "export chips, fault=" + fault);
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            twoCharacterScene(a[0], root, out);

            // ── the sheet, as it opens ──
            openExport(root);
            if (!"none".equals(fault) && !fault.isEmpty()) plant(fault);
            shot(out, "01-export-chips");
            assertNotNull("the scene's export sheet opens (the centred card)", Emu.find("=Export this scene", 3000));
            String[] names = {"Topps", "Pip", SET};
            for (String n : names) assertTicked(n, true);
            for (String n : names) {
                View chip = chip(n);
                assertNotNull("a chip for " + n, chip);
                assertEquals(n + " says its name under its picture", n, String.valueOf(band(chip).getText()));
                assertEquals(n + "'s hover", n.equals(SET) ? "Leave the set out" : "Leave " + n + " out", hover(chip, n.equals(SET)));
            }
            // pictures: each chip shows one, a real one (not the plain well), and Topps's is the room's own cast picture
            for (String n : names) assertPicture(n, fault);
            Bitmap castPic = castPic(a[0], castId(a[0], "Topps"));
            assertNotNull("the room drew Topps's cast picture", castPic);
            Bitmap toppsChip = bitmapOf(pic(chip("Topps")));
            assertTrue("Topps's chip shows the room's own cast picture of him", toppsChip == castPic || (toppsChip != null && toppsChip.sameAs(castPic)));
            for (String n : names) assertLit(n, true);
            assertTrue("the set's picture is the set in colour while it goes in", colourfulness(screenRect(pic(chip(SET)))) > 30);
            shot(out, "02-pictures-in");

            // ── taps: Pip and the set out ──
            Emu.tapText("=Pip", 3000);
            Emu.sleep(400);
            Emu.tapText("=" + SET, 3000);
            Emu.sleep(600);
            shot(out, "03-pip-and-set-out");
            assertTicked("Pip", false);
            assertTicked(SET, false);
            assertTicked("Topps", true);
            assertLit("Pip", false);
            assertLit(SET, false);
            assertLit("Topps", true);
            assertEquals("Pip's hover now says what a tap does", "Put Pip in", hover(chip("Pip"), false));
            assertEquals("the set's hover now", "Put the set in", hover(chip(SET), true));
            assertTrue("a chip left out is greyed (its picture has no colour)", colourfulness(screenRect(pic(chip(SET)))) < 14);
            // a second tap puts back
            Emu.tapText("=Topps", 3000);
            Emu.sleep(400);
            assertTicked("Topps", false);
            assertLit("Topps", false);
            Emu.tapText("=Topps", 3000);
            Emu.sleep(500);
            assertTicked("Topps", true);
            assertLit("Topps", true);
            shot(out, "04-topps-out-and-back");

            // ── the file honours them: Topps alone, no set ──
            clear(share, ".scene.json");
            Emu.tapText("=Editable copy", 3000);
            Emu.sleep(500);
            Emu.tapText("=Share the copy", 3000);
            File js = waitFor(share, ".scene.json", 25);
            assertNotNull("the scene file was made", js);
            JSONObject file = new JSONObject(new String(java.nio.file.Files.readAllBytes(js.toPath()), "UTF-8"));
            assertWhatWent("the shared file", file);
            Emu.shell("input keyevent 4");                                   // out of the share sheet
            Emu.sleep(1500);

            // ── reopened: all in again; Send to Studio honours the chips too ──
            openExport(root);
            if (!"none".equals(fault) && !fault.isEmpty()) plant(fault);
            for (String n : names) assertTicked(n + " (reopened)", n, true);
            shot(out, "05-reopened-all-in");
            Emu.tapText("=Pip", 3000);
            Emu.sleep(400);
            Emu.tapText("=" + SET, 3000);
            Emu.sleep(500);
            clear(drops, ".scene.json");
            Emu.tapText("=Send to Studio", 3000);
            File sent = waitFor(drops, ".scene.json", 25);
            assertNotNull("Send to Studio kept the scene for Studio", sent);
            assertWhatWent("what Send to Studio handed Studio", new JSONObject(new String(java.nio.file.Files.readAllBytes(sent.toPath()), "UTF-8")));
            Emu.sleep(4000);
            shot(out, "06-studio");
            Emu.shell("input keyevent 4");
        }
    }

    // ── the scene ──

    /** A new scene on Meadow brings the character in hand (Topps); Pip is added: two characters and the set. */
    private void twoCharacterScene(AvatarRoomActivity a, View root, File out) throws Exception {
        View chair = null;
        for (int i = 0; i < 60 && chair == null; i++) {
            chair = byDesc(root, "The director");
            if (chair == null) Emu.sleep(1000);
        }
        assertNotNull("the director's chair button", chair);
        Emu.tap(chair);
        Emu.sleep(600);
        Emu.tap(mustText(root, "Scene"));
        Emu.sleep(800);
        if (byDesc(root, "Make a new scene on a set") == null && byText(root, "Character") != null) {
            Emu.tap(byText(root, "Character"));
            Emu.sleep(1000);
        }
        View make = byDesc(root, "Make a new scene on a set");
        assertNotNull("Make a new scene on a set", make);
        Emu.tap(make);
        Emu.sleep(900);
        assertTrue("Meadow", click("Meadow"));
        Emu.sleep(2500);
        Emu.tap(mustText(root, "Arrange"));
        Emu.sleep(1000);
        Emu.tap(mustText(root, "+ Character"));
        Emu.sleep(1500);
        boolean ok = false;
        for (int k = 0; k < 15 && !ok; k++) {
            ok = click("Pip");
            if (!ok) Emu.sleep(1000);
        }
        if (!ok) shot(out, "FAIL-add-Pip");
        assertTrue("Pip", ok);
        long t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < 120000 && docCount(a) < 2) Emu.sleep(500);
        assertTrue("both characters' files came in", docCount(a) >= 2);
        assertNotNull("Topps is in the scene", castId(a, "Topps"));
        assertNotNull("Pip is in the scene", castId(a, "Pip"));
        Emu.sleep(1500);
        Emu.tap(mustText(root, "Perform"));
        Emu.sleep(2000);
    }

    private void openExport(View root) throws Exception {
        View exp = null;
        for (int i = 0; i < 10 && exp == null; i++) {
            exp = byDesc(root, "Export:");
            if (exp == null) Emu.sleep(500);
        }
        assertNotNull("the room's export button", exp);
        Emu.tap(exp);
        Emu.sleep(1200);
    }

    /** The scene file holds Topps alone among its characters, and none of the set (backdrop, objects, foreground). */
    private static void assertWhatWent(String what, JSONObject file) throws Exception {
        JSONArray items = file.getJSONArray("items");
        Set<String> cast = new HashSet<>();
        int other = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            if ("cast".equals(it.optString("kind"))) cast.add(it.optString("name"));
            else other++;
        }
        Log.i(Emu.TAG, what + ": cast " + cast + ", set things " + other);
        assertTrue(what + ": Topps went", cast.contains("Topps"));
        assertFalse(what + ": Pip, greyed, was left out", cast.contains("Pip"));
        assertEquals(what + ": the set, greyed, was left out", 0, other);
    }

    // ── the chips ──

    private static void assertTicked(String name, boolean in) {
        assertTicked(name, name, in);
    }

    /** A screen reader's view: the chip is a tick box named {@code name}, checked when it goes in. */
    private static void assertTicked(String what, String name, boolean in) {
        AccessibilityNodeInfo n = null;
        for (int i = 0; i < 8; i++) {                                         // (the node is read again after a tap)
            n = Emu.find("=" + name, 1500);
            if (n != null) n.refresh();
            if (n != null && n.isCheckable() && n.isChecked() == in) break;
            Emu.sleep(250);
        }
        assertTrue(what + " is a tick box to a screen reader", n != null && n.isCheckable());
        assertEquals(what + (in ? " goes in" : " is left out"), in, n.isChecked());
    }

    /** The chip lit: its name band on the screen is the app's ON cyan (left of the name), or zinc grey when left out. */
    private static void assertLit(String name, boolean in) throws Exception {
        View chip = chip(name);
        TextView band = band(chip);
        int[] at = new int[2];
        int[] wh = new int[2];
        Emu.ins().runOnMainSync(() -> {
            band.getLocationOnScreen(at);
            wh[0] = band.getWidth();
            wh[1] = band.getHeight();
        });
        Bitmap s = Emu.screen();
        int x = at[0] + Math.max(2, wh[0] / 18), y = at[1] + wh[1] / 2;
        int px = s.getPixel(Math.min(s.getWidth() - 1, x), Math.min(s.getHeight() - 1, y));
        s.recycle();
        int cyan = com.fadcam.ui.faditor.Studio.ARMED;
        boolean isCyan = near(px, cyan, 40);
        Log.i(Emu.TAG, "chip " + name + " band " + Integer.toHexString(px) + " (cyan " + isCyan + ")");
        assertEquals(name + (in ? " lit solid cyan (going in)" : " grey (left out)") + ": band pixel " + Integer.toHexString(px), in, isCyan);
        Drawable bg = band.getBackground();
        if (!in) assertTrue(name + " left out: a zinc grey band", bg instanceof ColorDrawable && grey(((ColorDrawable) bg).getColor()));
    }

    /** The chip's picture is there and is a real picture (many colours on the screen), not the plain well. */
    private static void assertPicture(String name, String fault) throws Exception {
        ImageView iv = null;
        Bitmap b = null;
        long t0 = System.currentTimeMillis();
        while (System.currentTimeMillis() - t0 < 20000) {                   // (pictures are drawn off the main thread: they arrive)
            if (!"none".equals(fault) && !fault.isEmpty()) plant(fault);
            View chip = chip(name);
            iv = chip == null ? null : pic(chip);
            b = iv == null ? null : bitmapOf(iv);
            if (b != null) break;
            Emu.sleep(500);
        }
        assertNotNull(name + "'s chip has a picture", b);
        assertTrue(name + "'s picture is not blank (" + distinct(b) + " colours)", distinct(b) > 8);
        int onScreen = distinct(screenRect(iv));
        for (int i = 0; i < 6 && onScreen <= 8; i++) { Emu.sleep(500); onScreen = distinct(screenRect(iv)); }   // (set, not drawn yet: a slow emulator)
        Log.i(Emu.TAG, "chip " + name + " picture " + b.getWidth() + "x" + b.getHeight() + ", " + onScreen + " colours on the screen");
        assertTrue(name + "'s picture shows on the screen (" + onScreen + " colours)", onScreen > 8);
    }

    private static String hover(View chip, boolean set) {
        CharSequence[] t = new CharSequence[1];
        Emu.ins().runOnMainSync(() -> t[0] = chip.getTooltipText());
        String s = String.valueOf(t[0]);
        return set && s.contains(":") ? s.substring(0, s.indexOf(':')) : s;   // (the set's hover goes on to say what the set is)
    }

    /** The planted faults: pictures blanked and taps killed ({@code chips}), or the taps alone ({@code deadtap}). */
    private static void plant(String fault) {
        Emu.ins().runOnMainSync(() -> {
            for (View chip : chips()) {
                if ("chips".equals(fault)) {
                    View p = chip.findViewWithTag("export-chip-pic");
                    if (p instanceof ImageView) ((ImageView) p).setImageDrawable(null);
                }
                if ("chips".equals(fault) || "deadtap".equals(fault)) chip.setOnClickListener(null);
            }
        });
    }

    private static View chip(String name) {
        View[] v = new View[1];
        Emu.ins().runOnMainSync(() -> {
            for (View c : chips()) if (name.contentEquals(String.valueOf(c.getContentDescription()))) v[0] = c;
        });
        return v[0];
    }

    private static TextView band(View chip) {
        return (TextView) chip.findViewWithTag("export-chip-band");
    }

    private static ImageView pic(View chip) {
        return (ImageView) chip.findViewWithTag("export-chip-pic");
    }

    private static Bitmap bitmapOf(ImageView iv) {
        Drawable[] d = new Drawable[1];
        Emu.ins().runOnMainSync(() -> d[0] = iv.getDrawable());
        return d[0] instanceof BitmapDrawable ? ((BitmapDrawable) d[0]).getBitmap() : null;
    }

    /** Every export chip in every window (the sheet is its own window); call on the main thread. */
    private static List<View> chips() {
        List<View> hits = new ArrayList<>();
        try {
            Class<?> g = Class.forName("android.view.WindowManagerGlobal");
            Object inst = g.getMethod("getInstance").invoke(null);
            Field f = g.getDeclaredField("mViews");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") List<View> roots = new ArrayList<>((List<View>) f.get(inst));
            for (View r : roots) if (r.isAttachedToWindow()) for (View v : all(r)) if ("export-chip".equals(v.getTag()) && v.isShown()) hits.add(v);
        } catch (Exception e) {
            throw new AssertionError("cannot list the windows", e);
        }
        return hits;
    }

    // ── pixels ──

    private static Bitmap screenRect(View v) {
        int[] at = new int[2];
        int[] wh = new int[2];
        Emu.ins().runOnMainSync(() -> {
            v.getLocationOnScreen(at);
            wh[0] = v.getWidth();
            wh[1] = v.getHeight();
        });
        Bitmap s = Emu.screen();
        int x = Math.max(0, at[0]), y = Math.max(0, at[1]);
        int w = Math.max(1, Math.min(wh[0], s.getWidth() - x)), h = Math.max(1, Math.min(wh[1], s.getHeight() - y));
        Bitmap r = Bitmap.createBitmap(s, x, y, w, h);
        if (r != s) s.recycle();
        return r;
    }

    private static int distinct(Bitmap b) {
        Set<Integer> seen = new HashSet<>();
        for (int y = 0; y < b.getHeight(); y += Math.max(1, b.getHeight() / 16))
            for (int x = 0; x < b.getWidth(); x += Math.max(1, b.getWidth() / 16)) seen.add(b.getPixel(x, y));
        return seen.size();
    }

    /** The most colour any sampled pixel carries (max - min of r, g, b): grey pictures stay low. */
    private static int colourfulness(Bitmap b) {
        int most = 0;
        for (int y = 0; y < b.getHeight(); y += Math.max(1, b.getHeight() / 16))
            for (int x = 0; x < b.getWidth(); x += Math.max(1, b.getWidth() / 16)) {
                int p = b.getPixel(x, y);
                int r = Color.red(p), g = Color.green(p), bl = Color.blue(p);
                most = Math.max(most, Math.max(r, Math.max(g, bl)) - Math.min(r, Math.min(g, bl)));
            }
        return most;
    }

    private static boolean near(int p, int q, int tol) {
        return Math.abs(Color.red(p) - Color.red(q)) <= tol && Math.abs(Color.green(p) - Color.green(q)) <= tol && Math.abs(Color.blue(p) - Color.blue(q)) <= tol;
    }

    private static boolean grey(int p) {
        int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 16;
    }

    // ── the room ──

    private static String castId(AvatarRoomActivity a, String name) throws Exception {
        Object r = field(a, "sceneRoom");
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object scene = r.getClass().getMethod("scene").invoke(r);
                @SuppressWarnings("unchecked") List<JSONObject> cast = (List<JSONObject>) scene.getClass().getMethod("cast").invoke(scene);
                for (JSONObject it : cast) if (name.equals(it.optString("name"))) v[0] = it.optString("id");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static Bitmap castPic(AvatarRoomActivity a, String id) throws Exception {
        Object r = field(a, "sceneRoom");
        Method m = r.getClass().getDeclaredMethod("castPic", String.class, Runnable.class);
        m.setAccessible(true);
        Bitmap[] v = new Bitmap[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = (Bitmap) m.invoke(r, id, null);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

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

    // ── helpers as the scene tests have them ──

    private static void clear(File dir, String ending) {
        File[] l = dir.listFiles();
        if (l != null) for (File f : l) if (f.isFile() && f.getName().endsWith(ending)) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    private static File waitFor(File dir, String ending, int seconds) {
        for (int i = 0; i < seconds * 2; i++) {
            File[] l = dir.listFiles();
            if (l != null) for (File f : l) if (f.getName().endsWith(ending) && f.length() > 100) return f;
            Emu.sleep(500);
        }
        return null;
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

    private static View byText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        return null;
    }

    private static View mustText(View root, String text) {
        View v = byText(root, text);
        for (int i = 0; i < 20 && v == null; i++) {
            Emu.sleep(500);
            v = byText(root, text);
        }
        assertNotNull("no tappable text \"" + text + "\"", v);
        return v;
    }

    private static boolean click(String text) {
        AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        List<AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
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
