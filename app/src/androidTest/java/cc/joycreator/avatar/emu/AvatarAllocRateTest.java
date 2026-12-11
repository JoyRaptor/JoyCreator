package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;

import android.os.Debug;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.perform.Walker;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * AVA-z probe: how fast the room allocates (the whole app, ART's own count) in each state, and with each of its two drawing
 * stages paused in turn, so the garbage the scene walk test showed (~23 MB a collection) is pinned on what makes it. Not
 * pass/fail: it prints one line a state ("ALLOC ...") that a change is judged by. Scene named "TEST AVA-z ..." (emulator only).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarAllocRateTest {
    private final StringBuilder log = new StringBuilder("alloc rate\n");

    @Test
    public void whereTheRoomsGarbageComesFrom() throws Exception {
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            decor = root;
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the room is up", chair);
            Emu.ins().runOnMainSync(() -> a[0].openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS));
            Emu.sleep(3000);
            tapText(root, "Perform");
            Emu.sleep(3000);
            rate("character room, Perform, still");

            Walker w = (Walker) field(a[0], "walker");
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            Emu.ins().runOnMainSync(() -> room.create("meadow", "TEST AVA-z " + System.currentTimeMillis() % 100000));
            Emu.sleep(3000);
            tapText(root, "Perform");
            Emu.sleep(3000);
            rate("scene (Topps walked in), Perform, still");
            walking(w, true);
            rate("scene, walking");
            View sceneGl = (View) field(room, "gl"), roomGl = (View) field(a[0], "glStage");
            pause(sceneGl, true);
            rate("scene, walking, the scene's stage paused");
            pause(sceneGl, false);
            pause(roomGl, true);
            rate("scene, walking, the room's stage paused");
            pause(sceneGl, true);
            rate("scene, walking, both stages paused");
            pause(sceneGl, false);
            pause(roomGl, false);
            walking(w, false);
            rate("scene, still again");
        } finally {
            Log.i(Emu.TAG, log.toString());
        }
    }

    private Thread walker;

    /** Keeps the walker going: pushed right, then left, every two seconds (the joystick does the same to its target). */
    private void walking(Walker w, boolean on) {
        if (!on) {
            if (walker != null) walker.interrupt();
            walker = null;
            return;
        }
        walker = new Thread(() -> {
            double to = 1e6;
            while (!Thread.currentThread().isInterrupted()) {
                final double t = to;
                Emu.ins().runOnMainSync(() -> {
                    w.grab(0, 0);
                    w.tx = t;
                });
                to = -to;
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        walker.start();
        Emu.sleep(1500);
    }

    private static void pause(View v, boolean pause) {
        if (!(v instanceof android.opengl.GLSurfaceView)) return;
        Emu.ins().runOnMainSync(() -> {
            if (pause) ((android.opengl.GLSurfaceView) v).onPause();
            else ((android.opengl.GLSurfaceView) v).onResume();
        });
        Emu.sleep(1000);
    }

    private View decor;

    /**
     * MB a second allocated and collections a second, over five seconds; and how often the room's own window (not the GL stages,
     * which draw on their own threads) is drawn again, with the views that asked for it most (a window drawn every frame keeps the
     * main thread busy: the Walk test's hang, 12-11).
     */
    private void rate(String what) {
        final java.util.Map<String, Integer> dirty = new java.util.HashMap<>();
        final int[] frames = new int[1];
        final android.view.ViewTreeObserver.OnPreDrawListener pre = () -> {
            frames[0]++;
            for (View v : all(decor)) {
                if (!v.isDirty() || v instanceof android.view.ViewGroup && ((android.view.ViewGroup) v).getChildCount() > 0) continue;
                CharSequence d = v.getContentDescription();
                String k = v.getClass().getSimpleName() + (d != null ? " \"" + d.toString().substring(0, Math.min(24, d.length())) + "\""
                        : v instanceof android.widget.TextView ? " '" + ((android.widget.TextView) v).getText().toString().substring(0,
                        Math.min(24, ((android.widget.TextView) v).getText().length())) + "'" : "");
                dirty.merge(k, 1, Integer::sum);
            }
            return true;
        };
        if (decor != null) Emu.ins().runOnMainSync(() -> decor.getViewTreeObserver().addOnPreDrawListener(pre));
        long b0 = stat("art.gc.bytes-allocated"), g0 = stat("art.gc.gc-count"), t0 = System.nanoTime();
        Emu.sleep(5000);
        long b1 = stat("art.gc.bytes-allocated"), g1 = stat("art.gc.gc-count");
        double s = (System.nanoTime() - t0) / 1e9;
        if (decor != null) Emu.ins().runOnMainSync(() -> decor.getViewTreeObserver().removeOnPreDrawListener(pre));
        StringBuilder top = new StringBuilder();
        dirty.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(5)
                .forEach(e -> top.append(e.getKey()).append(" x").append(e.getValue()).append("; "));
        String line = String.format(Locale.ROOT, "ALLOC %-48s %7.1f MB/s, %4.1f collections/s, window %4.1f draws/s", what,
                (b1 - b0) / s / 1e6, (g1 - g0) / s, frames[0] / s);
        Log.i(Emu.TAG, line);
        Log.i(Emu.TAG, "DIRTY " + what + ": " + top);
        log.append(line).append('\n').append("  dirty: ").append(top).append('\n');
    }

    private static long stat(String k) {
        try {
            return Long.parseLong(Debug.getRuntimeStat(k));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static void tapText(View root, String text) {
        for (View v : all(root)) {
            if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) {
                Emu.tap(v);
                return;
            }
        }
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) l.addAll(all(g.getChildAt(i)));
        }
        return l;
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
