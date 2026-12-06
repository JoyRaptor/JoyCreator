package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.SceneRoom;

import static org.junit.Assert.assertNotNull;

/**
 * Checklist 7 (12-05, lane G): Joybot's round button opens his sheet of tips, as the pilot's PILOT_15: in the character room
 * ("Start a new character" first) and in a scene ("Make it upright for a phone" is always there), and "Talk to Joybot" at its foot
 * is the way on to his chat. Pictures for the draft pairs: pictures/joybot-tips/.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarJoybotTipsTest {
    private final StringBuilder log = new StringBuilder();
    private AvatarRoomActivity room;
    private File out;

    @Test
    public void orbOpensTheTips() throws Exception {
        out = Emu.dir("joybot-tips");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Object roomTip, sceneTip, chatRow;
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            View orb = (View) field(room, "joy");
            Emu.ins().runOnMainSync(orb::performClick);
            Emu.sleep(1500);
            roomTip = Emu.find("Start a new character", 5000);
            chatRow = Emu.find("Talk to Joybot", 2000);
            shot("1-room-tips");
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(1000);
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            Emu.ins().runOnMainSync(() -> scenes.create("meadow", "Tips " + System.currentTimeMillis() % 100000));
            Emu.sleep(3500);
            Emu.ins().runOnMainSync(() -> scenes.setStage(0));
            Emu.sleep(1500);
            Emu.ins().runOnMainSync(orb::performClick);
            Emu.sleep(1500);
            sceneTip = Emu.find("Make it upright for a phone", 5000);
            shot("2-scene-tips");
            if (chatRow != null) {
                Emu.tapText("Talk to Joybot", 3000);
                Emu.sleep(3000);
                shot("3-chat-from-tips");
            }
        } finally {
            Log.i(Emu.TAG, "joybot tips:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "tips.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        assertNotNull("the orb did not open Joybot's tips in the character room\n" + log, roomTip);
        assertNotNull("no Talk to Joybot on the sheet\n" + log, chatRow);
        assertNotNull("the orb did not open Joybot's tips in a scene\n" + log, sceneTip);
    }

    private void shot(String name) throws Exception {
        Bitmap s = Emu.screen();
        log.append(name).append(s == null ? " (no picture)" : "").append('\n');
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
