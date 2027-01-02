package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.UiAutomation;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.faditor.ai.RoomChat;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Back twice with Joybot's chat open beside a room: the first closes the chat, the second, pressed while he still flies home, is the
 * room's. It was lost for about 2 s (found over Portal's live screen, 1-2). Both ways a room hears Back: its own onBackPressed
 * (Avatar Studio) and the window's dispatcher (an AndroidX screen, as Portal is).
 */
@RunWith(AndroidJUnit4.class)
public class JoybotBackTwiceTest {
    private final JoybotBadgeTest t = new JoybotBadgeTest();

    @After public void away() {
        t.away();
        Emu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
        Emu.sleep(3000);
        Emu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_UNFREEZE);
    }

    @Test public void aRoomThatAsksTheChatFirst() throws Exception {
        t.enter(AvatarRoomActivity.class, 5000);
        Emu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_90);
        Emu.sleep(5000);
        t.badge("Avatar Studio, sideways");
        twice("Avatar Studio");
        t.done();
    }

    @Test public void aRoomWhoseBackGoesThroughTheDispatcher() throws Exception {
        Emu.ins().getTargetContext().startActivity(new Intent(Emu.ins().getTargetContext(), DialogBenchActivity.class)
                .putExtra("kind", "toast_done").putExtra("side", "1").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(3000);
        t.room = Emu.resumed(DialogBenchActivity.class, 60_000);
        Emu.sleep(5000);
        RoomChat[] c = {null};
        Emu.ins().runOnMainSync(() -> {
            c[0] = new RoomChat(t.room, () -> null);
            c[0].open(null, new Intent(), 0f);
        });
        Emu.sleep(5000);
        t.check(c[0].isOpen(), "the chat stands inside the screen");
        twice("an AndroidX screen");
        Emu.ins().runOnMainSync(c[0]::onDestroy);
        t.done();
    }

    private void twice(String where) {
        Activity a = t.room;
        t.check(chat(a), where + ": the chat is open");
        Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        Emu.sleep(300);
        t.check(!a.isFinishing(), where + ": the first Back closes the chat only");
        t.check(chat(a), where + ": he is still on his way home");
        Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        for (int i = 0; i < 30 && !a.isFinishing(); i++) Emu.sleep(100);      // Android ends the last screen of a task a moment later
        t.check(a.isFinishing(), where + ": the second Back is the room's");
        Emu.sleep(3500);
    }

    private static boolean chat(Activity a) {
        boolean[] up = {false};
        Emu.ins().runOnMainSync(() -> {
            View v = ((ViewGroup) a.getWindow().getDecorView()).findViewById(R.id.chat_root);
            up[0] = v != null && v.isAttachedToWindow();
        });
        return up[0];
    }
}
