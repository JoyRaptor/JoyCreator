package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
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
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * Walking in a scene (slice 3): Topps stands in a Meadow scene and is the one in hand in Perform. The walker must have the scene's
 * limits (a third of the stage's width past either side, in the drawing's own units), must be given the scene's own anchors and
 * tips (the scene draws through its own stage, not the room's), and must walk when pushed far to the right: it ends at the limit, no
 * further. {@code -e fault halfstage} expects a limit worked out on half the stage: the test then fails.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneWalkTest {

    @Test
    public void aCharacterWalksAcrossTheSceneAndNoFurtherThanItsLimit() throws Exception {
        File out = Emu.dir("scene-walk");
        StringBuilder log = new StringBuilder("scene walk\n");
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            try {
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the director's chair button", chair);
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            Emu.tap(chair);
            Emu.sleep(600);
            Emu.tap(mustText(root, "Scene"));
            Emu.sleep(600);
            Emu.tap(mustText(root, "Character"));
            Emu.sleep(1000);
            Emu.tap(must(root, "Make a new scene on a set"));
            Emu.sleep(900);
            assertTrue("Meadow", click("Meadow"));
            Emu.sleep(2500);
            Emu.tap(mustText(root, "Arrange"));
            Emu.sleep(1000);
            Emu.tap(mustText(root, "+ Character"));
            Emu.sleep(1500);
            boolean ok = false;
            for (int k = 0; k < 15 && !ok; k++) {
                ok = click("Topps");
                if (!ok) Emu.sleep(1000);
            }
            assertTrue("Topps added", ok);
            Emu.sleep(3000);
            Emu.tap(mustText(root, "Perform"));
            Emu.sleep(2500);
            shot(out, "1-perform");

            Walker w = (Walker) field(a[0], "walker");
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            assertNotNull("the room's walker", w);
            double[] reach = null;
            for (int i = 0; i < 20 && reach == null; i++) {
                reach = room.handReach();
                if (reach == null) Emu.sleep(500);
            }
            assertNotNull("the one in hand has a reach on the scene's stage", reach);
            Object gl = field(a[0], "sceneRoom") == null ? null : field(field(a[0], "sceneRoom"), "gl");
            java.util.Map<String, double[]> bx = gl == null ? null : boxesOf(gl);
            StringBuilder bs = new StringBuilder();
            if (bx != null) for (java.util.Map.Entry<String, double[]> e : bx.entrySet()) bs.append(e.getKey()).append('=').append(java.util.Arrays.toString(e.getValue())).append(' ');
            log.append("boxes ").append(bs).append(" walker x=").append(w.x).append(" tx=").append(w.tx).append(" lim=").append(java.util.Arrays.toString(w.lim)).append('\n');
            assertTrue("it can go both ways (" + reach[0] + " .. " + reach[1] + ")", reach[0] < 0 && reach[1] > 0);
            log.append("reach ").append(reach[0]).append(" .. ").append(reach[1]).append('\n');
            Emu.sleep(500);
            assertNotNull("the scene gives the walker where its limbs grow from", room.handAnchors());
            assertTrue("the scene gives the walker where its hands are", room.handTips() != null);

            // push the body far to the right (the joystick does the same to the walker's target)
            Emu.ins().runOnMainSync(() -> {
                w.grab(0, 0);
                w.tx = 1e6;
            });
            Emu.sleep(4000);
            double[] now = new double[3];
            Emu.ins().runOnMainSync(() -> {
                now[0] = w.tx;
                now[1] = w.x;
                now[2] = w.lim == null ? Double.NaN : w.lim[1];
            });
            log.append("tx ").append(now[0]).append(" x ").append(now[1]).append(" limit ").append(now[2]).append('\n');
            Emu.ins().runOnMainSync(w::release);                 // (the finger lifts, as it does at the end of every push)
            shot(out, "2-walked-right");
            // (-e fault halfstage plants a limit worked out on half the stage: the held push then is not where the test expects)
            double expect = "halfstage".equals(Emu.fault()) ? reach[1] / 2 : reach[1];
            assertEquals("the push is held at the scene's limit, no further", expect, now[0], 1e-6);
            assertTrue("it walked (x moved toward the limit: " + now[1] + ")", now[1] > 10);
            assertTrue("it has not gone past the limit", now[1] <= reach[1] + 1e-6);
            } finally {
                // (12-11 hang: closing waited 15 min on the main thread, itself waiting on its window's swap, which the x86 emulator's
                // software GL pipe never finished while both stages drew: the stacks showed RenderThread inside eglSwapBuffers ->
                // rcCreateSyncKHR. The stages are paused, as the room pauses them on leaving, before the activity is closed.)
                Log.i(Emu.TAG, log.toString());
                // (from this thread: GLSurfaceView.onPause only tells its GL thread, and the main thread may be the one that is stuck)
                try { ((android.opengl.GLSurfaceView) field(a[0], "glStage")).onPause(); } catch (Exception ignored) { }
                try { ((android.opengl.GLSurfaceView) field(field(a[0], "sceneRoom"), "gl")).onPause(); } catch (Exception ignored) { }
                Emu.sleep(500);
                // (it still hung once in a full run with both stages paused, the main thread drawing: how often the window draws now,
                // and which views ask for it, so the next hang names its cause)
                final java.util.Map<String, Integer> dirty = new java.util.HashMap<>();
                final int[] frames = {0};
                final View decor = a[0].getWindow().getDecorView();
                final android.view.ViewTreeObserver.OnPreDrawListener pre = () -> {
                    frames[0]++;
                    java.util.ArrayDeque<View> q = new java.util.ArrayDeque<>();
                    q.add(decor);
                    while (!q.isEmpty()) {
                        View v = q.poll();
                        if (v instanceof android.view.ViewGroup && ((android.view.ViewGroup) v).getChildCount() > 0) {
                            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) q.add(((android.view.ViewGroup) v).getChildAt(i));
                        } else if (v.isDirty()) dirty.merge(v.getClass().getSimpleName() + (v.getContentDescription() != null ? " \"" + v.getContentDescription() + "\"" : ""), 1, Integer::sum);
                    }
                    return true;
                };
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> decor.getViewTreeObserver().addOnPreDrawListener(pre));
                Emu.sleep(2000);
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> decor.getViewTreeObserver().removeOnPreDrawListener(pre));
                Log.i(Emu.TAG, "WALK before close: window " + frames[0] / 2f + " draws/s, dirty " + dirty);
            }
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "scene-walk.txt"))) { f.write(log.toString().getBytes("UTF-8")); } catch (java.io.IOException ignored) { }
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, double[]> boxesOf(Object gl) throws Exception {
        java.lang.reflect.Method m = gl.getClass().getDeclaredMethod("boxes");
        m.setAccessible(true);
        return (java.util.Map<String, double[]>) m.invoke(gl);
    }

    private static void shot(File out, String name) {
        Bitmap b = Emu.screen();
        if (b != null) {
            try { Emu.save(b, new File(out, name + ".png")); } catch (java.io.IOException e) { Log.w(Emu.TAG, "picture not saved", e); }
            b.recycle();
        }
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

    private static View must(View root, String desc) {
        View v = byDesc(root, desc);
        assertNotNull(desc, v);
        return v;
    }

    private static View mustText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        assertNotNull(text, null);
        return null;
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        android.view.accessibility.AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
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
