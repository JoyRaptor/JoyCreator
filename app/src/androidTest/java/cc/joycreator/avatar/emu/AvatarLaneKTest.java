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
 * <li>13: picking an eye keeps both eyes lit with their rim.</li>
 * <li>24: the eye card's path reads Head &gt; Eyes &gt; the eye; Show the lids draws the invisible lids.</li>
 * </ul>
 * Pictures: pictures/lane-k/*.png, notes in lanek.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLaneKTest {
    /** Show the lids' hover words (avatar_hover_show_lids; as words, so the check also builds on the old code and fails there). */
    private static final String SHOW_LIDS_HOVER = "See the invisible lids as shapes, to check where they sit";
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
            java.util.List<String> drawn = new java.util.ArrayList<>();
            java.util.Set<?>[] lit = {null};
            android.graphics.Rect area = new android.graphics.Rect();
            String[] info = {null};
            ui(() -> {
                Object st = get("stage");
                ((android.view.View) st).getGlobalVisibleRect(area);
                Object look = null;
                try {
                    look = st.getClass().getMethod("look").invoke(st);
                } catch (Exception ignored) {
                }
                java.util.List<?> order = null;
                Object gs = get("glStage");
                try {
                    order = (java.util.List<?>) gs.getClass().getMethod("drawOrder").invoke(gs);
                    Field sp = gs.getClass().getDeclaredField("spot");
                    sp.setAccessible(true);
                    lit[0] = (java.util.Set<?>) sp.get(gs);
                } catch (Exception e) {
                    log.append("glStage: ").append(e).append('\n');
                }
                final java.util.List<?> ord = order;
                cc.joycreator.avatar.file.CharacterDoc ch = (cc.joycreator.avatar.file.CharacterDoc) get("character");
                if (ch != null) ch.walk((n, d, p) -> {
                    if ("pupil".equals(n.role) && ord != null && ord.contains(n.id)) drawn.add(n.id);
                });
                info[0] = "in hand " + get("inHand") + ", look " + look + ", pupils drawn " + drawn + ", lit " + lit[0] + ", stage " + area.toShortString();
            });
            log.append(info[0]).append('\n');
            boolean all = drawn.size() >= 2 && lit[0] != null && lit[0].containsAll(drawn);
            check("both eyes' drawings are in the Spotlight (every pupil drawn is lit)", all, "drawn " + drawn + ", lit " + lit[0]);
            shot("13-eyes-picked");
            Bitmap s = Emu.screen();
            if (s != null) {
                int lime = 0, x0 = s.getWidth(), x1 = 0, y0 = s.getHeight(), y1 = 0;
                for (int y = Math.max(0, area.top); y < Math.min(s.getHeight(), area.bottom); y++)
                    for (int x = Math.max(0, area.left); x < Math.min(s.getWidth(), area.right); x++) {
                        int c = s.getPixel(x, y), r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                        if (g > 150 && g > r + 25 && g > b + 50) {
                            lime++;
                            x0 = Math.min(x0, x);
                            x1 = Math.max(x1, x);
                            y0 = Math.min(y0, y);
                            y1 = Math.max(y1, y);
                        }
                    }
                log.append("lit lime pixels on the stage ").append(lime).append(" in x ").append(x0).append('-').append(x1).append(", y ").append(y0).append('-').append(y1).append('\n');
                if (lime > 0) {                                                  // a close-up of the eyes for the pair
                    int pad = Math.max(120, (x1 - x0));
                    int cx0 = Math.max(0, x0 - pad), cy0 = Math.max(0, y0 - pad), cx1 = Math.min(s.getWidth(), x1 + pad), cy1 = Math.min(s.getHeight(), y1 + pad);
                    Bitmap crop = Bitmap.createBitmap(s, cx0, cy0, cx1 - cx0, cy1 - cy0);
                    Emu.save(crop, new File(out, "13-eyes-close.png"));
                    crop.recycle();
                }
                s.recycle();
                check("the lit eyes show the pupil drawing's lime rim on the stage", lime >= 40, "lit lime " + lime);
            }
        } finally {
            close("lanek-eyes.txt");
        }
        assertTrue("lane K checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /**
     * 24: the eye card, reached as the auditor does (Set up, the head, its Eyes chip). (b) The path reads Head > Eyes > the eye: a
     * tab backs out to Eyes. (a) Show the lids sits beside Remove eyelids with the eye icon, and a tap draws the invisible lids on the
     * stage as their shapes (white lid art: the stage's bright white pixels grow), lit cyan; a second tap puts them away.
     */
    @Test
    public void eyeCardLids() throws Exception {
        open("eye card");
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
            Emu.sleep(3500);
            android.view.View[] tab = {null};
            ui(() -> tab[0] = byHover(room.getWindow().getDecorView(), room.getString(R.string.avatar_hover_path_back, "Eyes")));
            check("24b: the path has the Eyes step (a tab backs out to Eyes)", tab[0] != null, "no Eyes tab");
            shot("24-eye-card-path");
            android.view.View[] show = {null, null};
            ui(() -> {
                show[0] = byHover(room.getWindow().getDecorView(), SHOW_LIDS_HOVER);
                show[1] = byHover(room.getWindow().getDecorView(), "Take the made eyelids off again");
            });
            check("24a: Show the lids on the eye card", show[0] != null, "no chip");
            check("24a: beside Remove eyelids (the same row)", show[0] != null && show[1] != null && show[0].getParent() == show[1].getParent(), "not in Remove eyelids' row");
            if (show[0] != null) {
                ui(() -> show[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, show[0].getWidth(), show[0].getHeight()), true));
                Emu.sleep(1200);
                int before = whites();
                ui(() -> show[0].performClick());
                Emu.sleep(2500);
                int after = whites();
                android.view.View[] lit = {null};
                ui(() -> lit[0] = byHover(room.getWindow().getDecorView(), SHOW_LIDS_HOVER));
                log.append("stage white pixels: before ").append(before).append(", after ").append(after).append('\n');
                check("24a: Show the lids draws the lids on the stage", after > before + 200, "white " + before + " -> " + after);
                check("24a: the chip is lit while on", lit[0] != null && lit[0].isSelected(), "not lit");
                if (lit[0] != null) ui(() -> lit[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, lit[0].getWidth(), lit[0].getHeight()), true));
                Emu.sleep(800);
                shot("24-show-lids-on");
                if (lit[0] != null) ui(() -> lit[0].performClick());
                Emu.sleep(2500);
                int off = whites();
                log.append("stage white pixels after a second tap ").append(off).append('\n');
                check("24a: a second tap puts the lids away", off < after - 200, "white " + after + " -> " + off);
            }
        } finally {
            close("lanek-eyecard.txt");
        }
        assertTrue("lane K checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /** Bright white pixels on the stage (the top half of the screen, below the bar). */
    private int whites() {
        Bitmap s = Emu.screen();
        if (s == null) return -1;
        int n = 0;
        for (int y = s.getHeight() / 10; y < s.getHeight() / 2; y += 2)
            for (int x = 0; x < s.getWidth(); x += 2) {
                int c = s.getPixel(x, y);
                if (((c >> 16) & 255) > 235 && ((c >> 8) & 255) > 235 && (c & 255) > 235) n++;
            }
        s.recycle();
        return n;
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

    /** The rings the scene's GPU stage drew on its last frame (item 43 moved them there from the overlay); -1 when it keeps no such count. */
    private int ringsDrawn() {
        try {
            Object scenes = get("sceneRoom");
            Field t = scenes.getClass().getDeclaredField("gl");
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
