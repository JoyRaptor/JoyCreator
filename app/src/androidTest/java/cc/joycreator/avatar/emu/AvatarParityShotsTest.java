package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.KeyEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * Pictures only, for the parity audit's draft pairs (12-05, audit B2): the screens the pilot shots show, on Topps: Set up with
 * the head in hand, the right eye in hand (Spotlight), Perform, the Menu, the body in hand (audit item 1's tap), and a new scene
 * with Perform (audit item 8). It asserts nothing beyond reaching them; the pairs are judged by eye. Pictures:
 * pictures/parity-shots/*.png, notes in shots.txt.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarParityShotsTest {
    private final StringBuilder log = new StringBuilder();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void shootTheAuditScreens() throws Exception {
        out = Emu.dir("parity-shots");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (scenes are kept in the Joy folder)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(6000);
            String head = idOf("head"), eye = idOf("eyeR"), body = idOf("body");
            if (body == null) body = idOf("torso");
            if (eye == null) eye = idOf("eyeL");
            log.append("head ").append(head).append(", eye ").append(eye).append(", body ").append(body).append('\n');

            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            open(head);
            shot("1-setup-head");
            open(eye);
            shot("2-eye-spotlight");
            ui(() -> call("selectStage", 3));
            Emu.sleep(2500);
            shot("3-perform");
            ui(() -> call("openMenu"));
            Emu.sleep(2500);
            shot("4-menu");
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1200);
            ui(() -> call("selectStage", 0));
            Emu.sleep(800);
            open(body);
            shot("5-body-tap");
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            ui(() -> scenes.create("meadow", "Shots " + System.currentTimeMillis() % 100000));
            Emu.sleep(3500);
            shot("6-new-scene");
            ui(() -> call("selectStage", 3));
            Emu.sleep(2500);
            shot("7-scene-perform");
        } finally {
            Log.i(Emu.TAG, "parity shots:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "shots.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    private void open(String id) {
        if (id == null) return;
        ui(() -> call("openPart", id));
        Emu.sleep(2000);                                                         // (the stage glides in on the part)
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
