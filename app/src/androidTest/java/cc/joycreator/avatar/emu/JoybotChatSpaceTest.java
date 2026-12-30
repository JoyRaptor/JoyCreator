package cc.joycreator.avatar.emu;

import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * Nothing of Joybot's chat stands under something else (found in Joy Portal, 12-29): its X and buttons are clear of a status bar that
 * shows (a tablet's panel inside a room), and the last row of a room's card is clear of his head. For a phone and a tablet.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotChatSpaceTest {
    /** His head over the top of his seat's row, dp (measured on pictures at three densities: 35 to 37). */
    private static final int HEAD_DP = 37;
    private final JoybotBadgeTest t = new JoybotBadgeTest();

    @After public void away() { t.away(); }

    @Test public void theXIsClearOfTheStatusBar() throws Exception {
        t.enter(AvatarRoomActivity.class, 5000);
        Emu.ins().runOnMainSync(() -> new androidx.core.view.WindowInsetsControllerCompat(t.room.getWindow(), t.room.getWindow().getDecorView())
                .show(WindowInsetsCompat.Type.statusBars()));
        Emu.sleep(1500);
        t.badge("Avatar Studio, status bar showing");
        int[] n = new int[3];
        Emu.ins().runOnMainSync(() -> {
            View decor = t.top().getWindow().getDecorView();
            WindowInsetsCompat wi = ViewCompat.getRootWindowInsets(decor);
            n[0] = wi == null ? 0 : wi.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            n[1] = y(decor.findViewById(R.id.chat_back));
            n[2] = y(decor.findViewById(R.id.chat_header_buttons));
        });
        Emu.save(Emu.screen(), new java.io.File(Emu.dir("joybot-space"), "status-bar.png"));
        t.check(n[0] > 0, "the status bar shows (" + n[0] + " px)");
        t.check(n[1] >= n[0], "the X starts under the status bar (" + n[1] + " px)");
        t.check(n[2] >= n[0], "the buttons start under the status bar (" + n[2] + " px)");
        t.done();
    }

    @Test public void theLastRowIsClearOfHim() throws Exception {
        t.enter(JoyBrushActivity.class, 6000);
        t.badge("JoyBrush");
        clear("Files: ", "folded");
        t.group("Tilt: ", "Tilt pad");
        Emu.sleep(1500);
        clear("Tilt pad", "a group open");
        Emu.save(Emu.screen(), new java.io.File(Emu.dir("joybot-space"), "last-row.png"));
        t.done();
    }

    /** The card holding {@code words} ends over his head. */
    private void clear(String words, String when) {
        View v = t.find(words);
        int[] n = new int[2];
        if (v != null) Emu.ins().runOnMainSync(() -> {
            View card = v;
            while (((View) card.getParent()).getId() != R.id.chat_messages) card = (View) card.getParent();
            View row = ((ViewGroup) t.top().getWindow().getDecorView()).findViewById(R.id.chat_row);
            n[0] = y(row) - (y(card) + card.getHeight());
            n[1] = Math.round(HEAD_DP * row.getResources().getDisplayMetrics().density);
        });
        t.check(v != null && n[0] >= n[1], "JoyBrush, " + when + ": the card ends clear of him (" + n[0] + " px over his row, his head needs " + n[1] + ")");
    }

    private static int y(View v) {
        int[] p = new int[2];
        v.getLocationOnScreen(p);
        return p[1];
    }
}
