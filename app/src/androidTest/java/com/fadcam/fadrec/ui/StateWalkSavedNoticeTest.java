package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.quickTap;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.ui.dialogkit.JoyBanner;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Set;

/**
 * STATE walk, the "Saved" notice after a take of the screen (a take with the camera raises none): the person goes on into the Library while it is still up and taps Screen in its
 * row of kinds. The tap must choose Screen; the notice covers no button of the Library, and its own "Show in Library" still works.
 * Once with Android's own times (the notice is up for 8 s) and once with its "time to take action" at 30 s.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSavedNoticeTest extends StateWalkTakeCase {

    @Test public void aQuickTapAtTheUsualTime() throws Exception {
        boolean inTime = false;
        for (int i = 0; i < 3 && !inTime; i++) inTime = quickTapOnScreen(false);
        assumeTrue("SKIPPED: this machine is too slow to reach the Library's row within the notice's 8 s, in three takes", inTime);
    }

    @Test public void aTapWithMoreTimeToAct() throws Exception {
        assertTrue("the notice was gone before the tap", quickTapOnScreen(true));
        View show = says(word(R.string.library_export_show));
        assertNotNull("the notice still has its Show in Library", show);
        String film = bare(only());
        tap(show);
        until("Show in Library shows the film", 15_000, () -> startsWith(film + ". ") != null);
        sleep(1500);
        rig.shot(shot("shown_in_library"));
    }

    @After public void noTakeLeft() {
        if (rig == null || !prefs.isScreenRecordingInProgress()) return;
        main(() -> {
            new MediaProjectionHelper(rig.app).stopScreenRecording();
            return null;
        });
        sleep(4000);
    }

    /** One take, and into the Library at once; false when the notice went before the finger came. */
    private boolean quickTapOnScreen(boolean longer) throws Exception {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        Set<File> earlier = fresh();
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 4);
        calm(longer);
        hit(R.id.capture_record);
        until("the notice", 60_000, () -> notice() != null);
        long up = SystemClock.uptimeMillis();
        for (File f : fresh()) if (!earlier.contains(f)) measured(f, 5000);      // before the Library looks at it
        now(R.id.capture_back, "the lobby", R.id.lobby_library_door);
        now(R.id.lobby_library_door, "the Library", R.id.library_dock);
        String recordings = word(R.string.library_kind_recordings) + ": ";
        String screen = "Recordings, " + word(R.string.library_source_screen) + ": ";
        until("the Library's kinds", 10_000, () -> startsWith(recordings) != null);
        StringBuilder covered = new StringBuilder();
        if (startsWith(screen) == null) {
            if (!choose(recordings, up, covered)) return false;
            until("the row Camera, Screen after the tap on Recordings; " + covered, 5000, () -> startsWith(screen) != null);
        }
        if (!choose(screen, up, covered)) return false;
        until("Screen is chosen by the tap; " + covered, 5000, () -> { View v = startsWith(screen); return v != null && v.isSelected(); });
        assertTrue("the notice lies over the Library's buttons: " + covered, covered.length() == 0);
        return true;
    }

    /** The row rolled to the chip and the chip tapped; what the notice covers of it is noted. False when the notice went first. */
    private boolean choose(String label, long up, StringBuilder covered) {
        View chip = startsWith(label);
        main(() -> chip.requestRectangleOnScreen(new Rect(0, 0, chip.getWidth(), chip.getHeight()), true));
        sleep(150);
        Rect button = place(chip), card = notice();
        long after = SystemClock.uptimeMillis() - up;
        if (card == null) {
            Log.i(TAG, "the notice was gone " + after + " ms after it was seen, before the tap on " + label);
            return false;
        }
        String where = label + button.toShortString() + " tapped " + after + " ms after the notice was seen, the notice " + card.toShortString();
        Log.i(TAG, where);
        if (Rect.intersects(card, button)) covered.append(where).append("; ");
        quickTap(button.exactCenterX(), button.exactCenterY());
        rig.shot(shot("after_the_tap"));
        return true;
    }

    /** The one button at once, no waiting for the screen to come to rest. */
    private static void now(int id, String what, int next) {
        until("the button before " + what, 10_000, () -> shown(byId(id)));
        press(byId(id));
        until(what, 15_000, () -> shown(byId(next)));
    }

    private static void press(View v) {
        Rect r = place(v);
        quickTap(r.exactCenterX(), r.exactCenterY());
    }

    /** What is seen of the notice's card, or null when none is up. */
    private static Rect notice() {
        View card = main(() -> {
            ViewGroup up = JoyBanner.showing();
            return up == null ? null : up.getChildAt(0);
        });
        if (!shown(card)) return null;
        Rect r = place(card);
        return new Rect(r.left + card.getPaddingLeft(), r.top + card.getPaddingTop(), r.right - card.getPaddingRight(), r.bottom - card.getPaddingBottom());
    }
}
