package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * Centre the blink (parity row 1): every blink drawing of the eyes at this angle is pushed 80 px to one side, the Eyes card must offer
 * "Centre the blink on the eye", and tapping it must slide them back (one undo step). The planted fault ({@code -e fault rest}) does
 * not tap: the blinks stay off and the test must fail. The same run photographs the size readout, the take strip's lane bars and the
 * Walk / Float settings chip (pictures/blinkshots/*.png).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarBlinkShotsTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static Object call(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(o);
    }

    private static TextView textStarting(View v, String start) {
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(start) && v.isShown()) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = textStarting(g.getChildAt(i), start);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static void shot(File out, String name) throws Exception {
        Bitmap b = Emu.screen();
        Emu.save(b, new File(out, name + ".png"));
        b.recycle();
    }

    @Test
    public void theBlinkIsCentredAndTheOwedPicturesAreTaken() throws Exception {
        File out = Emu.dir("blinkshots");
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        TextView[] tabs = (TextView[]) field(room, "stageTabs");
        CharacterDoc doc = (CharacterDoc) field(room, "character");

        // 1. the eyes at this angle, their blinks pushed aside
        Emu.tap(tabs[0]);
        Emu.sleep(1500);
        @SuppressWarnings("unchecked") final List<String>[] eyes = new List[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                eyes[0] = (List<String>) call(room, "eyesHere");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        assertTrue("some eye is drawn at this angle", eyes[0] != null && !eyes[0].isEmpty());
        Emu.ins().runOnMainSync(() -> {
            try {
                for (String id : eyes[0]) {
                    org.json.JSONArray kids = doc.find(id).json.optJSONArray("kids");
                    for (int i = 0; i < kids.length(); i++) {
                        org.json.JSONObject k = kids.getJSONObject(i);
                        if ("blink".equals(k.optString("role"))) k.put("x", k.optDouble("x", 0) + 80);
                    }
                }
                room.inHand(eyes[0].get(0));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(1500);
        Emu.tap(tabs[2]);                                    // the blink's chip is on the eye's Motion card (12-06, 5ade9c5d1), not Set up
        Emu.sleep(1500);
        int off = room.blinkOffPx();
        shot(out, "1-blink-off");
        Log.i(Emu.TAG, "blink: off by " + off + " px with " + eyes[0].size() + " eyes");
        assertTrue("the blinks sit well to one side (" + off + " px)", off >= 40);
        if (!"rest".equals(Emu.fault())) {                                 // the planted fault: the chip is not tapped
            TextView chip = textStarting(room.getWindow().getDecorView(), "Centre the blink");
            assertNotNull("the Eyes card offers Centre the blink on the eye", chip);
            Emu.ins().runOnMainSync(() -> chip.performClick());
            Emu.sleep(1500);
        }
        shot(out, "2-blink-after");
        int after = room.blinkOffPx();
        Log.i(Emu.TAG, "blink: after " + after + " px");
        assertTrue("Centre the blink slid them onto the eyes (" + off + " px before, " + after + " after)", after < 5);

        // 2. the size readout on the Arrange card
        Emu.tap(tabs[1]);
        Emu.sleep(1200);
        final String[] torso = new String[1];
        doc.walk((n, d, p) -> {
            if ("torso".equals(n.role) && torso[0] == null) torso[0] = n.id;
        });
        Emu.ins().runOnMainSync(() -> {
            room.inHand(torso[0]);
            room.fit(torso[0], 25, 1.5);
        });
        Emu.sleep(1500);
        Emu.ins().runOnMainSync(() -> {
            TextView t = textStarting(room.getWindow().getDecorView(), "Moved");
            if (t != null) t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight() * 3));
        });
        Emu.sleep(800);
        shot(out, "3-readout");
        Emu.ins().runOnMainSync(() -> room.putBack(torso[0]));

        // 3. Perform: a pass recorded (lane bars and the words), then the walk settings chip
        Emu.tap(tabs[3]);
        Emu.sleep(1500);
        Emu.ins().runOnMainSync(() -> room.toggleRecord());
        Emu.sleep(600);
        Emu.ins().runOnMainSync(() -> {
            try {
                Object in = field(room, "inputs");
                in.getClass().getMethod("blinkNow", long.class).invoke(in, System.currentTimeMillis());
                in.getClass().getMethod("talk", boolean.class).invoke(in, true);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        Emu.sleep(900);
        shot(out, "4-strip-recording");
        Emu.ins().runOnMainSync(() -> {
            try {
                Object in = field(room, "inputs");
                in.getClass().getMethod("talk", boolean.class).invoke(in, false);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            room.toggleRecord();
        });
        Emu.sleep(1200);
        shot(out, "5-strip-after");
    }
}
