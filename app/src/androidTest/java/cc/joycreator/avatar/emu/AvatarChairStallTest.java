package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;

import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Is a chair tap lost when the main thread stalls in the middle of it? (The 12-05 room and take tests lost chair taps on a loaded
 * emulator; the suspect was a long press firing late and the hover label eating the tap.) The finger goes down on the chair; 250 ms
 * later, when Android's long-press timer is already set, the main thread is held for 900 ms; the finger is lifted (stamped 60 ms
 * after it went down) while it is held. The chair's menu must open. Logs which view the lift reached and whether a long press ran.
 * Run several times: {@code -e reps <n>} (default 5).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarChairStallTest {

    @Test
    public void chairTapSurvivesAStall() throws Exception {
        Emu.ins().getTargetContext().startActivity(new android.content.Intent(Emu.ins().getTargetContext(), AvatarRoomActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(4000);
        AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
        View root = a.getWindow().getDecorView();
        View chair = null;
        for (int i = 0; i < 60 && chair == null; i++) {
            chair = byDesc(root, "The director");
            if (chair == null) Emu.sleep(1000);
        }
        assertNotNull("the director's chair button", chair);
        Emu.sleep(3000);                                                  // (let the room settle: this test makes its own stall)
        int reps = Integer.parseInt(Emu.arg("reps", "5")), lost = 0;
        final View ch = chair;
        for (int r = 0; r < reps; r++) {
            if (byText(root, "Scene") != null) {                         // closed again for the next try
                Emu.ins().runOnMainSync(ch::performClick);
                Emu.sleep(600);
            }
            int[] at = new int[2];
            Emu.ins().runOnMainSync(() -> ch.getLocationOnScreen(at));
            float x = at[0] + ch.getWidth() / 2f, y = at[1] + ch.getHeight() / 2f;
            long t = SystemClock.uptimeMillis();
            Emu.touch(t, t, MotionEvent.ACTION_DOWN, x, y);
            Emu.sleep(250);
            a.getWindow().getDecorView().post(() -> SystemClock.sleep(900));   // the main thread stalls, as a loading room does
            Emu.sleep(60);
            Emu.touch(t, t + 60, MotionEvent.ACTION_UP, x, y);
            boolean open = false;
            for (int i = 0; i < 12 && !open; i++) {
                Emu.sleep(250);
                open = byText(root, "Scene") != null;
            }
            Log.i(Emu.TAG, "CHAIRSTALL try " + r + ": menu " + (open ? "opened" : "did NOT open"));
            if (!open) lost++;
        }
        Log.i(Emu.TAG, "CHAIRSTALL lost " + lost + " of " + reps);
        org.junit.Assert.assertEquals("chair taps lost across a 900 ms main-thread stall", 0, lost);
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
}
