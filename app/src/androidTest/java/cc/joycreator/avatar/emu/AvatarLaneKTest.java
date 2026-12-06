package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;

import static org.junit.Assert.assertTrue;

/**
 * The auditor's send-backs for lane K (12-06), checklist items 12, 13 and 24:
 * <ul>
 * <li>12: in a scene, Motion and Perform draw the pilot's quiet rings on the hands and feet of the one in hand (the scene's own
 * overlay; the single character's stages stay away, item 5).</li>
 * </ul>
 * Pictures: pictures/lane-k/*.png, notes in lanek.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLaneKTest {
    private final StringBuilder log = new StringBuilder();
    private final List<String> failed = new ArrayList<>();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void ringsInAScene() throws Exception {
        open("rings");
        try {
            ui(() -> call("openMenu"));
            Emu.sleep(2000);
            Emu.clickText(room.getString(R.string.avatar_new_scene_card), 5000);
            Emu.sleep(1500);
            Emu.clickText("=meadow", 5000);
            Emu.sleep(5000);
            boolean[] open = {false};
            ui(() -> open[0] = (Boolean) invoke(get("sceneRoom"), "isOpen"));
            check("a scene is open", open[0], "no scene");
            for (int st : new int[]{3, 2}) {
                final int s = st;
                ui(() -> call("selectStage", s));
                Emu.sleep(3000);
                int[] n = {-1};
                boolean[] away = {false};
                ui(() -> {
                    n[0] = ringsDrawn();
                    away[0] = ((android.view.View) get("glStage")).getVisibility() != android.view.View.VISIBLE
                            && ((android.view.View) get("stage")).getVisibility() != android.view.View.VISIBLE;
                });
                String where = st == 3 ? "Perform" : "Motion";
                log.append(where).append(": rings drawn ").append(n[0]).append('\n');
                check(where + " in a scene: rings on the hands and feet of the one in hand", n[0] >= 2, "rings drawn " + n[0]);
                check(where + " in a scene: the single character's stages stay away (item 5)", away[0], "glStage or stage VISIBLE");
                shot("12-scene-" + where.toLowerCase(java.util.Locale.ROOT));
            }
        } finally {
            close("lanek-rings.txt");
        }
        assertTrue("lane K checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /** The rings the scene's overlay drew on its last frame; -1 when the overlay keeps no such count (old code). */
    private int ringsDrawn() {
        try {
            Object scenes = get("sceneRoom");
            Field t = scenes.getClass().getDeclaredField("touch");
            t.setAccessible(true);
            Object touch = t.get(scenes);
            Field n = touch.getClass().getDeclaredField("ringsDrawn");
            n.setAccessible(true);
            return n.getInt(touch);
        } catch (Exception e) {
            log.append("no ring count: ").append(e).append('\n');
            return -1;
        }
    }

    // ── the room ──

    private void open(String sub) throws Exception {
        out = Emu.dir("lane-k");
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
        log.append("== ").append(sub).append('\n');
    }

    private void close(String notes) throws Exception {
        Log.i(Emu.TAG, "lane K:\n" + log);
        try (java.io.FileWriter w = new java.io.FileWriter(new File(out, notes))) {
            w.write(log.toString());
        }
        if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        Emu.sleep(1500);
    }

    private void check(String what, boolean ok, String detail) {
        log.append(ok ? "ok   " : "FAIL ").append(what).append(ok ? "" : " (" + detail + ")").append('\n');
        if (!ok) failed.add(what);
    }

    private void shot(String name) throws Exception {
        for (String w : new String[]{"Wait", "Close app"}) {                       // an emulator "isn't responding" box over the room
            try {
                if (Emu.find(w, 300) != null) {
                    Emu.clickText(w, 1000);
                    Emu.sleep(800);
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        Bitmap s = Emu.screen();
        log.append(name).append(s == null ? " (no picture)" : "").append('\n');
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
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
            java.lang.reflect.Method m = o.getClass().getMethod(method);
            return m.invoke(o);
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
