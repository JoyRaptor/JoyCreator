package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

import static org.junit.Assert.assertTrue;

/**
 * The checker's send-backs on b2d4545ed (lane H, 12-06), in one room visit:
 * <ul>
 * <li>33: Perform's Use it row has Sprite sheet beside Export, with the character alone and inside a scene (as the pilot's).</li>
 * <li>15: a chip in Perform's scrolling column eases to the pilot's pressed .94 within 180 ms of the finger landing.</li>
 * <li>19: a picture of the Menu over Perform (the draft pair; the ground number is RoomLookTest's).</li>
 * <li>5: the checker's own steps: Set up, Left arm in hand (the stage zooms onto it), Menu, Create new scene, Room. The scene must
 * show its set: the single character's GPU drawing is put away and the Room's warm wall fills the top of the stage.</li>
 * </ul>
 * Pictures: pictures/lane-h/*.png, notes in laneh.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLaneHTest {
    private final StringBuilder log = new StringBuilder();
    private final List<String> failed = new ArrayList<>();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void checkerSendBacks() throws Exception {
        out = Emu.dir("lane-h");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (scenes and sheets are kept in the Joy folder)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(6000);
            ui(() -> call("selectStage", 3));
            Emu.sleep(2500);

            // 33, the character alone
            useIt("alone");

            // 15: press a chip in the scrolling column and read its scale while the finger is still down
            View[] chip = {null};
            ui(() -> chip[0] = byHover((View) get("performPanel"), room.getString(R.string.avatar_hover_mic)));
            if (chip[0] == null) ui(() -> chip[0] = byText((View) get("performPanel"), room.getString(R.string.avatar_mic)));
            check("a Mic chip to press", chip[0] != null, "none found");
            boolean[] seen = {false};
            if (chip[0] != null) {
                ui(() -> {                                                       // (Use it above scrolled the column to its foot)
                    android.widget.ScrollView sc = firstScroll((View) get("performPanel"));
                    if (sc != null) sc.scrollTo(0, 0);
                });
                Emu.sleep(600);
                ui(() -> {
                    android.graphics.Rect vis = new android.graphics.Rect();
                    seen[0] = chip[0].getGlobalVisibleRect(vis) && vis.width() == chip[0].getWidth() && vis.height() == chip[0].getHeight();
                });
                check("the Mic chip is wholly on screen to press", seen[0], "scrolled away or covered");
            }
            if (chip[0] != null && seen[0]) {
                int[] at = new int[2];
                ui(() -> chip[0].getLocationOnScreen(at));
                float x = at[0] + chip[0].getWidth() / 2f, y = at[1] + chip[0].getHeight() / 2f;
                long down = SystemClock.uptimeMillis();
                Emu.touch(down, down, MotionEvent.ACTION_DOWN, x, y);
                Emu.sleep(180);
                float[] s = {1f};
                ui(() -> s[0] = Math.min(chip[0].getScaleX(), chip[0].getScaleY()));
                Emu.touch(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x, y);
                check("a pressed chip scales to the pilot's .94 within 180 ms", s[0] <= 0.955f, "scale " + s[0]);
                Emu.sleep(400);
                float[] back = {0f};
                ui(() -> back[0] = chip[0].getScaleX());
                check("and comes back when the finger leaves", back[0] > 0.995f, "scale " + back[0]);
            }

            // 19: the Menu over Perform (picture for the pair)
            ui(() -> call("openMenu"));
            Emu.sleep(2500);
            shot("19-menu-over-perform");
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1200);

            // 5: the checker's steps
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            String arm = idOf("armL");
            log.append("left arm ").append(arm).append('\n');
            if (arm != null) {
                ui(() -> call("openPart", arm));
                Emu.sleep(2500);                                                 // (the stage glides in on the arm)
            }
            shot("5a-setup-left-arm");
            ui(() -> call("openMenu"));
            Emu.sleep(2000);
            Emu.clickText(room.getString(R.string.avatar_new_scene_card), 5000);
            Emu.sleep(1500);
            shot("5b-set-picker");
            Emu.clickText("=room", 5000);                                      // (the Room card exactly)
            Emu.sleep(4500);                                                     // (the checker waited 4 s)
            shot("5c-new-room-scene");
            boolean[] v = new boolean[3];
            ui(() -> {
                Object scenes = get("sceneRoom");
                v[0] = scenes != null && (Boolean) invoke(scenes, "isOpen");
                v[1] = ((View) get("glStage")).getVisibility() == View.VISIBLE;
                v[2] = ((View) get("stage")).getVisibility() == View.VISIBLE;
            });
            check("a scene is open", v[0], "no scene");
            check("the single character's GPU drawing is away in the scene", !v[1], "glStage VISIBLE over the set");
            check("the plain stage is away in the scene", !v[2], "stage VISIBLE");
            Bitmap s = Emu.screen();
            if (s != null) {
                int wall = 0, n = 0, h = (int) (s.getHeight() * 0.5f);
                for (int yy = s.getHeight() / 10; yy < h; yy += 4)
                    for (int xx = 0; xx < s.getWidth(); xx += 4) {
                        int c = s.getPixel(xx, yy), r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                        n++;
                        if (r > 195 && g > 175 && b > 130 && r - b > 18) wall++;    // the Room's wall (#EFE3CF to #DCCBB0)
                    }
                s.recycle();
                float share = n == 0 ? 0 : wall / (float) n;
                check("the Room's wall shows on the stage", share > 0.03f, "wall share " + share);
                log.append("wall share ").append(share).append('\n');
            }

            // 33, inside the scene
            ui(() -> call("selectStage", 3));
            Emu.sleep(2500);
            useIt("scene");

            // 5, the checker's second path (77f8beaf5): back on the character in the Empty scene, through Arrange, Motion and
            // Layers, then the scene's card in the strip
            String[] name = {null};
            ui(() -> {
                Object scenes = get("sceneRoom");
                Object sc = invoke(scenes, "scene");
                name[0] = sc == null ? null : (String) invoke(scenes, "pathNow");    // (its file: what the strip's card opens)
                try {
                    scenes.getClass().getMethod("close", boolean.class).invoke(scenes, true);
                } catch (Exception e) {
                    log.append("close threw ").append(e).append('\n');
                }
            });
            log.append("scene to come back to: ").append(name[0]).append('\n');
            Emu.sleep(2500);
            ui(() -> call("selectStage", 1));
            Emu.sleep(1200);
            ui(() -> call("selectStage", 2));
            Emu.sleep(1200);
            ui(() -> call("setLayersShown", true));
            Emu.sleep(1500);
            shot("5d-empty-layers");
            ui(() -> call("selectStage", 3));                                    // (the strip shows in Perform, where the checker tapped it)
            Emu.sleep(2000);
            if (name[0] != null) {
                ui(() -> {                                                       // the strip's card does room.open(path) (SceneUi.scenesSheet)
                    Object scenes = get("sceneRoom");
                    try {
                        scenes.getClass().getMethod("open", String.class).invoke(scenes, name[0]);
                    } catch (Exception e) {
                        log.append("open threw ").append(e).append('\n');
                    }
                });
                Emu.sleep(3500);                                                 // (the checker looked 3 s later)
                shot("5e-scene-from-strip");
                boolean[] w = new boolean[2];
                ui(() -> {
                    w[0] = (Boolean) invoke(get("sceneRoom"), "isOpen");
                    w[1] = ((View) get("glStage")).getVisibility() == View.VISIBLE;
                });
                check("strip: the scene is open again", w[0], "no scene");
                check("strip: the single character's GPU drawing is away", !w[1], "glStage VISIBLE over the set");
                float share = wallShare();
                check("strip: the Room's wall shows on the stage", share > 0.03f, "wall share " + share);
            } else check("strip: a scene name to tap", false, "none");
        } finally {
            Log.i(Emu.TAG, "lane H:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "laneh.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        assertTrue("lane H checks failed: " + failed + "\n" + log, failed.isEmpty());
    }

    /** The share of the stage's upper half that is the Room's warm wall (#EFE3CF to #DCCBB0). */
    private float wallShare() {
        Bitmap s = Emu.screen();
        if (s == null) return 0;
        int wall = 0, n = 0, h = (int) (s.getHeight() * 0.5f);
        for (int yy = s.getHeight() / 10; yy < h; yy += 4)
            for (int xx = 0; xx < s.getWidth(); xx += 4) {
                int c = s.getPixel(xx, yy), r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                n++;
                if (r > 195 && g > 175 && b > 130 && r - b > 18) wall++;
            }
        s.recycle();
        float share = n == 0 ? 0 : wall / (float) n;
        log.append("wall share ").append(share).append('\n');
        return share;
    }

    private void useIt(String where) throws Exception {
        View[] got = new View[2];
        ui(() -> {
            View panel = (View) get("performPanel");
            got[0] = byHover(panel, room.getString(R.string.avatar_hover_use_export));
            got[1] = byHover(panel, room.getString(R.string.avatar_hover_use_sprite_sheet));
            if (got[1] != null) {
                android.widget.ScrollView sc = firstScroll(panel);
                if (sc != null) sc.fullScroll(View.FOCUS_DOWN);
            }
        });
        check("Use it, " + where + ": Export", got[0] != null, "no Export");
        check("Use it, " + where + ": Sprite sheet", got[1] != null, "no Sprite sheet");
        Emu.sleep(800);
        shot("33-use-it-" + where);
    }

    private String idOf(String role) {
        String[] got = {null};
        ui(() -> {
            CharacterDoc ch = (CharacterDoc) get("character");
            if (ch != null) ch.walk((n, depth, p) -> {
                if (got[0] == null && role.equals(n.role)) got[0] = n.id;
            });
        });
        return got[0];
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

    private static View byHover(View v, String desc) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (desc.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = byHover(((ViewGroup) v).getChildAt(i), desc);
            if (f != null) return f;
        }
        return null;
    }

    private static TextView byText(View v, String text) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            TextView f = byText(((ViewGroup) v).getChildAt(i), text);
            if (f != null) return f;
        }
        return null;
    }

    private static android.widget.ScrollView firstScroll(View v) {
        if (v instanceof android.widget.ScrollView) return (android.widget.ScrollView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            android.widget.ScrollView f = firstScroll(((ViewGroup) v).getChildAt(i));
            if (f != null) return f;
        }
        return null;
    }
}
