package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.MapHeader;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * AVA-e: the path tabs with the chair in a scene. With the scene in hand the head holds one tab, the scene's, with the chair and
 * "where you are"; taking a character on the stage adds its tab after it and the scene's tab becomes a parent that says it will
 * put the thing down; a real tap on that tab puts it down and the path is the scene alone again. Pictures: pictures/scene-pathtabs/*.png.
 * Safe on a phone with real work: the scene is named "TEST AVA-e path ..." and goes to the folder's Trash at the end.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarScenePathTabsTest {
    private final StringBuilder log = new StringBuilder();
    private final StringBuilder problems = new StringBuilder();
    private AvatarRoomActivity room;

    @Test
    public void theScenesTabWearsTheChairAndBacksOut() throws Exception {
        File out = Emu.dir("scene-pathtabs");
        Context app = Emu.ins().getTargetContext();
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
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            MapHeader head = (MapHeader) field(room, "headMap");
            String name = SCENE + " " + System.currentTimeMillis() % 100000;
            Emu.ins().runOnMainSync(() -> room.openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS));   // built-in Topps walks in: nothing of yours is touched
            Emu.sleep(2500);
            Emu.ins().runOnMainSync(() -> {
                scenes.create("meadow", name);
                call("selectStage", 0);                                          // Set up: the head shows the path
            });
            Emu.sleep(3000);

            String[] who = {null};
            Emu.ins().runOnMainSync(() -> who[0] = scenes.hand());
            log.append("scene ").append(name).append(", hand ").append(who[0]).append('\n');

            // 1: nothing taken: the scene's tab alone, where you are
            Emu.ins().runOnMainSync(() -> select(scenes, null));
            Emu.sleep(900);
            shot(out, "1-scene-alone");
            boolean[] a = new boolean[3];
            Emu.ins().runOnMainSync(() -> {
                a[0] = has(head, name + ": where you are");
                a[1] = !has(head, "Put down");
            });
            log.append("nothing taken: scene tab here ").append(a[0]).append(", no back tab ").append(a[1]).append('\n');
            if (!a[0]) problems.append("nothing taken: the scene's tab is not 'where you are'\n");
            if (!a[1]) problems.append("nothing taken: a back-out tab is shown\n");

            // 2: the character taken: two tabs, the scene's a parent, the character's where you are
            Emu.ins().runOnMainSync(() -> select(scenes, who[0]));
            Emu.sleep(1200);
            shot(out, "2-character-taken");
            String[] item = {null};
            Emu.ins().runOnMainSync(() -> {
                item[0] = scenes.selectedName();
                a[0] = has(head, "Put down " + name);
                a[1] = item[0] != null && has(head, item[0] + ": where you are");
                a[2] = !has(head, name + ": where you are");
            });
            log.append("taken ").append(item[0]).append(": scene tab backs out ").append(a[0]).append(", its tab here ").append(a[1]).append(", scene not here ").append(a[2]).append('\n');
            if (!a[0]) problems.append("something taken: the scene's tab does not offer to put it down\n");
            if (!a[1]) problems.append("something taken: its own tab is not 'where you are'\n");
            if (!a[2]) problems.append("something taken: the scene's tab still says it is where you are\n");

            // 3: a real tap on the scene's tab puts it down
            Emu.ins().runOnMainSync(() -> {
                View t = find(head, "Put down " + name);
                if (t != null) t.performClick();
            });
            Emu.sleep(1500);
            shot(out, "3-put-down");
            String[] left = {"?"};
            Emu.ins().runOnMainSync(() -> {
                left[0] = String.valueOf(scenes.selected());
                a[0] = has(head, name + ": where you are");
                a[1] = !has(head, "Put down");
            });
            log.append("after the tap: selected ").append(left[0]).append(", scene tab here ").append(a[0]).append(", back tab gone ").append(a[1]).append('\n');
            if (!"null".equals(left[0])) problems.append("the tap on the scene's tab did not put the thing down (still ").append(left[0]).append(")\n");
            if (!a[0] || !a[1]) problems.append("after the tap the path is not the scene alone\n");
        } finally {
            Log.i(Emu.TAG, "scene path tabs:\n" + log + "problems:\n" + problems);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "pathtabs.txt"))) {
                w.write(log + "problems:\n" + problems);
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
            trashTestScenes(app);
        }
        assertEquals("scene path tabs:\n" + log, "", problems.toString());
    }

    static final String SCENE = "TEST AVA-e path";

    /** Every scene this test made into the folder's Trash, once the room's last save on leaving has written it (none: no folder). */
    private void trashTestScenes(Context app) {
        try {
            java.util.concurrent.ExecutorService io = com.fadcam.joyfolder.android.JoyFolderHome.io();
            java.util.List<String> paths = new java.util.ArrayList<>();
            for (int i = 0; i < 15 && paths.isEmpty(); i++) {
                Emu.sleep(1000);
                for (cc.joycreator.avatar.ui.SceneStore.Entry e : io.submit(() -> cc.joycreator.avatar.ui.SceneStore.list(app)).get())
                    if (e.name.startsWith(SCENE)) paths.add(e.path);
            }
            for (String p : paths) io.submit(() -> cc.joycreator.avatar.ui.SceneStore.delete(app, p)).get();
            log.append("TEST scenes put in the Trash: ").append(paths).append('\n');
        } catch (Exception e) {
            log.append("(TEST scenes not trashed: ").append(e).append(")\n");
        }
    }

    /** The scene room's (package-private) select: what a tap on a thing on the stage or its card does. */
    private static void select(SceneRoom r, String id) {
        try {
            Method m = SceneRoom.class.getDeclaredMethod("select", String.class);
            m.setAccessible(true);
            m.invoke(r, id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static boolean has(View root, String description) {
        return find(root, description) != null;
    }

    /** A shown view whose description starts with this (the path tabs carry their hover words as the description). */
    private static View find(View v, String description) {
        CharSequence d = v.getContentDescription();
        if (v.isShown() && d != null && d.toString().startsWith(description)) return v;
        if (v instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), description);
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
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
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

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
