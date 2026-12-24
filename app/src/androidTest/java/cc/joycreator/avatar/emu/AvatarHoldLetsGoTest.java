package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.perform.Inputs;

/**
 * A screen reader's double tap holds Blink down until the next one (ACC-1). Going to another stage, or out of the app, must
 * let go as a lifted finger does: the button that would let go is out of reach there, and the eyes stayed shut.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarHoldLetsGoTest {
    private final List<String> wrong = new ArrayList<>();
    private AvatarRoomActivity room;

    @Test
    public void blinkIsLetGoWhenItsButtonIsOutOfReach() throws Exception {
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        TextView[] tabs = (TextView[]) field("stageTabs");
        Inputs in = (Inputs) field("inputs");

        stage(tabs[3]);
        doubleTapBlink();
        check("a double tap holds the blink", true, in.blinkHeld());
        doubleTapBlink();
        check("the next one lets go", false, in.blinkHeld());

        doubleTapBlink();
        stage(tabs[0]);
        check("another stage lets go", false, in.blinkHeld());
        stage(tabs[3]);
        check("and it is not held on coming back", false, in.blinkHeld());

        Emu.ins().runOnMainSync(() -> in.blinkHold(false));       // (the build before the fix: start this one clean)
        stage(tabs[0]);
        stage(tabs[3]);
        doubleTapBlink();
        check("held again", true, in.blinkHeld());
        Emu.ins().getTargetContext().startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(3000);
        check("leaving the app lets go", false, in.blinkHeld());
        assertEquals("" + wrong, 0, wrong.size());
    }

    private void check(String what, boolean want, boolean is) {
        Log.i(Emu.TAG, (want == is ? "PASS " : "FAIL ") + what);
        if (want != is) wrong.add(what);
    }

    private void stage(View tab) {
        Emu.tap(tab);
        Emu.sleep(2000);
    }

    /** What a screen reader's double tap asks of the button. */
    private void doubleTapBlink() {
        TextView[] blink = new TextView[1];
        Emu.ins().runOnMainSync(() -> {
            blink[0] = named(room.getWindow().getDecorView(), room.getString(com.fadcam.R.string.avatar_blink));
            if (blink[0] != null) blink[0].performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null);
        });
        assertNotNull("Perform has a Blink button", blink[0]);
        Emu.sleep(500);
    }

    private static TextView named(View v, String words) {
        if (v instanceof TextView && words.contentEquals(((TextView) v).getText()) && v.isShown()) return (TextView) v;
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                TextView t = named(((ViewGroup) v).getChildAt(i), words);
                if (t != null) return t;
            }
        }
        return null;
    }

    private Object field(String name) throws Exception {
        Field f = AvatarRoomActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(room);
    }
}
