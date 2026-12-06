package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.util.Log;

import androidx.appcompat.content.res.AppCompatResources;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * Pictures for lane D's draft pairs (Avatar parity items 16-18, 21-26, 12-05): every av_ic_* icon drawn by the device at rest
 * and ON (to set beside the pilot's), then Set up on Topps with the character, the head, the left arm and an eye in hand.
 * Asserts only that every icon inflates and draws something; the pairs are judged by eye. Pictures: pictures/laned-shots/.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarLaneDShotsTest {
    private final StringBuilder log = new StringBuilder();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void shootLaneD() throws Exception {
        out = Emu.dir("laned-shots");
        Context app = Emu.ins().getTargetContext();
        iconSheet(app);
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(6000);
            ui(() -> call("selectStage", 0));
            Emu.sleep(2000);
            shot("2-character-setup");                                            // (nothing in hand yet: the character's own level)
            bottom("2-character-setup");
            open(idOf("head"));
            shot("3-head-setup");
            bottom("3-head-setup");
            String arm = idOf("armL");
            if (arm == null) arm = idOf("upperArmL");
            open(arm);
            shot("17-arm-setup");
            bottom("17-arm-setup");
            ui(() -> call("selectStage", 1));                                     // Arrange: the order chips under In front or behind (item 25)
            Emu.sleep(2000);
            shot("25-arm-arrange");
            bottom("25-arm-arrange");
            ui(() -> call("selectStage", 0));
            Emu.sleep(1500);
            String eye = idInView("eyeL");                                       // an eye of the angle on show (the first eyeR in the file is a profile's)
            open(eye != null ? eye : idOf("eyeL"));
            shot("18-eye-setup");
            bottom("18-eye-setup");
        } finally {
            Log.i(Emu.TAG, "lane D shots:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "shots.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    /** All av_ic_* drawables, two columns per icon (at rest on the raised grey, ON on cyan), 48 px each, 8 icons a row. */
    private void iconSheet(Context c) throws Exception {
        List<Field> icons = new ArrayList<>();
        for (Field f : com.fadcam.R.drawable.class.getFields()) if (f.getName().startsWith("av_ic_")) icons.add(f);
        int cell = 56, per = 8, rows = (icons.size() + per - 1) / per;
        Bitmap b = Bitmap.createBitmap(per * cell * 2, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(Color.BLACK);
        Paint raised = new Paint(), armed = new Paint();
        raised.setColor(0xFF1C1C22);
        armed.setColor(0xFF22D3EE);
        int blank = 0;
        for (int i = 0; i < icons.size(); i++) {
            int x = (i % per) * cell * 2, y = (i / per) * cell;
            for (int on = 0; on < 2; on++) {
                cv.drawRect(x + on * cell + 2, y + 2, x + on * cell + cell - 2, y + cell - 2, on == 1 ? armed : raised);
                Drawable d = AppCompatResources.getDrawable(c, icons.get(i).getInt(null)).mutate();
                d.setState(on == 1 ? new int[]{android.R.attr.state_selected} : new int[0]);
                d.setBounds(x + on * cell + 4, y + 4, x + on * cell + cell - 4, y + cell - 4);
                d.draw(cv);
            }
            Bitmap one = Bitmap.createBitmap(b, x, y, cell, cell);
            boolean drew = false;
            for (int p = 0; p < cell * cell && !drew; p++) drew = one.getPixel(p % cell, p / cell) != 0xFF1C1C22 && one.getPixel(p % cell, p / cell) != Color.BLACK;
            if (!drew) {
                blank++;
                log.append("BLANK ").append(icons.get(i).getName()).append('\n');
            }
            log.append(i).append(' ').append(icons.get(i).getName()).append('\n');
        }
        Emu.save(b, new File(out, "0-icon-sheet.png"));
        org.junit.Assert.assertTrue(icons.size() + " icons, " + blank + " drew nothing", icons.size() > 90 && blank == 0);
    }

    /** The same card scrolled to its end (the bottom sections: What is this / Rename / Remove), then back to the top. */
    private void bottom(String name) throws Exception {
        ui(() -> ((android.widget.ScrollView) get("parts")).fullScroll(android.view.View.FOCUS_DOWN));
        Emu.sleep(1200);
        shot(name + "-bottom");
        ui(() -> ((android.widget.ScrollView) get("parts")).scrollTo(0, 0));
        Emu.sleep(600);
    }

    private void open(String id) {
        if (id == null) {
            log.append("(no part)\n");
            return;
        }
        ui(() -> call("openPart", id));
        Emu.sleep(2000);
    }

    /** The first part with {@code role} inside the head's resting angle (the drawing on show at rest), or null. */
    private String idInView(String role) {
        String[] found = {null};
        ui(() -> {
            CharacterDoc ch = (CharacterDoc) get("character");
            if (ch == null) return;
            ch.walk((n, depth, p) -> {
                if (found[0] != null || !"head".equals(n.role) || n.json.optJSONObject("pick") == null) return;
                CharacterDoc.Node rest = ch.find(n.json.optJSONObject("pick").optString("rest"));
                if (rest != null) ch.walk((q, d2, p2) -> {
                    if (found[0] == null && role.equals(q.role) && under(rest, q)) found[0] = q.id;
                });
            });
        });
        return found[0];
    }

    private static boolean under(CharacterDoc.Node a, CharacterDoc.Node q) {
        if (a == q) return true;
        for (CharacterDoc.Node k : a.kids) if (under(k, q)) return true;
        return false;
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

    private void shot(String name) throws Exception {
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

    private Object get(String name) {
        try {
            return field(room, name);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
