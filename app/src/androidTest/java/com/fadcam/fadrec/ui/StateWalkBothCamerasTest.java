package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.quickTap;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.fadrec.encoding.WebcamSegments;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, both cameras: Both in the lens row. One film, with the small picture moved and the cameras swapped during the take,
 * paused, the lobby and the home screen in between; then the choice "Two files", where each camera gets a film of its own. All of
 * them are in the Library and play.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkBothCamerasTest extends StateWalkMoreHands {

    @Test public void a_oneFilmMovedAndSwapped() throws Exception {
        Log.i(TAG, "SKIPPED: how the two pictures look together: the emulator's cameras are drawn");
        both();
        hit(R.id.capture_record);
        until("filming", 40_000, () -> clock() >= 4);
        until("with the picture on", 25_000, CameraRoomCase::live);
        rig.shot(shot("filming"));

        Rect all = picture();
        move(all.left + all.width() * 0.2f, all.top + all.height() * 0.25f);
        until("moved during the take", 6000, () -> prefs.getDualCameraConfig().getPipPosition() == DualCameraConfig.PipPosition.TOP_LEFT);
        sleep(3000);
        rig.shot(shot("moved"));
        tap(byId(R.id.capture_both_box));
        until("swapped during the take", 8000, () -> prefs.isDualFrontMain());
        sleep(5000);
        rig.shot(shot("swapped"));
        pauseAndGoOn();

        int at = clock();
        captureToLobby();
        lobbyToCapture();
        until("back in Capture the clock has gone on", 15_000, () -> clock() >= at + 3);
        int then = clock();
        homeAndBack(6000);
        until("back from the home screen the clock has gone on", 15_000, () -> clock() >= then + 6);
        assertTrue("the small picture is still where it was put",
                prefs.getDualCameraConfig().getPipPosition() == DualCameraConfig.PipPosition.TOP_LEFT && prefs.isDualFrontMain());
        rig.shot(shot("before_stop"));
        Stop clock = stopByFinger();
        File film = only();
        int length = filmed(film, clock, true);

        library(R.string.library_kind_recordings);
        open(bare(film));
        plays(length, true);
        chip("Recordings, " + word(R.string.library_source_dual) + ": ");
        until("under Dual too", 15_000, () -> startsWith(bare(film) + ". ") != null);
    }

    @Test public void b_twoFiles() throws Exception {
        both();
        Rect b = place(byId(R.id.capture_both_box));
        drag(b.exactCenterX(), b.exactCenterY(), b.exactCenterX(), b.exactCenterY(), 900);
        until("holding the small picture opens its settings", 8000, () -> shown(byId(R.id.camera_page_both)));
        sleep(1500);
        PageTouch.chip(word(R.string.dual_files_two));
        until("two files are chosen", 5000, () -> prefs.isDualTwoFiles());
        rig.shot(shot("page"));
        shell("input keyevent 4");
        until("and Back returns", 8000, () -> !shown(byId(R.id.camera_page_both)) && shown(byId(R.id.capture_both_box)));
        until("the picture", 30_000, CameraRoomCase::live);

        hit(R.id.capture_record);
        until("filming", 40_000, () -> clock() >= 4);
        boolean front = prefs.isDualFrontMain();
        Rect small = place(byId(R.id.capture_both_box));
        quickTap(small.exactCenterX(), small.exactCenterY());       // a stalled emulator reads a slow tap as a hold
        sleep(800);
        rig.shot(shot("no_swap"));
        assertEquals("the cameras do not swap in a take of two files", front, prefs.isDualFrontMain());
        pauseAndGoOn();
        until("a while", 60_000, () -> clock() >= 40);         // the emulator gives two cameras few pictures a second
        rig.shot(shot("before_stop"));
        Stop clock = stopByFinger();
        until("a film for each camera", 20_000, () -> fresh().size() == 2);
        File first = null, second = null;
        for (File f : fresh()) {
            for (File g : fresh()) {
                String n = g.getName();
                if (n.equals(WebcamSegments.siblingName(f.getName(), true)) || n.equals(WebcamSegments.siblingName(f.getName(), false))) {
                    first = f;
                    second = g;
                }
            }
        }
        Log.i(TAG, "the two files: " + fresh());
        assertNotNull("the second is named after the first: " + fresh(), first);
        int length = filmed(first, clock, true);
        int other = filmed(second, clock, false);

        library(R.string.library_kind_recordings);
        open(bare(first));
        plays(length, true);
        open(bare(second));
        plays(other, true);
    }

    private void both() {
        cameraRoom();
        hit(R.id.capture_lens_both);
        until("both are chosen with one touch", 8000, () -> prefs.getCameraSelection().isDual()
                && shown(byId(R.id.capture_both_box)) && !shown(byId(R.id.capture_when)));
        sleep(4000);
        until("the picture is live", 30_000, CameraRoomCase::live);
        rig.shot(shot("both"));
    }

    /** By its upper part. A stalled emulator reads a slow drag as a finger held still, so a hold does nothing meanwhile. */
    private static void move(float x, float y) {
        Rect b = place(byId(R.id.capture_both_box));
        float gx = b.exactCenterX(), gy = b.top + b.height() * 0.15f;
        holds(false);
        drag(gx, gy, x, y - (b.exactCenterY() - gy));
        sleep(1000);
        holds(true);
    }

    private static void holds(boolean on) {
        main(() -> {
            byId(R.id.capture_both_box).setLongClickable(on);
            return null;
        });
    }
}
