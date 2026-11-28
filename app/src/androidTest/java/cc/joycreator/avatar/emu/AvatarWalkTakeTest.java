package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.perform.Walker;

/**
 * Walking in a take (X6 P9): a short pass in which the body is dragged along the ground is recorded, then the take is played with
 * nobody touching the body: the body must go the same way (the room's rootX signal follows the recorded path). The planted fault
 * ({@code -e fault rest}) takes the walking lanes out of the take before it plays: the body must stay put and the test must fail.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarWalkTakeTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static double rootX(AvatarRoomActivity a) throws Exception {
        Object sig = field(a, "lastSignals");
        Object v = sig instanceof Map ? ((Map<?, ?>) sig).get("rootX") : null;
        return v instanceof Number ? ((Number) v).doubleValue() : 0;
    }

    @Test
    public void aWalkedPassPlaysBackAsTheSameWalk() throws Exception {
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            Emu.sleep(4000);
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            android.widget.TextView[] tabs = (android.widget.TextView[]) field(a[0], "stageTabs");
            Emu.tap(tabs[3]);
            Emu.sleep(1500);
            Walker w = (Walker) field(a[0], "walker");
            // the pass: red dot, the body taken and dragged to the right along the ground, let go, red dot
            Emu.ins().runOnMainSync(() -> {
                a[0].toggleRecord();
                w.grab(0, 0);
            });
            double recorded = 0;
            for (int i = 1; i <= 30; i++) {
                final double x = i * 12.0;
                Emu.ins().runOnMainSync(() -> w.drag(x, 0));
                Emu.sleep(60);
                recorded = Math.max(recorded, rootX(a[0]));
            }
            Emu.ins().runOnMainSync(() -> {
                w.release();
                a[0].toggleRecord();
            });
            Emu.sleep(800);
            Log.i(Emu.TAG, "walk take: recorded path reached " + recorded);
            assertTrue("the body walked during the pass (reached " + recorded + ")", recorded > 40);

            // nobody touches the body: put it home, then play the take
            Emu.ins().runOnMainSync(() -> {
                w.home();
                w.reset();
                try {
                    Take t = (Take) field(((cc.joycreator.avatar.perform.Inputs) field(a[0], "inputs")).recorder, "take");
                    if ("rest".equals(Emu.fault()) && t != null) t.ch.remove("rootX");          // the planted fault: the walking lanes are not in the take
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            Emu.sleep(500);
            Emu.ins().runOnMainSync(() -> a[0].togglePlay());
            double played = 0;
            Take taken = ((cc.joycreator.avatar.perform.Inputs) field(a[0], "inputs")).recorder.take();
            int laps = taken == null ? 40 : (int) Math.ceil((taken.seconds() + 1.5) / 0.06);   // as long as the take, and a little more (the emulator is slow)
            for (int i = 0; i < laps; i++) {
                Emu.sleep(60);
                played = Math.max(played, rootX(a[0]));
            }
            Log.i(Emu.TAG, "walk take: played path reached " + played + " (recorded " + recorded + ")");
            assertTrue("the take plays the walk back: the body goes the way it was walked (played " + played + ", recorded " + recorded + ")",
                    played > 0.6 * recorded);
        }
    }
}
