package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * X6 S8: in a scene the characters nobody is driving are alive by themselves (each its own engine: breathing, blinks, the idle sway, as
 * in the pilot) and watch the one in hand. Topps and then Pip come into a Meadow scene (Pip is in hand, standing left of Topps); in
 * Perform, what the scene sends Topps' drawing for three seconds must breathe (not stand still) and look left, toward Pip.
 * Fails on the code before the fix (Topps got empty signals: no breath, no look).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneLifeTest {

    @Test
    public void theOthersLiveAndWatchTheOneInHand() throws Exception {
        File out = Emu.dir("scene-life");
        StringBuilder log = new StringBuilder("scene life\n");
        Emu.turn();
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
            // a new scene starts with the room's character standing in its middle (audit A item 8, the pilot's scene.create): the room
            // opens the built-in Topps first, so Topps is the one who walks in (nothing of yours is touched), alone on the floor
            Emu.ins().runOnMainSync(() -> a[0].openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS));
            Emu.sleep(2500);
            Emu.ins().runOnMainSync(() -> room.create("meadow", "Life " + System.currentTimeMillis() % 100000));
            Emu.sleep(2500);
            for (String who : new String[]{"Pip"}) {                     // Pip comes in beside him (the second place, left of the middle)
                Emu.ins().runOnMainSync(room::addCharacterSheet);
                boolean ok = false;
                for (int k = 0; k < 20 && !ok; k++) {
                    ok = click(who);
                    if (!ok) Emu.sleep(500);
                }
                assertTrue(who + " came in", ok);
                Emu.sleep(3000);
            }
            String topps = null, pip = null;
            for (JSONObject it : room.scene().cast()) {
                if ("Topps".equals(it.optString("name"))) topps = it.optString("id");      // (walked in by his uid, not as a stock one)
                if ("pip".equals(it.optString("stock"))) pip = it.optString("id");
            }
            for (int k = 0; k < 15 && (pip == null || !pip.equals(room.hand())); k++) {      // what the room holds while it settles
                Object docs = field(room, "docs"), sel = field(room, "sel");
                log.append("t+").append(k).append(" s: hand ").append(room.hand()).append(", sel ").append(sel).append(", docs ")
                        .append(((java.util.Map<?, ?>) docs).keySet()).append('\n');
                Emu.sleep(1000);
            }
            log.append("hand ").append(room.hand()).append(" (pip ").append(pip).append(", topps ").append(topps).append(")\n");
            assertTrue("Pip is in hand", pip != null && pip.equals(room.hand()));
            View perf = byText(root, "Perform");
            assertNotNull("Perform", perf);
            Emu.tap(perf);
            Emu.sleep(2000);
            Object gl = field(room, "gl");
            Field lf = gl.getClass().getDeclaredField("layers");
            lf.setAccessible(true);
            double bMin = 9, bMax = -9, look = 0;
            int n = 0;
            for (int i = 0; i < 30; i++) {
                Emu.sleep(100);
                List<?> layers = (List<?>) lf.get(gl);
                for (Object l : layers) {
                    Field af = l.getClass().getDeclaredField("actor"), sf = l.getClass().getDeclaredField("signals");
                    if (!topps.equals(af.get(l))) continue;
                    Signals s = (Signals) sf.get(l);
                    if (s == null) continue;
                    bMin = Math.min(bMin, s.breath);
                    bMax = Math.max(bMax, s.breath);
                    look += s.lookX;
                    n++;
                }
            }
            look = n == 0 ? 0 : look / n;
            log.append(n).append(" frames of Topps: breath ").append(bMin).append(" .. ").append(bMax).append(", mean look ").append(look).append('\n');
            android.graphics.Bitmap pic = Emu.screen();
            if (pic != null) Emu.save(pic, new File(out, "1-perform.png"));
            assertTrue("Topps was drawn", n > 10);
            assertTrue("Topps breathes by himself (breath " + bMin + " .. " + bMax + ")", bMax - bMin > 0.1);
            assertTrue("Topps watches Pip, who stands to his left (mean look " + look + ")", look < -0.3);
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "life.txt"))) {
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

    private static View byText(View root, String text) {
        for (View v : all(root)) if (v instanceof TextView && text.contentEquals(((TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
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
