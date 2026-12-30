package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.FirstRunDoor;
import cc.joycreator.avatar.ui.GuidedWalkView;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;
import com.fadcam.R;

/**
 * The device look at AVA-i, AVA-j and AVA-s (phone queue, 12-10): each new screen shown and photographed on a real phone, changing
 * nothing of the person's. Built-in Topps only (never saved: nothing on him is edited); the first-run door is shown directly (its
 * one-time flag is not touched); the walk-through is opened and stopped before any pick; the pose chips and the looks shelf are
 * looked at, not pressed. The one thing made is a scene named "TEST AVA-s chips" for the Export card, put in the folder's Trash at
 * the end. Pictures go to files/avatar-emu/ijsdevice/; PASS/FAIL lines to the AvatarEmu log; the phone queue pulls both.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarIjsDeviceLookTest {
    private static final String SCENE = "TEST AVA-s chips";
    private File out;
    private int fails;

    @Test
    public void lookAtTheDoorTheWalkThePoseChipsTheLooksAndTheExportChips() throws Exception {
        out = Emu.dir("ijsdevice");
        Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());    // (a phone has its folder already: this returns at once)
        check(com.fadcam.joyfolder.android.JoyFolderHome.isReachable(app), "the Joy Creator folder is there (the TEST scene is written and trashed in it)");
        boolean made = false;
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(new Intent(app, AvatarRoomActivity.class))) {
            AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(4000);
            View perform = byText(a.getWindow().getDecorView(), "Perform");
            if (perform != null) Emu.tap(perform);
            Emu.sleep(1500);

            // ── AVA-i: the door (shown directly), its little Topps, then the walk-through stopped before any pick ──
            final Object room = field(a, "firstRun");
            Emu.ins().runOnMainSync(() -> FirstRunDoor.show(a, (FirstRunDoor.Room) room));
            final View door = layer(a, FirstRunDoor.LAYER_TAG);
            check(door != null, "the first-run door shows");
            final View topps = door == null ? null : byDesc(door, a.getString(R.string.avatar_door_topps_hover, a.getString(R.string.avatar_topps)));
            check(until(() -> topps != null && picIn(topps), 30_000), "...Play with Topps shows a little Topps");
            Emu.sleep(800);
            shot("01-door");
            View walk = door == null ? null : byDesc(door, a.getString(R.string.avatar_door_walk_hover));
            check(walk != null, "...Joybot's walk-through line is there");
            if (walk != null) Emu.tap(walk);
            Emu.sleep(1500);
            final View walkLayer = layer(a, GuidedWalkView.LAYER_TAG);
            check(walkLayer != null, "the walk-through opens");
            check(until(() -> walkLayer != null && countPictures(walkLayer) >= 2, 30_000), "...its body cards show their pictures");
            Emu.sleep(600);
            shot("02-walk-bodies");
            View stop = walkLayer == null ? null : byText(walkLayer, a.getString(R.string.avatar_walk_stop));
            check(stop != null, "...Stop here is there");
            if (stop != null) Emu.tap(stop);
            Emu.sleep(1200);
            check(layer(a, GuidedWalkView.LAYER_TAG) == null, "...and Stop here closes it, nothing picked");

            // ── AVA-j: the pose chips under Record, the looks folded and open (looked at, nothing pressed) ──
            shot("03-pose-chips-and-looks-folded");
            View caret = byDesc(a.getWindow().getDecorView(), a.getString(R.string.avatar_kl_hover_open_looks));
            check(caret != null, "the stage's Looks caret is there");
            if (caret != null) {
                Emu.tap(caret);
                Emu.sleep(1200);
                shot("04-looks-open");
                View fold = byDesc(a.getWindow().getDecorView(), a.getString(R.string.avatar_kl_hover_close_looks));
                if (fold != null) Emu.tap(fold);
                Emu.sleep(800);
            }

            // ── AVA-s: a TEST scene, its Export card's picture chips ──
            final SceneRoom scenes = (SceneRoom) field(a, "sceneRoom");
            check(scenes != null, "the room has its scenes");
            if (scenes != null) {
                Emu.ins().runOnMainSync(() -> scenes.create("meadow", SCENE));
                Emu.sleep(4000);
                View exp = byDesc(a.getWindow().getDecorView(), "Export:");
                check(exp != null, "the scene's Export button");
                if (exp != null) {
                    Emu.tap(exp);
                    Emu.sleep(2000);
                    check(Emu.find("=Export this scene", 4000) != null, "the scene's Export card opens");
                    long t0 = System.currentTimeMillis();
                    boolean pics = false;
                    while (!pics && System.currentTimeMillis() - t0 < 20_000) {
                        pics = chipColours("Topps") >= 25 && chipColours("The set") >= 25;
                        if (!pics) Emu.sleep(500);
                    }
                    check(pics, "...Topps's and the set's chips show their pictures (" + (System.currentTimeMillis() - t0) / 100 / 10.0 + " s)");
                    Emu.sleep(600);
                    shot("05-export-chips-all-in");
                    Emu.tapText("=The set", 3000);
                    Emu.sleep(800);
                    shot("06-export-set-left-out");
                    Emu.shell("input keyevent 4");
                    Emu.sleep(1000);
                }
                made = true;
            }
        } finally {
            if (made) trashTestScenes();
        }
        Log.i(Emu.TAG, "ijs device look: " + fails + " failed");
        org.junit.Assert.assertEquals("checks failed (see the AvatarEmu log)", 0, fails);
    }

    /** Every scene named {@link #SCENE} into the folder's Trash, once the room's last save on leaving has written it. */
    private void trashTestScenes() throws Exception {
        Context app = Emu.ins().getTargetContext();
        java.util.List<String> paths = new java.util.ArrayList<>();
        for (int i = 0; i < 30 && paths.isEmpty(); i++) {
            if (i > 0) Emu.sleep(1000);
            for (SceneStore.Entry e : com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> SceneStore.list(app)).get())
                if (e.name.startsWith(SCENE)) paths.add(e.path);
        }
        Emu.sleep(2000);                                                     // (a save still landing on the same file)
        boolean all = !paths.isEmpty();
        for (String path : paths) all &= com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> SceneStore.delete(app, path)).get();
        boolean left = false;
        for (SceneStore.Entry e : com.fadcam.joyfolder.android.JoyFolderHome.io().submit(() -> SceneStore.list(app)).get()) if (e.name.startsWith(SCENE)) left = true;
        check(all && !left, "the TEST scene is put in the folder's Trash (" + paths + ")");
    }

    /** Distinct colours in the picture above a chip's name (the plain well has few). */
    private static int chipColours(String name) {
        android.view.accessibility.AccessibilityNodeInfo n = Emu.find("=" + name, 500);
        if (n == null) return 0;
        android.graphics.Rect r = new android.graphics.Rect();
        n.getBoundsInScreen(r);
        android.graphics.Bitmap sc = Emu.screen();
        boolean whole = r.height() > r.width() / 2;                               // (the chip itself is found, or only the name under its picture)
        int top = Math.max(0, whole ? r.top : r.top - r.width() * 3 / 4), end = whole ? r.bottom - r.height() / 3 : r.top, left = Math.max(0, r.left);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int y = top; y < end && y < sc.getHeight(); y += 2)
            for (int x = left; x < r.right && x < sc.getWidth(); x += 2) seen.add(sc.getPixel(x, y) & 0xF0F0F0);
        return seen.size();
    }

    // ── helpers ──

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
    }

    private void shot(String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); Log.i(Emu.TAG, "saved " + name + ".png"); } catch (Exception e) { Log.w(Emu.TAG, "no screenshot " + name, e); }
    }

    private static boolean until(BooleanSupplier ok, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            final boolean[] r = {false};
            Emu.ins().runOnMainSync(() -> r[0] = ok.getAsBoolean());
            if (r[0]) return true;
            Emu.sleep(250);
        }
        return false;
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static View layer(android.app.Activity a, String tag) {
        final View[] v = {null};
        Emu.ins().runOnMainSync(() -> {
            View content = a.findViewById(android.R.id.content);
            v[0] = content == null ? null : content.findViewWithTag(tag);
        });
        return v[0];
    }

    /** A picture with something drawn on it inside {@code v} (main thread). */
    private static boolean picIn(View v) {
        if (v instanceof ImageView && v.getWidth() > 0) {
            android.graphics.drawable.Drawable d = ((ImageView) v).getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
                if (b != null && FirstRunDoor.opaque(b) > b.getWidth() * b.getHeight() / 20) return true;
            }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (picIn(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    private static int countPictures(View v) {
        if (v instanceof ImageView) return picIn(v) ? 1 : 0;
        int n = 0;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += countPictures(((ViewGroup) v).getChildAt(i));
        return n;
    }

    private static View byDesc(View root, String desc) {
        final View[] hit = {null};
        Emu.ins().runOnMainSync(() -> hit[0] = findDesc(root, desc));
        return hit[0];
    }

    private static View findDesc(View v, String desc) {
        if (v == null) return null;
        CharSequence d = v.getContentDescription();
        if (d != null && d.toString().startsWith(desc) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View h = findDesc(((ViewGroup) v).getChildAt(i), desc);
            if (h != null) return h;
        }
        return null;
    }

    private static View byText(View root, String text) {
        final View[] hit = {null};
        Emu.ins().runOnMainSync(() -> hit[0] = findText(root, text));
        return hit[0];
    }

    private static View findText(View v, String text) {
        if (v == null) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View h = findText(((ViewGroup) v).getChildAt(i), text);
            if (h != null) return h;
        }
        return null;
    }
}
