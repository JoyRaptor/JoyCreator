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

    /**
     * 13: Set up, the head, its Eyes chip (the auditor's way in): with Spotlight on, both eyes stay lit (the pilot lights the whole
     * feature) and show the pupil drawing's own lime rim; the rest of the stage steps back. Read from the screen: lit lime pixels in two
     * clusters side by side (one per eye). A dimmed eye's rim is at most ~90 green, so it does not count.
     */
    @Test
    public void bothEyesLit() throws Exception {
        open("eyes");
        try {
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            String head = idOf("head");
            if (head != null) ui(() -> call("openPart", head));
            Emu.sleep(2000);
            android.view.View[] chip = {null};
            ui(() -> chip[0] = byHover(room.getWindow().getDecorView(), room.getString(R.string.avatar_hover_open_feature, "Eyes")));
            check("the head card's Eyes chip", chip[0] != null, "none");
            if (chip[0] != null) ui(() -> chip[0].performClick());
            Emu.sleep(3500);                                                     // (the stage glides in on the eyes)
            String[] info = {null};
            ui(() -> {
                Object st = get("stage");
                Object look = null;
                try {
                    look = st.getClass().getMethod("look").invoke(st);
                } catch (Exception ignored) {
                }
                StringBuilder b = new StringBuilder("in hand ").append(get("inHand")).append(", look ").append(look).append(", pupils drawn:");
                java.util.List<?> order = null;
                try {
                    Object gs = get("glStage");
                    order = (java.util.List<?>) gs.getClass().getMethod("drawOrder").invoke(gs);
                } catch (Exception ignored) {
                }
                final java.util.List<?> ord = order;
                cc.joycreator.avatar.file.CharacterDoc ch = (cc.joycreator.avatar.file.CharacterDoc) get("character");
                if (ch != null) ch.walk((n, d, p) -> {
                    if ("pupil".equals(n.role) && ord != null && ord.contains(n.id)) b.append(' ').append(n.id);
                });
                info[0] = b.toString();
            });
            log.append(info[0]).append('\n');
            shot("13-eyes-picked");
            Bitmap s = Emu.screen();
            if (s != null) {
                int w = s.getWidth(), h = s.getHeight();
                int[] cols = new int[w];
                int lit = 0, x0 = w, x1 = 0, y0 = h, y1 = 0;
                for (int y = h / 10; y < h * 55 / 100; y++)
                    for (int x = 0; x < w; x++) {
                        int c = s.getPixel(x, y), r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                        if (g > 150 && g > r + 25 && g > b + 50) {
                            cols[x]++;
                            lit++;
                            x0 = Math.min(x0, x);
                            x1 = Math.max(x1, x);
                            y0 = Math.min(y0, y);
                            y1 = Math.max(y1, y);
                        }
                    }
                int clusters = 0, run = 0, gap = 0;
                int minGap = Math.max(8, w / 60);
                for (int x = 0; x < w; x++) {
                    if (cols[x] > 0) {
                        if (run == 0) clusters++;
                        run += cols[x];
                        gap = 0;
                    } else if (run > 0 && ++gap >= minGap) run = 0;
                }
                log.append("lit lime pixels ").append(lit).append(" in x ").append(x0).append('-').append(x1).append(", y ").append(y0).append('-').append(y1)
                        .append(", clusters ").append(clusters).append('\n');
                if (lit > 0) {                                                   // a close-up of the eyes for the pair
                    int pad = Math.max(40, (x1 - x0) / 2);
                    int cx0 = Math.max(0, x0 - pad), cy0 = Math.max(0, y0 - pad), cx1 = Math.min(w, x1 + pad), cy1 = Math.min(h, y1 + pad);
                    Bitmap crop = Bitmap.createBitmap(s, cx0, cy0, cx1 - cx0, cy1 - cy0);
                    Emu.save(crop, new File(out, "13-eyes-close.png"));
                    crop.recycle();
                }
                s.recycle();
                check("both eyes lit with their rim (two clusters of lit lime)", clusters >= 2 && lit >= 40, "lit " + lit + ", clusters " + clusters);
            }
        } finally {
            close("lanek-eyes.txt");
        }
        assertTrue("lane K checks failed: " + failed + "\n" + log, failed.isEmpty());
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
