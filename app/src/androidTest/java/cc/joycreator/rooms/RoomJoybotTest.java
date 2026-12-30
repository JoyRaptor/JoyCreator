package cc.joycreator.rooms;

import static cc.joycreator.rooms.RoomRig.press;
import static cc.joycreator.rooms.RoomRig.shell;
import static cc.joycreator.rooms.RoomRig.until;
import static cc.joycreator.rooms.RoomRig.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;

import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.ui.faditor.ai.actions.AppActions;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

/** Joybot's own way to a room's icon: run as the chat runs it, off the main thread, with only the app's context. */
@RunWith(AndroidJUnit4.class)
public class RoomJoybotTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { rig.start(); }

    @After public void end() { rig.end(); }

    private AtomicReference<String> ask(String room) {
        AtomicReference<String> said = new AtomicReference<>();
        new Thread(() -> {
            try {
                said.set(AppActions.execute(rig.app, null, "put_room_on_home_screen", new JSONObject().put("room", room)));
            } catch (Exception e) {
                said.set("threw " + e);
            }
        }).start();
        return said;
    }

    @Test public void heNamesTheRoomOnceItIsThere() {
        rig.appIcon();
        rig.waitFor(MainActivity.class);
        String name = rig.app.getString(R.string.lobby_room_joybrush);
        AtomicReference<String> said = ask("joybrush");
        SystemClock.sleep(4000);
        rig.shot("joybot_question");
        assertTrue("the phone's own question came with no screen of ours; he said " + said.get(),
                press(words("Add automatically", "ADD AUTOMATICALLY", "Add to home screen", "Add")));
        until("he answers", 30_000, () -> said.get() != null);
        assertEquals(name + " is on your home screen.", said.get());

        AtomicReference<String> again = ask("joybrush");
        until("he answers", 10_000, () -> again.get() != null);
        assertEquals(name + " is on your home screen already.", again.get());
    }

    @Test public void heSaysSoWhenTheHomeScreenTakesNone() {
        rig.appIcon();
        rig.waitFor(MainActivity.class);
        // The shell is asked: Android tells an app nothing of the other apps it did not ask for by name.
        String[] home = shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME").trim().split("\\s+");
        String pkg = home[home.length - 1].split("/")[0];
        assertTrue("the home screen, not " + pkg, pkg.contains("launcher"));
        shell("pm disable-user --user 0 " + pkg);
        try {
            until("no home screen that takes icons", 15_000, () -> !ShortcutManagerCompat.isRequestPinShortcutSupported(rig.app));
            AtomicReference<String> said = ask("avatar");
            until("he answers", 30_000, () -> said.get() != null);
            assertTrue(said.get(), said.get().contains("takes no icons") && said.get().contains(rig.app.getString(R.string.lobby_room_avatar)));
            assertFalse(said.get(), said.get().startsWith("Error"));
        } finally {
            shell("pm enable " + pkg);
            SystemClock.sleep(3000);
        }
    }
}
