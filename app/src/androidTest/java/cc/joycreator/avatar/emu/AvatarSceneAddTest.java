package cc.joycreator.avatar.emu;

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
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;
import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * The add sheet's second-character miss (AvatarSceneTakeTest, about 4 runs in 9): the sheet waited for the folder thread, and right after
 * the first character came in that thread was writing the scene, which carries the whole character. This test first measures how long
 * that write takes here, then keeps the folder busy and asks for the sheet: Pip (one that comes with the room) must be there at once and
 * come in when tapped. Fails on the code before the fix (the sheet only opens when the folder is free).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneAddTest {

    @Test
    public void theAddSheetOpensAtOnceWhileTheFolderIsBusy() throws Exception {
        File out = Emu.dir("scene-add");
        StringBuilder log = new StringBuilder("add sheet\n");
        Context app = Emu.ins().getTargetContext();
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        // what the folder thread is doing right after the first character comes in: writing a scene that carries Topps
        Scene probe = Scene.blank("probe" + System.currentTimeMillis(), "Probe " + System.currentTimeMillis() % 100000, "meadow");
        JSONObject it = probe.addCast("Topps", null, "topps");
        Map<String, JSONObject> carried = new HashMap<>();
        carried.put(it.optString("id"), CharacterAssets.load(app, CharacterAssets.TOPPS).json);
        long t0 = System.nanoTime();
        String p = SceneStore.save(app, probe, new HashMap<>(), null, carried, new HashMap<>(), null);
        long ms = (System.nanoTime() - t0) / 1000000;
        log.append("a scene carrying Topps took ").append(ms).append(" ms to write (").append(p).append(")\n");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the room is up", chair);
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            Emu.ins().runOnMainSync(() -> room.create("meadow", "Add " + System.currentTimeMillis() % 100000));
            Emu.sleep(2500);
            CountDownLatch busy = new CountDownLatch(1);
            JoyFolderHome.io().execute(() -> {                                  // the folder is busy, as it is while the scene is being written
                try {
                    busy.await();
                } catch (InterruptedException ignored) {
                }
            });
            try {
                Emu.ins().runOnMainSync(room::addCharacterSheet);
                boolean ok = false;
                long end = System.currentTimeMillis() + 3000;
                while (!ok && System.currentTimeMillis() < end) {
                    ok = click("Pip");
                    if (!ok) Emu.sleep(250);
                }
                android.graphics.Bitmap pic = Emu.screen();
                if (pic != null) Emu.save(pic, new File(out, ok ? "1-after-pip.png" : "FAIL-no-sheet.png"));
                log.append("Pip found in the sheet while the folder was busy: ").append(ok).append('\n');
                assertTrue("the add sheet opens at once, with the characters that come with the room, while the folder is busy", ok);
            } finally {
                busy.countDown();
            }
            Emu.sleep(2500);
            boolean pip = false;
            for (JSONObject c : room.scene().cast()) pip |= "pip".equals(c.optString("stock"));
            log.append("Pip in the scene: ").append(pip).append('\n');
            assertTrue("Pip came into the scene", pip);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "add.txt"))) {
                f.write(log.toString().getBytes("UTF-8"));
            } catch (java.io.IOException ignored) {
            }
        }
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        android.view.accessibility.AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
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
