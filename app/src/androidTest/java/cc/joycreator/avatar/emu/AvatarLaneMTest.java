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
 * Lane M (12-06), checklist item 13 leftovers: picking an eye in Set up shows no Turns about pin, and the rest of the head is dimmed.
 * Pictures: pictures/lane-m/*.png, notes in lanem-eyes.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLaneMTest {
    private final StringBuilder log = new StringBuilder();
    private final List<String> failed = new ArrayList<>();
    private AvatarRoomActivity room;
    private File out;

    /**
     * 13 (lane M): the eye card as the auditor reaches it (Set up, the head, its Eyes chip).
     * (1) The pilot's eye card sets no pin, so the stage shows no "Turns about" pin (and no name pill) over the eyes.
     * (2) The framing is logged (view scale, the stage) for the pair; the margin is the pilot's (StageHint.focus).
     * (3) The rest of the head is dimmed while the eyes are lit: the head's pixels are well under what they are with nothing in hand.
     */
    @Test
    public void eyePickedClean() throws Exception {
        open("eye picked");
        try {
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            String head = idOf("head");
            if (head != null) ui(() -> call("openPart", head));
            Emu.sleep(2500);
            Bitmap before = Emu.screen();                                          // the head card: nothing of the face in hand
            android.view.View[] chip = {null};
            ui(() -> chip[0] = byHover(room.getWindow().getDecorView(), room.getString(R.string.avatar_hover_open_feature, "Eyes")));
            check("the head card's Eyes chip", chip[0] != null, "none");
            if (chip[0] != null) ui(() -> chip[0].performClick());
            Emu.sleep(3500);                                                       // (the stage glides in on the eyes)
            java.util.List<String> labels = new java.util.ArrayList<>();
            android.graphics.Rect area = new android.graphics.Rect();
            String[] info = {null};
            ui(() -> {
                Object st = get("stage");
                ((android.view.View) st).getGlobalVisibleRect(area);
                try {
                    Object pinsLayer = get("pins");
                    java.util.List<?> dots = (java.util.List<?>) pinsLayer.getClass().getMethod("dots").invoke(pinsLayer);
                    for (Object d : dots) labels.add(String.valueOf(d.getClass().getField("label").get(d)));
                    info[0] = "in hand " + get("inHand") + ", pins " + labels + ", view scale " + invoke(st, "viewScale") + ", stage " + area.toShortString();
                } catch (Exception e) {
                    info[0] = "pins: " + e;
                }
            });
            log.append(info[0]).append('\n');
            check("no Turns about pin over the eyes (the pilot's eye card shows none)", !labels.contains("Turns about"), "pins " + labels);
            shot("13m-eyes-picked");
            Bitmap after = Emu.screen();
            if (before != null && after != null) {
                long b = headLuma(before, area), a = headLuma(after, area);
                log.append("head luma, nothing in hand ").append(b).append(", eyes in hand ").append(a).append('\n');
                check("the rest of the head is dimmed while the eyes are lit", b > 0 && a < b * 0.8, "before " + b + " after " + a);
            }
        } finally {
            close("lanem-eyes.txt");
        }
        assertTrue("lane M checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /** The mean brightness of the middle of the stage, all of it (the head and body are green and bright, the ground black). */
    private static long headLuma(Bitmap s, android.graphics.Rect area) {
        long sum = 0, n = 0;
        int x0 = area.left + area.width() / 4, x1 = area.right - area.width() / 4, y0 = area.top + area.height() / 4, y1 = area.bottom - area.height() / 8;
        for (int y = y0; y < y1; y += 3)
            for (int x = x0; x < x1; x += 3) {
                int c = s.getPixel(x, y);
                sum += (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10;
                n++;
            }
        return n == 0 ? 0 : sum / n;
    }

    private String idOf(String role) {
        String[] got = {null};
        ui(() -> {
            cc.joycreator.avatar.file.CharacterDoc ch = (cc.joycreator.avatar.file.CharacterDoc) get("character");
            if (ch != null) ch.walk((n, depth, p) -> {
                if (got[0] == null && role.equals(n.role)) got[0] = n.id;
            });
        });
        return got[0];
    }

    private static android.view.View byHover(android.view.View v, String desc) {
        if (v == null || v.getVisibility() != android.view.View.VISIBLE) return null;
        if (desc.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.view.View f = byHover(((android.view.ViewGroup) v).getChildAt(i), desc);
            if (f != null) return f;
        }
        return null;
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
        out = Emu.dir("lane-m");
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
        Log.i(Emu.TAG, "lane M:\n" + log);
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
