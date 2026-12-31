package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.util.Log;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.R;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, the lens row: the front lens picked and zoomed, and a take with it, found in the Library and played; the back lens
 * picked right after a take, and a take with that. Each lens keeps its own zoom, and the picture goes on after a take.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkLensRowTest extends StateWalkMoreHands {

    @Test public void a_aTakeWithTheFrontLensZoomed() throws Exception {
        Log.i(TAG, "SKIPPED: ultra-wide and tele: the emulator has one lens at the back and one at the front");
        cameraRoom();
        View back = lens(0), front = front();
        assertNotNull("the front lens is in the row", front);
        assertTrue("the back lens is lit", back.isSelected());
        tap(front);
        until("the front lens is lit", 15_000, () -> prefs.getCameraSelection() == CameraType.FRONT && front().isSelected() && !lens(0).isSelected());
        sleep(3000);
        until("and gives the picture", 30_000, CameraRoomCase::live);
        Rect p = picture();
        pinchOut(p.exactCenterX(), p.top + p.height() * 0.5f);
        until("a pinch zooms it", 6000, () -> prefs.getSpecificZoomRatio(CameraType.FRONT) > 1.1f);
        assertEquals("the back lens keeps its own zoom", 1f, prefs.getSpecificZoomRatio(CameraType.BACK), 0.01f);
        rig.shot(shot("front_zoomed"));

        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 5);
        pauseAndGoOn();
        int at = clock();
        captureToLobby();
        lobbyToCapture();
        until("back in Capture the clock has gone on", 10_000, () -> clock() >= at + 3);
        int then = clock();
        homeAndBack(6000);
        until("back from the home screen the clock has gone on", 10_000, () -> clock() >= then + 6);
        assertTrue("still the front lens", front().isSelected() && prefs.getCameraSelection() == CameraType.FRONT);
        rig.shot(shot("front_filming"));
        Stop clock = stopByFinger();
        File first = only();
        int firstLasts = finished(first, clock);

        library(R.string.library_kind_recordings);
        open(bare(first));
        plays(firstLasts, true);
    }

    @Test public void b_theOtherLensRightAfterATake() throws Exception {
        cameraRoom();
        tap(front());
        until("the front lens is lit", 15_000, () -> prefs.getCameraSelection() == CameraType.FRONT && front().isSelected());
        sleep(3000);
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        Stop clock = stopByFinger();
        File first = only();
        finished(first, clock);
        sleep(4000);
        until("the camera's picture after the take", 40_000, CameraRoomCase::live);
        rig.shot(shot("after_take"));
        tap(lens(0));
        until("the back lens is lit", 15_000, () -> prefs.getCameraSelection() == CameraType.BACK && lens(0).isSelected() && !front().isSelected());
        sleep(3000);
        until("and gives the picture", 30_000, CameraRoomCase::live);
        rig.shot(shot("back"));
        before.add(first);
        File second;
        int secondLasts;
        try {
            hit(R.id.capture_record);
            until("filming with the back lens", 30_000, () -> clock() >= 12);
            rig.shot(shot("back_filming"));
            Stop last = stopByFinger();
            second = only();
            secondLasts = finished(second, last);
        } finally {
            before.remove(first);
        }

        library(R.string.library_kind_recordings);
        open(bare(second));
        plays(secondLasts, true);
    }

    @Test public void c_thePictureGoesOnAfterATake() {
        cameraRoom();
        moves("the picture moves before the take");
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        stopByFinger();
        sleep(4000);
        rig.shot(shot("after_take"));
        moves("the picture moves after the take");
    }

    private View front() { return startsWith(word(R.string.capture_lens_front_hint)); }
}
