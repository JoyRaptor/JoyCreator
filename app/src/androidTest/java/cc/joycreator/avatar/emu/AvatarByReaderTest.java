package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.ui.HeadPad;
import cc.joycreator.avatar.ui.StageView;

/**
 * ACC-1b: what was worked only by a finger on it is worked by a screen reader's actions and a keyboard: the head pad (and let
 * go again), the take strip, and the pins on the stage (each step one Undo).
 */
@RunWith(AndroidJUnit4.class)
public final class AvatarByReaderTest {
    private AvatarRoomActivity room;
    private final List<String> wrong = new ArrayList<>();

    @Test
    public void workedWithoutAFinger() throws Exception {
        Emu.turn();
        Emu.ins().getTargetContext().startActivity(new Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(10_000);
            TextView[] tabs = (TextView[]) get(room, "stageTabs");
            Inputs in = (Inputs) get(room, "inputs");

            // the stage's pins
            ui(() -> tabs[0].performClick());
            Emu.sleep(1500);
            StageView stage = (StageView) find(room.getWindow().getDecorView(), StageView.class);
            String arm = part("armL");
            AccessibilityNodeProvider p = stage.getAccessibilityNodeProvider();
            check("the stage has things of its own to tell", p != null, "none");
            int[] hand = {-1};
            ui(() -> {
                for (int i = 0; i < 40 && hand[0] < 0; i++) {
                    AccessibilityNodeInfo n = p.createAccessibilityNodeInfo(i);
                    if (n != null && String.valueOf(n.getContentDescription()).startsWith("Hand")) hand[0] = i;
                }
            });
            check("the hand's pin is one of them, by name", hand[0] >= 0, "none");
            String before = json(arm);
            boolean[] did = {false};
            ui(() -> did[0] = p.performAction(hand[0], action(p.createAccessibilityNodeInfo(hand[0]), "right"), null));
            Emu.sleep(1200);
            String after = json(arm);
            check("a step to the right moves it", did[0] && !after.equals(before), "nothing changed");
            ui(() -> {
                try {
                    Object e = get(room, "edit");
                    e.getClass().getMethod("undo").invoke(e);
                } catch (Exception x) {
                    throw new RuntimeException(x);
                }
            });
            Emu.sleep(1200);
            check("one Undo puts it back", json(arm).equals(before), "it is not as it was");

            // the head pad
            ui(() -> tabs[3].performClick());
            Emu.sleep(2500);
            HeadPad pad = (HeadPad) find(room.getWindow().getDecorView(), HeadPad.class);
            ui(() -> {
                AccessibilityNodeInfo n = pad.createAccessibilityNodeInfo();
                check("Let go is not offered while nothing is held", action(n, "Let go") == 0, "it is");
                pad.performAccessibilityAction(action(n, "right"), null);
                pad.performAccessibilityAction(action(n, "right"), null);
                pad.performAccessibilityAction(action(n, "up"), null);
            });
            check("the head pad turns the head by steps", held(in) && num(in, "turnX") > 0.3 && num(in, "turnY") < -0.1, num(in, "turnX") + " " + num(in, "turnY"));
            Emu.sleep(1500);
            check("and it is held there", held(in), "let go");
            if (android.os.Build.VERSION.SDK_INT >= 30) ui(() -> {
                CharSequence said = pad.createAccessibilityNodeInfo().getStateDescription();
                check("it says where the head is", said != null && said.toString().contains("right"), "" + said);
            });
            ui(() -> pad.performAccessibilityAction(action(pad.createAccessibilityNodeInfo(), "Let go"), null));
            check("Let go lets go", !held(in), "held");
            ui(() -> pad.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)));
            check("a keyboard's arrow turns it too", held(in), "not held");
            ui(() -> tabs[0].performClick());
            Emu.sleep(1500);
            check("another stage lets it go", !held(in), "held");

            // the take strip
            ui(() -> tabs[3].performClick());
            Emu.sleep(2000);
            ui(() -> in.recorder.stop());
            Object panel = get(room, "performPanel");
            View strip = (View) get(panel, "strip");
            View rec = (View) get(panel, "rec");
            ui(rec::performClick);
            Emu.sleep(9000);                                                    // (a count-in, then a few seconds of take)
            ui(rec::performClick);
            Emu.sleep(2000);
            ui(() -> {
                in.recorder.stop();
                in.recorder.scrubTo(0);
                check("there is a take", in.recorder.duration() > 0.5, "" + in.recorder.duration());
                for (int i = 0; i < 4; i++) strip.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null);
                double want = in.recorder.duration() / 5;
                check("four steps go a fifth of the way through the take", Math.abs(in.recorder.clock() - want) < 0.1, in.recorder.clock() + " of " + in.recorder.duration());
                strip.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null);
                check("and one goes back", in.recorder.clock() < want - 0.01, "" + in.recorder.clock());
            });
        } finally {
            if (room != null) ui(() -> room.finish());
        }
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** The id of the action whose words end so, or 0. */
    private static int action(AccessibilityNodeInfo n, String words) {
        for (AccessibilityNodeInfo.AccessibilityAction a : n.getActionList())
            if (a.getLabel() != null && a.getLabel().toString().endsWith(words)) return a.getId();
        return 0;
    }

    private static boolean held(Inputs in) throws Exception {
        return (Boolean) get(in, "headHeld");
    }

    private static double num(Inputs in, String name) throws Exception {
        return ((Number) get(in, name)).doubleValue();
    }

    private String json(String id) throws Exception {
        String[] j = {null};
        ui(() -> {
            try {
                j[0] = ((CharacterDoc) get(room, "character")).find(id).json.toString();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return j[0];
    }

    private String part(String role) throws Exception {
        String[] id = {null};
        CharacterDoc doc = (CharacterDoc) get(room, "character");
        Object now = get(room, "inHand");
        ui(() -> {
            doc.walk((n, d, p) -> {
                if (id[0] == null && role.equals(n.role)) id[0] = n.id;
            });
            if (id[0].equals(now)) room.inHand(id[0]);                        // (a second tap puts it away)
            room.inHand(id[0]);
        });
        Emu.sleep(1500);
        return id[0];
    }

    private static View find(View v, Class<?> what) {
        if (what.isInstance(v) && v.isShown()) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), what);
            if (f != null) return f;
        }
        return null;
    }

    private void check(String what, boolean ok, String got) {
        Log.i(Emu.TAG, (ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": " + got));
        if (!ok) wrong.add(what + ": " + got);
    }

    private static void ui(Runnable r) {
        Throwable[] t = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                r.run();
            } catch (Throwable x) {
                t[0] = x;
            }
        });
        if (t[0] != null) throw new RuntimeException(t[0]);
    }

    private static Object get(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
