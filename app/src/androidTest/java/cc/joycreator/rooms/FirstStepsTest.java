package cc.joycreator.rooms;

import static cc.joycreator.rooms.RoomRig.main;
import static cc.joycreator.rooms.RoomRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.intro.IntroScreen;
import cc.joycreator.updates.WhatsNewScreen;

/**
 * The app's own icon, the first time and after: the intro once, the folder step once, then the lobby. It names nothing of
 * the rooms' icons, so the same test runs on the app from before them.
 */
@RunWith(AndroidJUnit4.class)
public class FirstStepsTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { rig.start(); }

    @After public void end() { rig.end(); }

    /** On from the intro as the person goes: the second page's way in. */
    static void through(RoomRig rig) {
        IntroScreen intro = rig.waitFor(IntroScreen.class);
        main(() -> intro.findViewById(R.id.welcome_start).performClick());
        until("the way in", 10_000, () -> main(() -> {
            View enter = intro.findViewById(R.id.intro_enter);
            return enter != null && enter.isShown();
        }));
        SystemClock.sleep(800);
        main(() -> intro.findViewById(R.id.intro_enter).performClick());
    }

    /** The folder is chosen, as far as the app can tell, and the step closes. */
    static void folder(RoomRig rig) {
        Activity step = rig.waitFor(JoyFolderSetupActivity.class);
        rig.folderStep(false);
        main(() -> { step.finish(); return null; });
    }

    private void lobby() {
        MainActivity m = rig.waitFor(MainActivity.class);
        assertEquals("the lobby", MainActivity.TAB_LOBBY, (int) main(m::getCurrentFragmentPosition));
    }

    @Test public void eachStepOnceThenTheLobby() {
        rig.introDone(false);
        rig.folderStep(true);
        rig.appIcon();
        through(rig);
        folder(rig);
        lobby();
        assertEquals("the intro", 1, rig.times(IntroScreen.class));
        assertEquals("the folder step", 1, rig.times(JoyFolderSetupActivity.class));
        assertEquals("What's new, on a first start", 0, rig.times(WhatsNewScreen.class));

        rig.clear();
        rig.appIcon();
        lobby();
        assertEquals("nothing is asked again: " + rig.made, 0,
                rig.times(IntroScreen.class) + rig.times(JoyFolderSetupActivity.class) + rig.times(WhatsNewScreen.class));
    }

    @Test public void introDoneAndNoFolderYet() {
        rig.folderStep(true);
        rig.appIcon();
        folder(rig);
        lobby();
        assertEquals("the folder step", 1, rig.times(JoyFolderSetupActivity.class));
        assertEquals("the intro", 0, rig.times(IntroScreen.class));
    }

    @Test public void backFromTheFolderStepLeavesTheApp() {
        rig.folderStep(true);
        rig.appIcon();
        rig.waitFor(JoyFolderSetupActivity.class);
        rig.back();
        until("the app is left", 8000, () -> rig.front == null);
        rig.appIcon();
        rig.waitFor(JoyFolderSetupActivity.class);
        assertTrue("asked again until it is chosen", rig.times(JoyFolderSetupActivity.class) >= 2);
    }
}
