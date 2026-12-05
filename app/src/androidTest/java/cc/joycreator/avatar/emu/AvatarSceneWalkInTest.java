package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * A new scene made from the empty scene (parity audit item 8, 12-05): the pilot walks the character you are on into it and Perform
 * works at once. On the phone build of 12-05 the scene arrived empty and its Perform card said playing in a scene "comes next".
 * Checks: one character in the new scene, the room's character (by uid), in hand; Perform shows the room's own Perform panel, not
 * the placeholder words. Pictures: pictures/scene-walkin/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneWalkInTest {
    private final StringBuilder log = new StringBuilder();
    private final StringBuilder problems = new StringBuilder();
    private AvatarRoomActivity room;

    @Test
    public void theCharacterWalksIntoANewSceneAndPerforms() throws Exception {
        File out = Emu.dir("scene-walkin");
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
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            String[] uid = {null};
            Emu.ins().runOnMainSync(() -> {
                CharacterDoc ch = (CharacterDoc) get("character");
                uid[0] = ch == null ? null : ch.json.optString("uid", "");
                scenes.create("meadow", "Walk in " + System.currentTimeMillis() % 100000);
            });
            Emu.sleep(3000);
            int[] cast = {0};
            String[] who = {null};
            String[] hand = {null};
            Emu.ins().runOnMainSync(() -> {
                List<JSONObject> l = scenes.scene() == null ? null : scenes.scene().cast();
                cast[0] = l == null ? -1 : l.size();
                if (l != null && !l.isEmpty()) who[0] = l.get(0).optString("uid", l.get(0).optString("stock"));
                hand[0] = scenes.hand();
            });
            log.append("new scene: ").append(cast[0]).append(" in it (").append(who[0]).append("), the room's character ").append(uid[0])
                    .append(", in hand ").append(hand[0]).append('\n');
            shot(out, "1-new-scene");
            if (cast[0] != 1) problems.append("the new scene has ").append(cast[0]).append(" characters, not the one you were on\n");
            else if (uid[0] != null && !uid[0].isEmpty() && !uid[0].equals(who[0])) problems.append("someone else walked in: ").append(who[0]).append('\n');
            if (hand[0] == null) problems.append("nobody is in hand in the new scene\n");

            Emu.ins().runOnMainSync(() -> call("selectStage", 3));              // Perform
            Emu.sleep(2500);
            boolean[] panel = {false};
            String[] placeholder = {null};
            Emu.ins().runOnMainSync(() -> {
                View p = (View) get("performPanel");
                panel[0] = p != null && p.isShown();
                placeholder[0] = textContaining(room.getWindow().getDecorView(), "comes next");
            });
            log.append("Perform: the room's panel shown ").append(panel[0]).append(", placeholder ").append(placeholder[0]).append('\n');
            shot(out, "2-perform-in-scene");
            if (!panel[0]) problems.append("Perform in the new scene does not show the Perform panel\n");
            if (placeholder[0] != null) problems.append("Perform still says: ").append(placeholder[0]).append('\n');
        } finally {
            Log.i(Emu.TAG, "scene walk-in:\n" + log + "problems:\n" + problems);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "walkin.txt"))) {
                w.write(log + "problems:\n" + problems);
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        assertEquals("scene walk-in:\n" + log, "", problems.toString());
    }

    private static String textContaining(View v, String part) {
        if (v instanceof TextView && v.isShown() && ((TextView) v).getText().toString().contains(part)) return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                String f = textContaining(((ViewGroup) v).getChildAt(i), part);
                if (f != null) return f;
            }
        return null;
    }

    private static void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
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
        } catch (Exception e) {
            throw new RuntimeException(e);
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
