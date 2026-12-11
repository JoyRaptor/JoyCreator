package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * A character's file is read once. Found by the take test (AVA-1 scenes part 4): a second load of the cast that started before the first
 * came back fetched the same character again, swapped its picture under the performer and took the hand back, which ended a pass that was
 * recording (the take was lost). Here a second load is asked for right after Topps is added, while the first is still reading; the performer
 * must be handed Topps once, and the picture the first load brought must still be the one in use.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneLoadRaceTest {

    @Test
    public void aCharacterIsLoadedOnceEvenWhenTheCastIsAskedForTwice() throws Exception {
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
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            Emu.ins().runOnMainSync(() -> room.create("meadow", "Race " + System.currentTimeMillis() % 100000));
            Emu.sleep(2500);
            // a new scene starts with the room's character in hand (audit A item 8): Topps's hand-offs are counted from here
            for (int k = 0; k < 20 && room.hand() == null && !room.scene().cast().isEmpty(); k++) Emu.sleep(250);
            final int before = room.handChanges();
            Emu.ins().runOnMainSync(room::addCharacterSheet);
            boolean ok = false;
            for (int k = 0; k < 20 && !ok; k++) {
                ok = click("Topps");
                if (!ok) Emu.sleep(500);
            }
            assertTrue("Topps came in", ok);
            // the sheet's own load is on its way: ask again at once, twice, while it is still reading
            Emu.ins().runOnMainSync(room::castChanged);
            Emu.ins().runOnMainSync(room::castChanged);
            String id = null;
            for (JSONObject it : room.scene().cast()) if ("topps".equals(it.optString("stock"))) id = it.optString("id");
            assertNotNull("Topps is in the scene", id);
            for (int k = 0; k < 90 && !id.equals(room.hand()); k++) Emu.sleep(1000);
            assertEquals("Topps is in hand", id, room.hand());
            Object first = doc(room, id);
            Emu.sleep(8000);                                         // long enough for any second load to come back
            Log.i(Emu.TAG, "LOADRACE hand changes " + (room.handChanges() - before) + " (" + before + " before Topps came in)");
            assertEquals("the performer was handed Topps once", 1, room.handChanges() - before);
            assertTrue("the picture the first load brought is still the one in use", first == doc(room, id));
        }
    }

    private static Object doc(SceneRoom room, String id) throws Exception {
        Object[] r = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = SceneRoom.class.getDeclaredField("docs");
                f.setAccessible(true);
                r[0] = ((Map<?, ?>) f.get(room)).get(id);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    private static View byDesc(View v, String prefix) {
        CharSequence d = v.getContentDescription();
        if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = byDesc(((ViewGroup) v).getChildAt(i), prefix);
            if (f != null) return f;
        }
        return null;
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        java.util.List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        android.view.accessibility.AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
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
