package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Joybot's chat on a phone held sideways (under 480 dp high): no big title, one row of buttons, him in the typing line with nothing under
 * him, the picture button before the microphone, and most of the height for the conversation. Turned upright it is as it always was.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotChatSidewaysTest {
    private final JoybotBadgeTest t = new JoybotBadgeTest();

    @After public void away() {
        t.away();
        turn(UiAutomation.ROTATION_FREEZE_0);
        Emu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_UNFREEZE);
    }

    @Test public void inARoom() throws Exception {
        t.enter(AvatarRoomActivity.class, 5000);
        turn(UiAutomation.ROTATION_FREEZE_90);
        t.badge("Avatar Studio, sideways");
        shot("room-sideways");
        sideways("in the room");
        t.done();
    }

    @Test public void turnedAndTurnedBack() throws Exception {
        t.enter(ChatAssistantActivity.class, 6000);
        upright("upright");
        shot("upright");
        turn(UiAutomation.ROTATION_FREEZE_90);
        shot("turned-sideways");
        sideways("turned sideways");
        turn(UiAutomation.ROTATION_FREEZE_0);
        shot("turned-back");
        upright("turned back");
        t.done();
    }

    private void sideways(String when) {
        float dp = t.room.getResources().getDisplayMetrics().density;
        t.check(t.room.getResources().getConfiguration().screenHeightDp < 480, when + ": a short window");
        Rect x = at(R.id.chat_back), buttons = at(R.id.chat_header_buttons), model = at(R.id.chat_model_label), him = at(R.id.chat_actor),
                talk = at(R.id.chat_scroll), bar = at(R.id.chat_input_bar), typing = at(R.id.chat_input), picture = at(R.id.chat_attach),
                mic = at(R.id.chat_mic), chips = at(R.id.chat_chips_scroll), panel = at(R.id.chat_panel);
        t.check(at(R.id.chat_title).isEmpty(), when + ": no big title");
        t.check(Math.abs(x.centerY() - buttons.centerY()) <= 2 * dp, when + ": the X in the buttons' row (" + x + ", " + buttons + ")");
        t.check(model.isEmpty() || Math.abs(model.centerY() - x.centerY()) <= 2 * dp, when + ": the AI's name in that row (" + model + ")");
        t.check(model.isEmpty() || model.left >= buttons.right && model.right <= x.left, when + ": the AI's name over neither (" + model + ")");
        t.check(talk.top - panel.top <= 64 * dp, when + ": the conversation starts high (" + (talk.top - panel.top) / dp + " dp)");
        t.check(talk.height() * 100 >= panel.height() * 60, when + ": most of the height is conversation (" + talk.height() + " of " + panel.height() + ")");
        t.check(him.width() >= 38 * dp && him.width() <= 46 * dp, when + ": he is small (" + him.width() / dp + " dp)");
        t.check(him.top >= bar.top - 2 * dp && him.bottom <= bar.bottom + 2 * dp, when + ": he is in the typing line (" + him + ", " + bar + ")");
        t.check(him.left >= panel.left && him.right <= typing.left + 2 * dp, when + ": he is left of the words typed (" + him + ", " + typing + ")");
        t.check(!Rect.intersects(him, talk) && !Rect.intersects(him, chips), when + ": nothing lies under him");
        t.check(picture.left >= typing.right && picture.right <= mic.left, when + ": the picture button is before the microphone (" + picture + ", " + mic + ")");
    }

    private void upright(String when) {
        float dp = t.room.getResources().getDisplayMetrics().density;
        Rect title = at(R.id.chat_title), buttons = at(R.id.chat_header_buttons), him = at(R.id.chat_actor), row = at(R.id.chat_row),
                bar = at(R.id.chat_input_bar), typing = at(R.id.chat_input), picture = at(R.id.chat_attach);
        t.check(!title.isEmpty() && title.top >= buttons.bottom - 2 * dp, when + ": the big title under the buttons (" + title + ")");
        t.check(Math.abs(him.width() - 64 * dp) <= dp, when + ": he is 64 dp (" + him.width() / dp + ")");
        t.check(Math.abs(row.height() - 44 * dp) <= dp, when + ": his row is 44 dp (" + row.height() / dp + ")");
        t.check(him.bottom <= bar.top + 2 * dp, when + ": he is over the typing line (" + him + ", " + bar + ")");
        t.check(picture.right <= typing.left, when + ": the picture button is left of the words typed (" + picture + ", " + typing + ")");
    }

    private void turn(int way) {
        Emu.ins().getUiAutomation().setRotation(way);
        Emu.sleep(5000);
    }

    /** Where it was laid out on the screen (his little moves left out); empty when it does not show. */
    private Rect at(int id) {
        Rect r = new Rect();
        Emu.ins().runOnMainSync(() -> {
            Activity a = t.top();
            View v = ((ViewGroup) a.getWindow().getDecorView()).findViewById(id);
            if (v == null || !v.isShown() || v.getWidth() == 0 || v.getHeight() == 0) return;
            int[] p = new int[2];
            ((View) v.getParent()).getLocationOnScreen(p);
            r.set(p[0] + v.getLeft(), p[1] + v.getTop(), p[0] + v.getRight(), p[1] + v.getBottom());
        });
        return r;
    }

    private static void shot(String name) throws Exception {
        Emu.save(Emu.screen(), new java.io.File(Emu.dir("joybot-sideways"), name + ".png"));
    }
}
