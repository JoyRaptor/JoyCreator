package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Checklist item 43 (lane O, 12-06): a room where nothing but the character moves draws its window (the views) close to never; only
 * the GPU stage draws the character. Lane N found the Note 9 slipping into a one-frame-behind state (~22 ms a frame, 98% janky)
 * because the room's views were redrawn on every vsync even with Pause on, so a missed frame never caught up.
 *
 * <p>Each case counts the room window's own draws ({@link ViewTreeObserver.OnDrawListener} on its decor view) over 3 s, and names
 * the views that asked for each draw (dirty leaves, and views asking for a layout), so a failure says who. Cases:
 * <ul>
 *   <li>Perform, the character alone, Never still on (the default): the character sways on the GPU stage only.</li>
 *   <li>Pause on (Freeze this pose: the room goes to Set up, the pose held).</li>
 *   <li>A scene (New scene, Meadow), Perform: the one in hand sways on the scene's GPU stage only.</li>
 * </ul>
 * Pass: fewer than {@link #MAX_DRAWS} window draws in 3 s each (today's room: about 180, one per vsync).</p>
 */
@RunWith(AndroidJUnit4.class)
public class AvatarStillFramesTest {
    /** Window draws allowed in a 3 s still window (a caret, a toast's end or one late settle; never one a frame). */
    static final int MAX_DRAWS = 10;
    private final StringBuilder log = new StringBuilder();
    private final List<String> failed = new ArrayList<>();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void aStillRoomDrawsNoViews() throws Exception {
        open();
        try {
            ui(() -> call("selectStage", 3));
            Emu.sleep(5000);                                                    // (the view settles; the hint pill and chips paint)
            count("Perform, alone, Never still on");
            rings("Perform, alone", "glStage", "43-perform-alone");
            ui(() -> call("toggleHold"));                                        // Pause: frozen, then Set up (as the pilot)
            Emu.sleep(5000);                                                    // (the toast comes and goes in its own window)
            boolean[] held = {false};
            ui(() -> held[0] = get("heldPose") != null);
            check("Pause is on (a held pose)", held[0], "no held pose");
            count("Pause on (Set up, held)");
            ui(() -> call("toggleHold"));
            ui(() -> call("selectStage", 3));
            Emu.sleep(2000);
            ui(() -> call("openMenu"));
            Emu.sleep(2000);
            Emu.clickText(room.getString(R.string.avatar_new_scene_card), 5000);
            Emu.sleep(1500);
            Emu.clickText("=meadow", 5000);
            Emu.sleep(5000);
            boolean[] open = {false};
            ui(() -> open[0] = (Boolean) invoke(get("sceneRoom"), "isOpen"));
            check("a scene is open", open[0], "no scene");
            ui(() -> call("selectStage", 3));
            Emu.sleep(5000);
            count("a scene, Perform");
            rings("a scene, Perform", "sceneRoom.gl", "43-scene-perform");
        } finally {
            close();
        }
        assertTrue("item 43 still-room checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /** Counts the room window's draws over 3 s and who asked for them; logs gfxinfo's total beside it. */
    private void count(String what) {
        final int[] draws = {0};
        final Map<String, Integer> who = new TreeMap<>();
        final View[] decor = {null};
        final ViewTreeObserver.OnDrawListener onDraw = () -> draws[0]++;
        final ViewTreeObserver.OnPreDrawListener onPre = () -> {
            if (decor[0] != null) dirtyLeaves(decor[0], who);
            return true;
        };
        String pkg = room.getPackageName();
        ui(() -> {
            decor[0] = room.getWindow().getDecorView();
            decor[0].getViewTreeObserver().addOnDrawListener(onDraw);
            decor[0].getViewTreeObserver().addOnPreDrawListener(onPre);
        });
        Emu.shell("dumpsys gfxinfo " + pkg + " reset");
        Emu.sleep(3000);
        String g = Emu.shell("dumpsys gfxinfo " + pkg);
        ui(() -> {
            decor[0].getViewTreeObserver().removeOnDrawListener(onDraw);
            decor[0].getViewTreeObserver().removeOnPreDrawListener(onPre);
        });
        StringBuilder names = new StringBuilder();
        for (Map.Entry<String, Integer> e : who.entrySet()) names.append("\n      ").append(e.getValue()).append("x ").append(e.getKey());
        String line = String.format(Locale.US, "%s: %d window draws in 3 s (gfxinfo: %s); asked by:%s", what, draws[0], frames(g), names);
        log.append(line).append('\n');
        Log.i(Emu.TAG, "STILL " + line);
        check(what + ": fewer than " + MAX_DRAWS + " window draws in 3 s", draws[0] < MAX_DRAWS, draws[0] + " draws");
    }

    /** The quiet rings on hands and feet are still drawn (now by the GPU stage), and a picture for the item 12 pair. */
    private void rings(String what, String where, String picture) throws Exception {
        int[] n = {-1};
        ui(() -> {
            try {
                Object o = where.startsWith("sceneRoom.") ? field(get("sceneRoom"), "gl") : get(where);
                n[0] = (int) field(o, "ringsDrawn");
            } catch (Exception e) {
                log.append("no ring count on ").append(where).append(": ").append(e).append('\n');
            }
        });
        log.append(what).append(": rings drawn ").append(n[0]).append('\n');
        StringBuilder st = new StringBuilder();
        ui(() -> {                                                        // what places the character: the signals' root, the views, a ring
            try {
                Object sig = get("lastSignals");
                if (sig instanceof java.util.Map) for (String k : new String[]{"rootX", "rootY", "rootS", "turnX", "sway"})
                    st.append(k).append('=').append(((java.util.Map<?, ?>) sig).get(k)).append(' ');
                Object sv = get("stage");
                for (String m : new String[]{"viewScale", "viewX", "viewY"}) st.append(m).append('=').append(sv.getClass().getMethod(m).invoke(sv)).append(' ');
                Object gs = get("glStage");
                for (String f : new String[]{"viewS", "viewX", "viewY", "live"}) st.append("gl.").append(f).append('=').append(field(gs, f)).append(' ');
                java.util.List<?> rl = (java.util.List<?>) field(gs, "lastRings");
                if (rl != null && !rl.isEmpty()) st.append("ring0=").append(java.util.Arrays.toString((float[]) rl.get(0)));
            } catch (Exception e) {
                st.append("(could not read: ").append(e).append(')');
            }
        });
        log.append(what).append(": ").append(st).append('\n');
        check(what + ": rings on the hands and feet (at least 2)", n[0] >= 2, "rings drawn " + n[0]);
        int[] r = new int[4];
        boolean alone = !where.startsWith("sceneRoom.");
        if (alone) ui(() -> {
            View gl = (View) get(where);
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = at[0];
            r[1] = at[1];
            r[2] = at[0] + gl.getWidth();
            r[3] = at[1] + gl.getHeight();
        });
        android.graphics.Bitmap b = Emu.screen();
        if (b != null) {
            if (alone) {                                                  // the character itself is on the stage (colour: the ground is grey)
                int colour = 0;
                for (int y = Math.max(0, r[1] + (r[3] - r[1]) / 4); y <Math.min(b.getHeight(), r[3]); y += 2)
                    for (int x = Math.max(0, r[0]); x < Math.min(b.getWidth(), r[2]); x += 2) {
                        int c = b.getPixel(x, y), cr = (c >> 16) & 255, cg = (c >> 8) & 255, cb = c & 255;
                        if (Math.max(cr, Math.max(cg, cb)) - Math.min(cr, Math.min(cg, cb)) > 60) colour++;
                    }
                log.append(what).append(": coloured pixels on the stage ").append(colour).append('\n');
                check(what + ": the character is drawn on the stage", colour > 500, "coloured pixels " + colour);
            }
            Emu.save(b, new File(out, picture + ".png"));
            b.recycle();
        }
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

    /** The dirty views with no dirty child (the ones that invalidated), and views asking for a layout, counted by name. */
    private static void dirtyLeaves(View v, Map<String, Integer> who) {
        if (v.getVisibility() != View.VISIBLE) return;
        boolean kidDirty = false;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View k = g.getChildAt(i);
                if (k.isDirty() || k.isLayoutRequested()) kidDirty = true;
                dirtyLeaves(k, who);
            }
        }
        if (kidDirty) return;
        if (v.isDirty()) who.merge("draw " + name(v), 1, Integer::sum);
        if (v.isLayoutRequested()) who.merge("layout " + name(v), 1, Integer::sum);
    }

    private static String name(View v) {
        Class<?> c = v.getClass();
        String n = c.getName();
        n = n.substring(n.lastIndexOf('.') + 1);
        CharSequence d = v.getContentDescription();
        String t = v instanceof android.widget.TextView ? String.valueOf(((android.widget.TextView) v).getText()) : null;
        String say = d != null ? d.toString() : t;
        if (say != null && say.length() > 40) say = say.substring(0, 40);
        return n + (say == null || say.isEmpty() ? "" : " \"" + say + "\"");
    }

    /** gfxinfo's frame count and janky line, joined. */
    private static String frames(String dump) {
        StringBuilder b = new StringBuilder();
        for (String l : dump.split("\n")) {
            String t = l.trim();
            if (t.startsWith("Total frames rendered") || t.startsWith("Janky frames:")) {
                if (b.length() > 0) b.append("; ");
                b.append(t);
            }
            if (t.startsWith("Janky frames:")) break;
        }
        return b.toString();
    }

    // ── the room ──

    private void open() throws Exception {
        out = Emu.dir("still-frames");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (scenes are kept in the Joy folder)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(4000);
        room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        Emu.sleep(6000);
    }

    private void close() throws Exception {
        Log.i(Emu.TAG, "still frames:\n" + log);
        try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "still-frames.txt"))) {
            w.write(log.toString());
        }
        if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        Emu.sleep(1500);
    }

    private void check(String what, boolean ok, String detail) {
        log.append(ok ? "ok   " : "FAIL ").append(what).append(ok ? "" : " (" + detail + ")").append('\n');
        if (!ok) failed.add(what);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private void call(String method, Object... args) {
        try {
            for (java.lang.reflect.Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            log.append("no method ").append(method).append('\n');
        } catch (Exception e) {
            log.append(method).append(" threw ").append(e.getCause() != null ? e.getCause() : e).append('\n');
        }
    }

    private static Object invoke(Object o, String method) {
        try {
            return o.getClass().getMethod(method).invoke(o);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Object get(String name) {
        try {
            Field f = room.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(room);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
