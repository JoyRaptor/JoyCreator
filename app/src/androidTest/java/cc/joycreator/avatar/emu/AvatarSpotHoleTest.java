package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * AVA-q1: the Spotlight is the pilot's (al-app.js outline 'spot'): black at 58% over the stage with a HOLE the shape of the part
 * in hand, so what is under it keeps its light. Topps's left arm in hand on Set up (an eye would light only its dark pupil: invisible lids are mask-only, not drawn, in the pilot too), photographed in the Spotlight and in Corners
 * (no veil, the same framing); per pixel, of the pixels lit in Corners, how many keep their light in the Spotlight (the hole) and
 * how many are dimmed (the veil). A guard, not a fail-first proof: for opaque art the old drawing (the part drawn again over the
 * veil) gave the same pixels (12-11, the eye: none of the 67229 lit pixels kept, both ways); the hole differs only at soft edges and where something
 * sits in front of the part.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSpotHoleTest {
    private AvatarRoomActivity room;

    @Test
    public void theSpotlightIsAHoleInTheVeil() throws Exception {
        File out = Emu.dir("spot-hole");
        Emu.watchMainThread();
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);   // (never closed: close() waits for an idle screen the room may not give)
        try {
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(4000);
            Emu.closeFirstRunDoor(room);
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            String part = idOfRole("armL");
            assertTrue("Topps has a left arm", part != null);
            ui(() -> { if (!part.equals(get("inHand"))) room.inHand(part); });
            Emu.sleep(2500);
            Object stage = get("stage");
            int look = (Integer) stage.getClass().getMethod("look").invoke(stage);
            assertTrue("the room opens in the Spotlight (look 0), not " + look, look == 0);
            Bitmap spot = Emu.screen();
            Emu.save(spot, new File(out, "arm-spotlight.png"));
            for (int i = 0; i < 3; i++) ui(() -> invoke(stage, "cycleLook"));       // Spotlight -> dashes -> glow -> corners
            ui(() -> call("followPick"));
            Emu.sleep(2500);                                                         // (the corners' flash fades in half a second)
            Bitmap plain = Emu.screen();
            Emu.save(plain, new File(out, "arm-corners.png"));
            ui(() -> { for (int i = 0; i < 2; i++) invoke(stage, "cycleLook"); });   // back to the Spotlight
            int[] r = stageRect();
            int[] pill = screenRect((View) get("hintPill")), tools = screenRect((View) ((View) get("lookTool")).getParent());
            int lit = 0, kept = 0, dimmed = 0;
            for (int y = r[1]; y < r[3]; y += 2)
                for (int x = r[0]; x < r[2]; x += 2) {
                    if (inside(pill, x, y) || inside(tools, x, y)) continue;      // (the pill and the round buttons sit over the stage, unveiled in both)
                    int b = sum(plain.getPixel(x, y));
                    if (b < 150) continue;                                            // (dark in Corners: says nothing)
                    lit++;
                    float k = sum(spot.getPixel(x, y)) / (float) b;
                    if (k > 0.85f) kept++;
                    else if (k < 0.6f) dimmed++;
                }
            String line = String.format(Locale.US, "lit in Corners %d; in the Spotlight kept %d, dimmed %d", lit, kept, dimmed);
            Log.i(Emu.TAG, "SPOTHOLE " + line);
            assertTrue("the stage is lit: " + line, lit > 5000);
            assertTrue("the Spotlight veils the rest of the stage: " + line, dimmed > lit / 2);
            assertTrue("a hole in the veil the arm's shape keeps it lit, as the pilot's: " + line, kept > 300);
        } finally {
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    private static boolean inside(int[] r, int x, int y) {
        return r != null && x >= r[0] && x < r[2] && y >= r[1] && y < r[3];
    }

    private int[] screenRect(View v) {
        if (v == null) return null;
        int[] r = new int[4];
        ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            r[0] = at[0];
            r[1] = at[1];
            r[2] = at[0] + v.getWidth();
            r[3] = at[1] + v.getHeight();
        });
        return v.isShown() ? r : null;
    }

    private static int sum(int c) {
        return ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
    }

    private int[] stageRect() {
        int[] r = new int[4];
        ui(() -> {
            View gl = (View) get("glStage");
            int[] at = new int[2];
            gl.getLocationOnScreen(at);
            r[0] = Math.max(0, at[0]);
            r[1] = Math.max(0, at[1]);
            r[2] = at[0] + gl.getWidth();
            r[3] = at[1] + gl.getHeight();
        });
        return r;
    }

    private String idOfRole(String role) {
        CharacterDoc doc = (CharacterDoc) get("character");
        List<String> found = new ArrayList<>();
        ui(() -> doc.walk((n, d, p) -> {
            if (role.equals(n.role) && found.isEmpty()) found.add(n.id);
        }));
        return found.isEmpty() ? null : found.get(0);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private static void invoke(Object o, String name) {
        try {
            o.getClass().getMethod(name).invoke(o);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Object get(String name) {
        try {
            for (Class<?> c = room.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(room);
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void call(String name, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            throw new NoSuchMethodException(name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
