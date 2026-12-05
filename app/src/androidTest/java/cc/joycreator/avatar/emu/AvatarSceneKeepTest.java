package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;
import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * Lost work in scenes (AVA-1 X6), in a real Joy Creator folder:
 * <ol>
 *   <li>S13: a new scene asked to be kept twice before the folder has written it the first time (the folder is busy) is ONE file, not
 *       "Twice" and "Twice 2";</li>
 *   <li>S3: a scene carrying a copy of one of your characters shows the shelf's copy when the character was changed on the shelf after
 *       the scene was kept (the pilot names your characters; the carried copy stays the fallback).</li>
 * </ol>
 * Both fail on the code before the fix (run the same test on a branch without it).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneKeepTest {

    @Test
    public void aNewSceneKeptTwiceWhileTheFolderIsBusyIsOneFile() throws Exception {
        File out = Emu.dir("scene-keep");
        StringBuilder log = new StringBuilder("S13\n");
        Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            waitForChair(a[0]);
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            String name = "Twice " + Long.toString(System.currentTimeMillis() % 100000, 36);
            CountDownLatch busy = new CountDownLatch(1);
            JoyFolderHome.io().execute(() -> {                                  // the folder is busy (a slow card, a big save elsewhere)
                try {
                    busy.await();
                } catch (InterruptedException ignored) {
                }
            });
            Emu.ins().runOnMainSync(() -> room.create("meadow", name));       // kept a moment after it is made...
            Emu.sleep(1200);
            Emu.ins().runOnMainSync(() -> room.close(true));                  // ...and kept again when you leave it, before the first is written
            busy.countDown();
            Emu.sleep(4000);
            int files = 0;
            for (SceneStore.Entry e : SceneStore.list(app)) if (e.name.startsWith(name)) {
                files++;
                log.append("file: ").append(e.path).append('\n');
            }
            log.append("files for ").append(name).append(": ").append(files).append('\n');
            assertEquals("one scene is one file", 1, files);
        } finally {
            Log.i(Emu.TAG, log.toString());
            write(out, "s13.txt", log);
        }
    }

    @Test
    public void aShelfEditShowsInTheScenesItIsIn() throws Exception {
        File out = Emu.dir("scene-keep");
        StringBuilder log = new StringBuilder("S3\n");
        Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        String uid = "shelfy" + Long.toString(System.currentTimeMillis() % 1000000, 36);
        // your own character on the shelf, and a scene that carries the copy it had then
        JSONObject j = CharacterAssets.load(app, CharacterAssets.TOPPS).json;
        j.put("uid", uid);
        j.put("name", "Shelfy");
        String shelfPath = CharacterStore.save(app, CharacterDoc.parse(j.toString()), null);
        assertNotNull("the character is on the shelf", shelfPath);
        CharacterDoc kept = CharacterStore.read(app, shelfPath);
        assertNotNull(kept);
        Scene s = Scene.blank("k" + uid, "Shelf " + uid, "meadow");
        JSONObject it = s.addCast("Shelfy", uid, null);
        String id = it.optString("id");
        Map<String, JSONObject> carried = new HashMap<>();
        carried.put(id, kept.json);
        String scenePath = SceneStore.save(app, s, new HashMap<>(), null, carried, new HashMap<>(), null);
        assertNotNull("the scene is in the folder", scenePath);
        // later, the character is changed on the shelf
        Emu.sleep(50);
        JSONObject changed = new JSONObject(kept.json.toString());
        changed.put("name", "Shelfy changed");
        assertNotNull(CharacterStore.save(app, CharacterDoc.parse(changed.toString()), shelfPath));
        log.append("shelf ").append(shelfPath).append(", scene ").append(scenePath).append('\n');
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            waitForChair(a[0]);
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            Emu.ins().runOnMainSync(() -> room.open(scenePath));
            String shown = null;
            long end = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < end) {
                Emu.sleep(500);
                shown = shownName(room, id);
                if ("Shelfy changed".equals(shown)) break;
            }
            log.append("the scene shows: ").append(shown).append('\n');
            android.graphics.Bitmap pic = Emu.screen();
            if (pic != null) Emu.save(pic, new File(out, "s3-scene.png"));
            assertEquals("the scene shows the character as it is on the shelf now", "Shelfy changed", shown);
            Emu.ins().runOnMainSync(() -> room.close(true));
            Emu.sleep(2500);
            JSONObject inFile = SceneStore.read(app, scenePath).characters.get(id);
            log.append("the scene file now carries: ").append(inFile == null ? null : inFile.optString("name")).append('\n');
            assertTrue("and carries that copy from now on", inFile != null && "Shelfy changed".equals(inFile.optString("name")));
        } finally {
            Log.i(Emu.TAG, log.toString());
            write(out, "s3.txt", log);
        }
    }

    private static String shownName(SceneRoom room, String id) throws Exception {
        Field f = SceneRoom.class.getDeclaredField("docs");
        f.setAccessible(true);
        String[] v = new String[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                @SuppressWarnings("unchecked") Map<String, CharacterDoc> d = (Map<String, CharacterDoc>) f.get(room);
                CharacterDoc x = d.get(id);
                v[0] = x == null ? null : x.json.optString("name");
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static void waitForChair(AvatarRoomActivity a) {
        View root = a.getWindow().getDecorView();
        View chair = null;
        for (int i = 0; i < 60 && chair == null; i++) {
            chair = byDesc(root, "The director");
            if (chair == null) Emu.sleep(1000);
        }
        assertNotNull("the room is up (the director's chair button)", chair);
    }

    private static void write(File out, String name, StringBuilder log) {
        try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, name))) {
            f.write(log.toString().getBytes("UTF-8"));
        } catch (java.io.IOException ignored) {
        }
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = f.get(o);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }
}
