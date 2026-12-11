package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.BooleanSupplier;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.FirstRunRule;
import cc.joycreator.avatar.intake.AutoCutout;
import cc.joycreator.avatar.intake.SheetCutter;
import cc.joycreator.avatar.ui.FirstRunDoor;
import cc.joycreator.avatar.ui.SheetCutterView;

/**
 * W1-P051 "Cut out parts" in the REAL room by real taps, on a real picture: three of the app's own drawings (Topps, and Pip in two
 * poses, from the golden renders) laid apart on a plain white page, plus a 3 px speck of dust. (Joybot's sheet is white line art
 * for dark screens: on a white page there is nothing to find, run 48881563220.) The room's
 * Bring pictures card opens the Create new avatar doors; "Create new avatar: cut out parts" asks the system picker for a
 * picture, which this test answers with the page (an ActivityMonitor, so no other app is touched). Checked:
 * <ol>
 *   <li>the cutter opens as "Cut out parts", every find ticked and offered biggest first;</li>
 *   <li>the three biggest finds are the three drawings, one in each drawing's place; every find lies on a drawing and the speck is
 *   left out;</li>
 *   <li>each find's small picture carries a hover label; a tap on the last drops it (its tick off, Make counts one fewer);</li>
 *   <li>Make puts the kept ones in a new character as separate parts (Part 1..N), the dropped one not.</li>
 * </ol>
 * Pictures to files/avatar-emu/cutout/. {@code -e fault sheet} opens the older "a sheet of parts" door instead (nothing ticked,
 * no ranking): the cut-out checks must FAIL. {@code -e make false} (a real phone's queue entry) stops before Make, so no character
 * is added to the device's folder; the first-visit flag is put back as it was either way.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarCutoutTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;

    @Test
    public void cutOutPartsFromOnePicture() throws Exception {
        Context app = Emu.ins().getTargetContext();
        out = Emu.dir("cutout");
        boolean faultSheet = "sheet".equals(Emu.fault());
        log.append("cut out parts, fault=").append(Emu.fault()).append('\n');
        // ── the page: three real drawings apart on white, and a speck ──
        Bitmap topps = asset(Emu.ins().getContext(), "avatar-golden/topps-rest.png", 1f);
        Bitmap joy = asset(Emu.ins().getContext(), "avatar-golden/pip-turn.png", 0.8f);
        Bitmap pip = asset(Emu.ins().getContext(), "avatar-golden/pip-rest.png", 0.6f);
        Bitmap page = Bitmap.createBitmap(1600, 1000, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(page);
        g.drawColor(Color.WHITE);
        Rect[] at = {place(g, topps, 60, 220), place(g, joy, 720, 300), place(g, pip, 1180, 360)};
        String[] names = {"Topps", "Pip turning", "Pip"};
        Paint ink = new Paint();
        ink.setColor(Color.BLACK);
        g.drawRect(1500, 80, 1503, 83, ink);                                   // the speck
        File pic = new File(out, "page.png");
        Emu.save(page, pic);
        for (int i = 0; i < at.length; i++) log.append(names[i]).append(" drawn at ").append(at[i].toShortString()).append('\n');

        SharedPreferences prefs = app.getSharedPreferences(FirstRunRule.PREFS, Context.MODE_PRIVATE);
        final boolean shownBefore = prefs.getBoolean(FirstRunRule.SHOWN, false);
        final boolean makeIt = !"false".equals(Emu.arg("make", "true"));
        prefs.edit().putBoolean(FirstRunRule.SHOWN, false).commit();
        IntentFilter f = new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);
        f.addCategory(Intent.CATEGORY_OPENABLE);
        f.addDataType("image/*");
        Instrumentation.ActivityMonitor picker = Emu.ins().addMonitor(f,
                new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(Uri.fromFile(pic))), true);
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(new Intent(app, AvatarRoomActivity.class))) {
            AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
            if (until(() -> FirstRunDoor.showing(a), 10_000)) {
                Emu.sleep(900);
                Emu.tapText(a.getString(R.string.avatar_door_pictures_hover), 8000);  // Bring pictures or a PSD
            } else {                                                                  // not a first visit: the Menu's own doors sheet
                java.lang.reflect.Method m = cc.joycreator.avatar.ui.RoomMenu.class.getDeclaredMethod("createSheet", Context.class, cc.joycreator.avatar.ui.RoomMenu.Host.class);
                m.setAccessible(true);
                Emu.ins().runOnMainSync(() -> {
                    try { m.invoke(null, a, a); } catch (Exception e) { throw new RuntimeException(e); }
                });
                log.append("(no first-visit card: the doors sheet opened as the Menu opens it)\n");
            }
            Emu.sleep(900);
            String door = a.getString(faultSheet ? R.string.avatar_new_sheet : R.string.avatar_new_cutout);
            Emu.clickText(door, 8000);
            boolean asked = untilBg(() -> picker.getHits() > 0, 8000);
            check(asked, "the door asks the system picker for one picture (" + picker.getHits() + ")");
            final SheetCutterView[] cv = {null};
            boolean opened = until(() -> (cv[0] = find(a.getWindow().getDecorView(), SheetCutterView.class)) != null, 20_000);
            Emu.sleep(1500);
            shot("01-cutter");
            check(opened, "the picture is read and the cutter opens over the room");
            if (!opened) throw new Stop();
            View title = byText(cv[0], a.getString(R.string.avatar_cutout_title));
            check(title != null, "...titled \"Cut out parts\"");
            // Clear of the status bar and the gesture bar (12-11 Fold: on Android 15+ the cutter drew its title under the clock)
            android.view.WindowInsets wi = a.getWindow().getDecorView().getRootWindowInsets();
            if (title != null && wi != null) {
                int[] tAt = new int[2];
                title.getLocationOnScreen(tAt);
                int topBar = wi.getSystemWindowInsetTop(), screenH = a.getWindow().getDecorView().getHeight(), bottomBar = wi.getSystemWindowInsetBottom();
                View cancel = byText(cv[0], a.getString(R.string.avatar_wizard_cancel));
                int[] bt = new int[2];
                if (cancel != null) cancel.getLocationOnScreen(bt);
                int cancelBottom = cancel == null ? -1 : bt[1] + cancel.getHeight();
                check(tAt[1] >= topBar && cancel != null && cancelBottom <= screenH - bottomBar,
                        "...clear of the status bar and the gesture bar (title top " + tAt[1] + ", bar " + topBar + "; Cancel bottom " + cancelBottom
                                + ", screen " + screenH + " less " + bottomBar + ", Android " + android.os.Build.VERSION.SDK_INT + ")");
            }

            AutoCutout.Ticks ticks = (AutoCutout.Ticks) field(cv[0], "ticks");
            SheetCutter.Sheet sheet = (SheetCutter.Sheet) field(cv[0], "sheet");
            final int k = sheet == null ? 1 : sheet.f;                   // a find's box is in the cutter's working grid: k page pixels a cell
            log.append("working grid: ").append(k).append(" page px a cell\n");
            check(ticks != null, "...in cut-out mode (every find offered with a tick)");
            if (ticks == null) throw new Stop();
            List<SheetCutter.Comp> offered = ticks.offered;
            StringBuilder fl = new StringBuilder();
            for (SheetCutter.Comp c : offered) fl.append(" ").append(box(c, k).toShortString()).append(" n=").append(c.n);
            log.append("offered:").append(fl).append('\n');
            check(ticks.count() == offered.size(), "...all " + offered.size() + " ticked to begin with");
            boolean sorted = true;
            for (int i = 1; i < offered.size(); i++) if (offered.get(i).n > offered.get(i - 1).n) sorted = false;
            check(sorted, "...biggest first");
            check(offered.size() >= 3, "...at least the three drawings found (" + offered.size() + ")");
            boolean[] took = new boolean[3];
            boolean three = offered.size() >= 3;
            for (int i = 0; i < 3 && i < offered.size(); i++) {
                int w = which(box(offered.get(i), k), at);
                if (w < 0 || took[w]) three = false; else took[w] = true;
            }
            check(three, "the three biggest finds are the three drawings, one in each drawing's place");
            boolean onDrawings = true, speck = false;
            for (SheetCutter.Comp c : offered) {
                Rect b = box(c, k);
                if (which(b, at) < 0) onDrawings = false;
                if (b.left <= 1503 && b.right >= 1500 && b.top <= 83 && b.bottom >= 80) speck = true;
            }
            check(onDrawings, "...every find lies on a drawing");
            check(!speck, "...the speck of dust is left out");
            // each find's cut holds its drawing whole: the biggest find's box is the drawing's own box (to 3 px)
            SheetCutter.Comp big = offered.isEmpty() ? null : offered.get(0);
            Rect bigBox = big == null ? null : box(big, k);
            Rect inked = big == null ? null : inked(page, at[Math.max(0, which(bigBox, at))]);
            int tol = k + 1;
            check(big != null && inked != null && Math.abs(bigBox.left - inked.left) <= tol && Math.abs(bigBox.top - inked.top) <= tol
                            && Math.abs(bigBox.right - inked.right) <= tol && Math.abs(bigBox.bottom - inked.bottom) <= tol,
                    "...the biggest find is cut to its drawing's own edges (find " + (bigBox == null ? "?" : bigBox.toShortString())
                            + ", drawing " + (inked == null ? "?" : inked.toShortString()) + ", to " + tol + " px)");

            LinearLayout tools = (LinearLayout) field(cv[0], "tools");
            check(tools.getChildCount() == offered.size(), "a small picture for each find (" + tools.getChildCount() + ")");
            boolean hover = true;
            for (int i = 0; i < tools.getChildCount(); i++) {
                CharSequence tip = android.os.Build.VERSION.SDK_INT >= 26 ? tools.getChildAt(i).getTooltipText() : "x";
                if (tip == null || tip.length() == 0) hover = false;
            }
            check(hover, "...each with a hover label");
            int keep = offered.size() - 1;
            View last = tools.getChildAt(tools.getChildCount() - 1);
            Emu.tap(last);
            boolean dropped = until(() -> ticks.count() == keep, 4000);
            Emu.sleep(600);
            shot("02-dropped-one");
            check(dropped, "a tap on the last find drops it (" + ticks.count() + " of " + offered.size() + " kept)");
            String makeN = a.getString(R.string.avatar_cutter_make_n, keep);
            View make = byText(cv[0], makeN);
            check(make != null, "...Make counts one fewer (\"" + makeN + "\")");
            if (make == null) throw new Stop();
            if (!makeIt) {
                log.append("(make=false: stopped before Make, nothing added to this device's folder)\n");
                Emu.shell("input keyevent 4");
                throw new Done();
            }
            Emu.tap(make);
            boolean made = until(() -> find(a.getWindow().getDecorView(), SheetCutterView.class) == null, 10_000)
                    && untilBg(() -> parts(a) == keep, 15_000);
            Emu.sleep(1500);
            shot("03-new-character");
            check(made, "Make puts the kept finds in a new character as " + keep + " separate parts (found " + parts(a) + ")");
        } catch (Done done) {
            // (the phone's run ends here on purpose)
        } catch (Stop stop) {
            log.append("(stopped: a step the rest needs failed)\n");
        } finally {
            Emu.ins().removeMonitor(picker);
            prefs.edit().putBoolean(FirstRunRule.SHOWN, shownBefore).commit();
            Log.i(Emu.TAG, "cut out parts\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "log.txt"))) {
                w.write(log.toString());
            } catch (Exception ignored) {
            }
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    /** A failed step the rest of the run cannot go on without: the checks so far stand, the run ends FAILED. */
    private static final class Stop extends RuntimeException {
    }

    /** The run asked to stop before Make ({@code -e make false}): not a failure. */
    private static final class Done extends RuntimeException {
    }

    // ── the page ──

    private static Bitmap asset(Context c, String path, float scale) throws Exception {
        try (InputStream in = c.getAssets().open(path)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            if (scale == 1f) return b;
            return Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * scale), Math.round(b.getHeight() * scale), true);
        }
    }

    private static Rect place(Canvas g, Bitmap b, int x, int y) {
        g.drawBitmap(b, x, y, null);
        return new Rect(x, y, x + b.getWidth(), y + b.getHeight());
    }

    /** A find's box in page pixels (its cells are k page pixels each; right/bottom inclusive). */
    private static Rect box(SheetCutter.Comp c, int k) {
        return new Rect(c.x0 * k, c.y0 * k, c.x1 * k + k - 1, c.y1 * k + k - 1);
    }

    /** The drawing a find sits on (its box inside that drawing's place, give or take one cell's rounding), or -1. */
    private static int which(Rect b, Rect[] at) {
        for (int i = 0; i < at.length; i++) if (b.left >= at[i].left - 3 && b.right <= at[i].right + 3 && b.top >= at[i].top - 3 && b.bottom <= at[i].bottom + 3) return i;
        return -1;
    }

    /** The box of the non-white pixels inside {@code r} of the page (inclusive right/bottom, as the cutter's boxes). */
    private static Rect inked(Bitmap page, Rect r) {
        int l = Integer.MAX_VALUE, t = Integer.MAX_VALUE, rr = -1, bb = -1;
        for (int y = r.top; y < r.bottom; y++) for (int x = r.left; x < r.right; x++) {
            int p = page.getPixel(x, y);
            if (Color.red(p) < 235 || Color.green(p) < 235 || Color.blue(p) < 235) {
                l = Math.min(l, x); t = Math.min(t, y); rr = Math.max(rr, x); bb = Math.max(bb, y);
            }
        }
        return rr < 0 ? null : new Rect(l, t, rr, bb);
    }

    /** How many pieces the room's character holds, when it is the new one Make built (named as a new character); else -1. */
    private static int parts(AvatarRoomActivity a) {
        try {
            CharacterDoc d = (CharacterDoc) field(a, "character");
            if (d == null || !a.getString(R.string.avatar_untitled).equals(d.name)) return -1;
            return d.json.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids").length();
        } catch (Exception e) {
            return -1;
        }
    }

    // ── checks ──

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        log.append(line).append('\n');
        Log.i(Emu.TAG, line);
    }

    private void shot(String name) {
        try {
            Emu.save(Emu.screen(), new File(out, name + ".png"));
        } catch (Exception e) {
            Log.w(Emu.TAG, "no screenshot " + name, e);
        }
    }

    private static boolean until(BooleanSupplier ok, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            final boolean[] r = {false};
            Emu.ins().runOnMainSync(() -> r[0] = ok.getAsBoolean());
            if (r[0]) return true;
            Emu.sleep(200);
        }
        return false;
    }

    /** As {@link #until}, off the main thread (for what does not touch views). */
    private static boolean untilBg(BooleanSupplier ok, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (ok.getAsBoolean()) return true;
            Emu.sleep(200);
        }
        return false;
    }

    private static <T extends View> T find(View root, Class<T> type) {
        if (type.isInstance(root) && root.isShown()) return type.cast(root);
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            T hit = find(((ViewGroup) root).getChildAt(i), type);
            if (hit != null) return hit;
        }
        return null;
    }

    private static View byText(View root, String text) {
        if (root == null) return null;
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText()) && root.isShown()) return root;
        if (root instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
            View hit = byText(((ViewGroup) root).getChildAt(i), text);
            if (hit != null) return hit;
        }
        return null;
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
