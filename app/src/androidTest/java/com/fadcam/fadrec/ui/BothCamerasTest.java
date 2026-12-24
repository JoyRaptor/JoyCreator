package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.drag;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.place;
import static com.fadcam.fadrec.ui.HoverRig.screen;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static com.fadcam.fadrec.ui.HoverRig.whole;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.dualcam.DualCameraConfig;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** Two cameras at once in Capture, by touch: chosen in the lens row, the small picture's place and size, and a whole take. */
// The take comes last: the Library then reads it with FFmpeg, which the x86 emulator cannot run.
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class BothCamerasTest extends CameraRoomCase {

    @Test public void beforeATake() {
        calm(true);
        room();
        choose();
        rig.shot("both_1_room");
        until("the picture is live", 15_000, CameraRoomCase::live);
        Rect was = place(byId(R.id.capture_both_box)), all = place(byId(R.id.capture_picture));
        assertTrue("it starts low on the right", was.centerX() > all.centerX() && was.centerY() > all.centerY());

        move(all.left + all.width() * 0.2f, all.top + all.height() * 0.25f);
        until("a drag puts it in a corner", 4000, () -> at() == DualCameraConfig.PipPosition.TOP_LEFT);
        Rect now = place(byId(R.id.capture_both_box));
        assertTrue("and there it lies", now.centerX() < all.centerX() && now.centerY() < all.centerY());
        assertTrue("the page did not turn", shown(byId(R.id.capture_record)));
        pinchOut(now.exactCenterX(), now.exactCenterY());
        until("a pinch makes it bigger", 4000, () -> prefs.getDualCameraConfig().getPipSize() == DualCameraConfig.PipSize.LARGE
                && place(byId(R.id.capture_both_box)).width() > now.width());
        rig.shot("both_2_large_top_left");
        tap(byId(R.id.capture_both_box));
        until("a tap swaps them", 4000, () -> prefs.isDualFrontMain());
        sleep(4000);
        until("and the front camera has the big picture", 15_000, CameraRoomCase::live);
        rig.shot("both_3_swapped");

        fill();
        rig.shot("both_4_full");
        assertTrue("it is there in full screen", shown(byId(R.id.capture_both_box)));
        press(R.id.capture_flip);
        until("the flip button swaps too", 4000, () -> !prefs.isDualFrontMain());
        sleep(3000);
        press(R.id.capture_full_leave);
        until("the room", 5000, () -> shown(byId(R.id.capture_top)));

        Rect b = atRest();
        drag(b.exactCenterX(), b.exactCenterY(), b.exactCenterX(), b.exactCenterY(), 900);
        until("holding it opens its settings; held " + b + ", now " + place(byId(R.id.capture_both_box)), 6000, () -> shown(byId(R.id.row_pip_position)));
        sleep(800);
        rig.shot("both_5_settings");
        shell("input keyevent 4");
        until("and Back returns", 6000, () -> !shown(byId(R.id.row_pip_position)) && shown(byId(R.id.capture_both_box)));

        tap(((ViewGroup) byId(R.id.capture_lens_row)).getChildAt(0));
        until("one touch goes back to one camera", 5000, () -> !prefs.getCameraSelection().isDual()
                && !shown(byId(R.id.capture_both_box)) && shown(byId(R.id.capture_when)));
        sleep(4000);
        until("with its picture", 15_000, CameraRoomCase::live);
    }

    @Test public void filmingBoth() throws Exception {
        calm(true);
        room();
        choose();
        fill();
        press(R.id.capture_record);
        until("one touch starts it", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        until("with the picture on", 25_000, CameraRoomCase::live);
        until("and the small picture in it", 30_000, () -> smallDrawn());
        sleep(3000);
        awake();
        rig.shot("both_6_filming");
        Rect all = place(byId(R.id.capture_picture));
        move(all.width() * 0.2f, all.height() * 0.25f);
        until("moved during the take", 4000, () -> at() == DualCameraConfig.PipPosition.TOP_LEFT);
        sleep(3000);
        awake();
        rig.shot("both_7_moved_while_filming");
        tap(byId(R.id.capture_both_box));
        until("swapped during the take", 6000, () -> prefs.isDualFrontMain());
        sleep(5000);
        awake();
        rig.shot("both_8_swapped_while_filming");
        press(R.id.capture_pause);
        until("paused", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_resume));
        sleep(3000);
        press(R.id.capture_pause);
        until("going again", 8000, () -> said(R.id.capture_pause, R.string.capture_ui_pause));
        sleep(4000);
        assertTrue("still filming", prefs.isRecordingInProgress());
        press(R.id.capture_record);
        until("one touch stops it", 25_000, () -> !shown(byId(R.id.capture_time_pill)) && !prefs.isRecordingInProgress());
        assertTrue("still full screen", shown(byId(R.id.capture_full_leave)));
        until("the film is there, with pictures in it", 20_000, () -> pictures() > 5);
        until("and the picture before the next take", 20_000, CameraRoomCase::live);
        rig.shot("both_9_after");
    }

    private void choose() {
        assertTrue("the choice is in the lens row", shown(byId(R.id.capture_lens_both)));
        tap(byId(R.id.capture_lens_both));
        until("both are chosen with one touch", 5000, () -> prefs.getCameraSelection().isDual()
                && shown(byId(R.id.capture_both_box)) && !shown(byId(R.id.capture_when)));
        sleep(4000);
    }

    private static void hold(boolean on) {
        main(() -> {
            byId(R.id.capture_both_box).setLongClickable(on);
            return null;
        });
    }

    /** The recorder has drawn the small camera's picture: its white edge is there, over the green of the big one. */
    private static boolean smallDrawn() {
        Rect box = place(byId(R.id.capture_both_box)), all = place(byId(R.id.capture_picture));
        android.graphics.Bitmap b = main(() -> ((android.view.TextureView) byId(R.id.capture_texture)).getBitmap());
        if (b == null) return false;
        for (int x = box.left - 6; x < box.left + 14; x++) {
            int c = b.getPixel(x - all.left, box.top - all.top + box.height() * 6 / 10);
            if (android.graphics.Color.red(c) > 225 && android.graphics.Color.green(c) > 225
                    && android.graphics.Color.blue(c) > 225) return true;
        }
        return false;
    }

    private DualCameraConfig.PipPosition at() {
        return prefs.getDualCameraConfig().getPipPosition();
    }

    /** By its upper part: its lower part lies under the buttons in full screen. */
    private void move(float x, float y) {
        Rect b = place(byId(R.id.capture_both_box));
        float gx = b.exactCenterX(), gy = b.top + b.height() * 0.15f;
        hold(false);        // a stalled emulator reads a slow drag as a finger held still
        drag(gx, gy, x, y - (b.exactCenterY() - gy));
        sleep(1000);
        hold(true);
    }

    /** Where the small picture is once it has stopped moving: the room is laid out again after full screen. */
    private static Rect atRest() {
        Rect was = place(byId(R.id.capture_both_box));
        for (int same = 0, i = 0; same < 5 && i < 50; i++) {
            sleep(200);
            Rect now = place(byId(R.id.capture_both_box));
            same = now.equals(was) ? same + 1 : 0;
            was = now;
        }
        return was;
    }
}
