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

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, the lens row: the front lens picked and zoomed, a take with it, then the back lens and a take with that. Each lens
 * keeps its own zoom, and both films are in the Library and play.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLensRowTest extends StateWalkMoreHands {

    @Test public void aTakeWithEachLens() throws Exception {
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
        float zoom = prefs.getSpecificZoomRatio(CameraType.FRONT);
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
        int clock = stopByFinger();
        File first = only();
        int firstLasts = finished(first, clock);

        sleep(4000);
        until("the camera's picture after the take", 40_000, CameraRoomCase::live);
        tap(lens(0));
        until("the back lens is lit", 15_000, () -> prefs.getCameraSelection() == CameraType.BACK && lens(0).isSelected() && !front().isSelected());
        sleep(3000);
        until("and gives the picture", 30_000, CameraRoomCase::live);
        assertEquals("the front lens keeps its zoom", zoom, prefs.getSpecificZoomRatio(CameraType.FRONT), 0.01f);
        rig.shot(shot("back"));
        before.add(first);
        File second;
        int secondLasts;
        try {
            hit(R.id.capture_record);
            until("filming with the back lens", 30_000, () -> clock() >= 12);
            rig.shot(shot("back_filming"));
            int last = stopByFinger();
            second = only();
            secondLasts = finished(second, last);
        } finally {
            before.remove(first);
        }

        library(R.string.library_kind_recordings);
        open(bare(first));
        plays(firstLasts, true);
        open(bare(second));
        plays(secondLasts, true);
    }

    private View front() { return startsWith(word(R.string.capture_lens_front_hint)); }
}
