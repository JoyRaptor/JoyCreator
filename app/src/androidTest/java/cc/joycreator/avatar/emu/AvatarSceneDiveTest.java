package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.MapHeader;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;

/**
 * AVA-e, the pilot's scene.diveIn: "Meadow > Topps > Head". In a TEST scene with built-in Topps, two real taps on Topps on Set up
 * work on him alone (the scene's stage and cards go, the room's own stage and Set up card come, the path is the scene's tab with the
 * chair, then Topps where you are); Arrange stays with him; a change made to him (a rename) comes back into the scene through a real
 * tap on the scene's tab (the scene's card shows, the item takes the new name, and as a changed built-in he is yours: the item follows
 * his uid); two taps again and a real tap on Perform: Perform is always the whole scene, with him in hand.
 *
 * <p>Safe on a phone with real work: it opens built-in Topps first, so only a TEST scene and a TEST character are made; both go to
 * the folder's Trash at the end. Pictures: files/avatar-emu/scene-dive/*.png. Compiles on the room before AVA-e (the new calls go
 * through reflection) so that it can fail there first.</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneDiveTest {
    static final String SCENE = "TEST AVA-e dive";
    static final String RENAMED = "TEST AVA-e Topps";
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private boolean finished;
    private AvatarRoomActivity room;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    @Test
    public void twoTapsWorkOnACharacterAloneAndTheChairTabBringsTheSceneBack() throws Exception {
        File out = Emu.dir("scene-dive");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        String[] uid = {null};
        boolean made = false;
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            MapHeader head = (MapHeader) field(room, "headMap");
            Emu.ins().runOnMainSync(() -> {                                     // (a fresh install's first-run door lies over the panel: closed as its X does)
                View door = room.getWindow().getDecorView().findViewWithTag(cc.joycreator.avatar.ui.FirstRunDoor.LAYER_TAG);
                if (door != null) try {
                    Method m = cc.joycreator.avatar.ui.FirstRunDoor.class.getDeclaredMethod("close", View.class);
                    m.setAccessible(true);
                    m.invoke(null, door);
                    log.append("(the first-run door was showing: closed)\n");
                } catch (Exception e) {
                    log.append("(first-run door not closed: ").append(e).append(")\n");
                }
            });
            Emu.sleep(800);
            Emu.ins().runOnMainSync(() -> room.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS));   // built-in Topps walks in: nothing of yours is touched
            Emu.sleep(2500);
            Emu.ins().runOnMainSync(() -> {
                scenes.create("meadow", SCENE);
                call("selectStage", 0);                                           // the scene's Set up
            });
            made = true;
            Emu.sleep(4000);
            String[] topps = {null};
            Emu.ins().runOnMainSync(() -> topps[0] = scenes.hand());
            check(topps[0] != null, "the TEST scene has Topps in it (" + topps[0] + ")");
            if (topps[0] == null) return;

            // 1: two real taps on Topps on the scene's Set up: he is worked on alone
            float[] at = onStage(scenes, topps[0]);
            check(at != null, "Topps stands on the scene's stage (" + (at == null ? "no box" : (int) at[0] + "," + (int) at[1]) + ")");
            if (at == null) return;
            twoTaps(at[0], at[1]);
            Emu.sleep(2000);
            shot(out, "1-topps-alone-setup");
            Object[] s1 = new Object[6];
            Emu.ins().runOnMainSync(() -> {
                s1[0] = reflect(scenes, "dive");
                s1[1] = scenes.isOpen();
                s1[2] = scenes.stageView().getVisibility() == View.VISIBLE;
                s1[3] = find(head, "Back to the whole scene") != null;
                s1[4] = find(head, "Topps: where you are") != null;
                s1[5] = intField(room, "stageIndex");
            });
            check(topps[0].equals(s1[0]), "two taps on Topps: he is worked on alone (dive " + s1[0] + ")");
            check(Boolean.FALSE.equals(s1[1]) && Boolean.FALSE.equals(s1[2]), "the scene's own stage and cards go away");
            check(Boolean.TRUE.equals(s1[3]), "the path's first tab is the scene's, with the way back to the whole scene");
            check(Boolean.TRUE.equals(s1[4]), "Topps's own tab follows it, where you are");
            check(Integer.valueOf(0).equals(s1[5]), "still Set up (" + s1[5] + ")");

            // 2: Arrange stays with him
            Emu.tap(stageTab(1));
            Emu.sleep(1500);
            shot(out, "2-topps-alone-arrange");
            Object[] s2 = new Object[2];
            Emu.ins().runOnMainSync(() -> {
                s2[0] = reflect(scenes, "dive");
                s2[1] = intField(room, "stageIndex");
            });
            check(topps[0].equals(s2[0]) && Integer.valueOf(1).equals(s2[1]), "Arrange: still Topps alone (dive " + s2[0] + ", stage " + s2[1] + ")");

            // 3: a change to him alone (a rename, one step), then a real tap on the scene's tab: it comes back into the scene
            boolean[] renamed = {false};
            Emu.ins().runOnMainSync(() -> {
                try {
                    cc.joycreator.avatar.ui.RoomEdit ed = (cc.joycreator.avatar.ui.RoomEdit) field(room, "edit");
                    renamed[0] = ed.apply("Rename the character", d -> {
                        d.json.put("name", RENAMED);
                        JSONObject r = d.json.optJSONObject("root");
                        if (r != null) r.put("name", RENAMED);
                    });
                } catch (Exception e) {
                    log.append("rename: ").append(e).append('\n');
                }
            });
            Emu.sleep(2500);                                                     // (the autosave keeps him as yours)
            check(renamed[0], "Topps renamed while alone (one step)");
            View back = onMain(() -> find(head, "Back to the whole scene"));
            check(back != null, "the scene's tab is there to tap");
            if (back == null) return;
            Emu.ins().runOnMainSync(() -> {                                     // (the path row ends where you are: a finger scrolls it back to the scene's tab)
                for (android.view.ViewParent p = back.getParent(); p != null; p = p.getParent())
                    if (p instanceof android.widget.HorizontalScrollView) {
                        ((android.widget.HorizontalScrollView) p).scrollTo(0, 0);
                        break;
                    }
            });
            Emu.sleep(600);
            Emu.tap(back);
            Emu.sleep(2500);
            shot(out, "3-back-in-the-scene");
            Object[] s3 = new Object[7];
            Emu.ins().runOnMainSync(() -> {
                s3[0] = reflect(scenes, "dive");
                s3[1] = scenes.isOpen();
                s3[2] = scenes.stageView().getVisibility() == View.VISIBLE;
                JSONObject it = scenes.scene() == null ? null : scenes.scene().item(topps[0]);
                s3[3] = it == null ? null : it.optString("name");
                s3[4] = it == null ? null : it.optString("uid", "");
                s3[5] = it != null && it.has("stock");
                s3[6] = intField(room, "stageIndex");
                uid[0] = (String) s3[4];
            });
            check(s3[0] == null, "the tap on the scene's tab ends the dive (" + s3[0] + ")");
            check(Boolean.TRUE.equals(s3[1]) && Boolean.TRUE.equals(s3[2]), "...the whole scene is in hand again, its stage shown (" + s3[1] + ", " + s3[2] + ")");
            check(RENAMED.equals(s3[3]), "the change came back into the scene (its Topps is now '" + s3[3] + "')");
            check(s3[4] != null && !((String) s3[4]).isEmpty() && Boolean.FALSE.equals(s3[5]), "a changed built-in is yours: the scene follows his uid (" + s3[4] + ", stock " + s3[5] + ")");
            check(Integer.valueOf(1).equals(s3[6]), "back on the stage you were on (Arrange: " + s3[6] + ")");
            boolean[] drawn = {false};
            Emu.ins().runOnMainSync(() -> {
                try {
                    @SuppressWarnings("unchecked") Map<String, CharacterDoc> docs = (Map<String, CharacterDoc>) field(scenes, "docs");
                    CharacterDoc d = docs.get(topps[0]);
                    drawn[0] = d != null && RENAMED.equals(d.name);
                } catch (Exception e) {
                    log.append("docs: ").append(e).append('\n');
                }
            });
            check(drawn[0], "the scene draws the changed copy");

            // 4: two taps again, then a real tap on Perform: Perform is always the whole scene, with him in hand
            float[] at2 = onStage(scenes, topps[0]);
            if (at2 != null) twoTaps(at2[0], at2[1]);
            Emu.sleep(2000);
            Object d4 = onMain(() -> reflect(scenes, "dive"));
            check(topps[0].equals(d4), "two taps on Arrange: alone again (" + d4 + ")");
            Emu.tap(stageTab(3));
            Emu.sleep(2500);
            shot(out, "4-perform-whole-scene");
            Object[] s4 = new Object[3];
            Emu.ins().runOnMainSync(() -> {
                s4[0] = reflect(scenes, "dive");
                s4[1] = scenes.isOpen();
                s4[2] = scenes.hand();
            });
            check(s4[0] == null && Boolean.TRUE.equals(s4[1]), "Perform: the whole scene (dive " + s4[0] + ")");
            check(topps[0].equals(s4[2]), "...with Topps in hand (" + s4[2] + ")");
            finished = true;
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            Emu.sleep(3000);
            if (made) trashTestWork(uid[0]);
            if (!finished) check(false, "the test ran to its end (it stopped at the first FAIL above)");
            Log.i(Emu.TAG, "scene dive:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "dive.txt"))) {
                w.write(log.toString());
            }
            org.junit.Assert.assertEquals("scene dive (see the AvatarEmu log):\n" + log, 0, fails);
        }
    }

    /** The TEST scene and the TEST character (a changed built-in saved as yours) into the folder's Trash. */
    private void trashTestWork(String uid) throws Exception {
        Context app = Emu.ins().getTargetContext();
        java.util.concurrent.ExecutorService io = com.fadcam.joyfolder.android.JoyFolderHome.io();
        java.util.List<String> scenesFound = new java.util.ArrayList<>();
        for (int i = 0; i < 20 && scenesFound.isEmpty(); i++) {
            if (i > 0) Emu.sleep(1000);
            for (SceneStore.Entry e : io.submit(() -> SceneStore.list(app)).get()) if (e.name.startsWith(SCENE)) scenesFound.add(e.path);
        }
        boolean all = !scenesFound.isEmpty();
        for (String p : scenesFound) all &= io.submit(() -> SceneStore.delete(app, p)).get();
        boolean left = false;
        for (SceneStore.Entry e : io.submit(() -> SceneStore.list(app)).get()) if (e.name.startsWith(SCENE)) left = true;
        check(all && !left, "the TEST scene is put in the folder's Trash (" + scenesFound + ")");
        if (uid == null || uid.isEmpty()) return;
        int[] gone = {0};
        boolean[] leftCh = {false};
        io.submit(() -> {
            for (cc.joycreator.avatar.file.CharacterStore.Entry e : cc.joycreator.avatar.file.CharacterStore.list(app)) {
                CharacterDoc d = cc.joycreator.avatar.file.CharacterStore.read(app, e.path);
                if (d != null && uid.equals(d.json.optString("uid")) && d.name.startsWith("TEST ")) {
                    if (cc.joycreator.avatar.file.CharacterStore.remove(app, e.path)) gone[0]++;
                    else leftCh[0] = true;
                }
            }
            return null;
        }).get();
        check(gone[0] >= 1 && !leftCh[0], "the TEST character (Topps changed alone, saved as yours) is put in the folder's Trash (" + gone[0] + ")");
    }

    // ── helpers ──
    /** Where a cast member stands on the screen: the middle of its box on the scene's stage. */
    private static float[] onStage(SceneRoom scenes, String id) {
        return onMain(() -> {
            try {
                @SuppressWarnings("unchecked") Map<String, double[]> boxes = (Map<String, double[]>) field(scenes, "boxes");
                Object touch = field(scenes, "touch");
                double[] v = (double[]) field(touch, "v");
                double[] b = boxes.get(id);
                if (b == null || v == null) return null;
                int[] loc = new int[2];
                ((View) touch).getLocationOnScreen(loc);
                double cx = (b[0] + b[2]) / 2, cy = b[1] + (b[3] - b[1]) * 0.45;
                return new float[]{(float) (loc[0] + cx * v[0] + v[1]), (float) (loc[1] + cy * v[0] + v[2])};
            } catch (Exception e) {
                return null;
            }
        });
    }

    /** Two real taps through the input system, as a finger makes them: 50 ms down each, 120 ms apart (not waiting on each other). */
    private static void twoTaps(float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        long[][] at = {{t, t}, {t, t + 50}, {t + 170, t + 170}, {t + 170, t + 220}};
        int[] act = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP};
        for (int i = 0; i < 4; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(at[i][0], at[i][1], act[i], x, y, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            Emu.ins().getUiAutomation().injectInputEvent(e, i == 3);
            e.recycle();
        }
    }

    private View stageTab(int i) {
        return onMain(() -> {
            try {
                return ((View[]) field(room, "stageTabs"))[i];
            } catch (Exception e) {
                return null;
            }
        });
    }

    private interface Get<T> {
        T get();
    }

    private static <T> T onMain(Get<T> g) {
        Object[] r = {null};
        Emu.ins().runOnMainSync(() -> r[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) r[0];
        return t;
    }

    /** A no-argument method by name (null when the room has none: the room before AVA-e). */
    private static Object reflect(Object o, String method) {
        try {
            Method m = o.getClass().getMethod(method);
            return m.invoke(o);
        } catch (Exception e) {
            return null;
        }
    }

    private static Object intField(Object o, String name) {
        try {
            return field(o, name);
        } catch (Exception e) {
            return null;
        }
    }

    private static View find(View v, String description) {
        CharSequence d = v.getContentDescription();
        if (v.isShown() && d != null && d.toString().startsWith(description)) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), description);
                if (f != null) return f;
            }
        return null;
    }

    private static void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private void call(String method, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
