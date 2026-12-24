package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.textlab.TlLightPad;

/** ACC-1b: TitleScreen's light pad moves without a finger, by a screen reader's actions and by a keyboard's arrows. */
@RunWith(AndroidJUnit4.class)
public class LightPadByReaderTest {
    private final float[] at = new float[2];
    private int told;

    @Test
    public void movesByActionsAndArrows() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            TlLightPad pad = new TlLightPad(InstrumentationRegistry.getInstrumentation().getTargetContext());
            pad.onMoved = (x, y, done) -> {
                assertTrue("each step is a whole move", done);
                at[0] = x;
                at[1] = y;
                told++;
            };
            AccessibilityNodeInfo n = info(pad);
            assertTrue("says where it is: " + n.getContentDescription(), n.getContentDescription().toString().contains("middle"));
            act(pad, "right", true);
            act(pad, "right", true);
            act(pad, "up", true);
            assertEquals(0.5f, at[0], 0.001f);
            assertEquals(0.25f, at[1], 0.001f);
            String said = info(pad).getContentDescription().toString();
            assertTrue(said, said.contains("50% to the right") && said.contains("25% up"));
            assertTrue(pad.isFocusable());
            assertTrue(pad.onKeyDown(KeyEvent.KEYCODE_DPAD_LEFT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)));
            assertTrue(pad.onKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)));
            assertEquals(0.25f, at[0], 0.001f);
            assertEquals(0f, at[1], 0.001f);
            for (int i = 0; i < 5; i++) act(pad, "left", true);
            int before = told;
            act(pad, "left", false);   // the edge: nothing moves, nothing to undo
            assertEquals(-1f, at[0], 0.001f);
            assertEquals(before, told);
        });
    }

    private static AccessibilityNodeInfo info(TlLightPad pad) {
        AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
        pad.onInitializeAccessibilityNodeInfo(n);
        return n;
    }

    private static void act(TlLightPad pad, String way, boolean moves) {
        for (AccessibilityNodeInfo.AccessibilityAction a : info(pad).getActionList())
            if (a.getLabel() != null && a.getLabel().toString().endsWith(way)) {
                assertEquals(way, moves, pad.performAccessibilityAction(a.getId(), null));
                return;
            }
        throw new AssertionError("no action that goes " + way);
    }
}
