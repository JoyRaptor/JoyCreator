package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;

import org.junit.After;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;

/**
 * STATE walk, the seconds right after Stop, on a phone that is slow to close the film: another take, another lens, the app left and
 * come back to, Stop from the notification, a photo. The camera's picture always comes back, no press is without an answer, and the
 * film is whole.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StateWalkAfterStopTest extends StateWalkMoreHands {

    @After public void quickAgain() throws Exception { closesIn(0); }

    @Test public void a_anotherTakeAtOnce() throws Exception {
        Stop clock = takeThatClosesIn(6000);
        hit(R.id.capture_record);
        until("Record while the film is saved says to wait", 5000, () -> startsWith(word(R.string.camera_resources_cooldown)) != null);
        assertFalse("and begins nothing", prefs.isRecordingInProgress());
        saved();
        File first = only();
        finished(first, clock);
        closesIn(0);
        moves("the picture moves after the take");
        before.add(first);
        try {
            hit(R.id.capture_record);
            until("filming again", 30_000, () -> clock() >= 6);
            Stop last = stopByFinger();
            finished(only(), last);
        } finally {
            before.remove(first);
        }
    }

    @Test public void b_anotherLens() throws Exception {
        Stop clock = takeThatClosesIn(6000);
        until("it says that the film is saved", 3000, () -> shown(byId(R.id.capture_saving)));
        rig.shot(shot("saving"));
        View front = startsWith(word(R.string.capture_lens_front_hint));
        tap(front);
        saved();
        assertFalse("and no longer, once it is", shown(byId(R.id.capture_saving)));
        until("the front lens is lit", 15_000, () -> prefs.getCameraSelection() == CameraType.FRONT
                && startsWith(word(R.string.capture_lens_front_hint)).isSelected());
        moves("the front lens gives the picture");
        rig.shot(shot("front"));
        finished(only(), clock);
    }

    @Test public void c_theAppLeftAndComeBackTo() throws Exception {
        Stop clock = takeThatClosesIn(12_000);
        homeAndBack(1000);                              // back while it is still being closed
        saved();
        moves("back before the film was saved, the picture moves");
        File first = only();
        finished(first, clock);
        before.add(first);
        try {
            Stop second = take(5000);
            homeAndBack(12_000);                        // back long after
            moves("back after the film was saved, the picture moves");
            finished(only(), second);
        } finally {
            before.remove(first);
        }
    }

    @Test public void d_stoppedFromTheNotification() throws Exception {
        cameraRoom();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        closesIn(8000);
        home();
        shade();
        Stop clock = stopOnTheNotice(false, word(R.string.button_stop));
        closeShade();
        comeBack();
        saved();
        moves("the picture moves after a take stopped from the notification");
        finished(only(), clock);
    }

    @Test public void e_aPhotoWaitsForTheFilm() throws Exception {
        photosHere();
        Stop clock = takeThatClosesIn(3500);
        hit(R.id.capture_shot);
        until("it says that the photo comes after the film", 5000, () -> startsWith(word(R.string.capture_ui_photo_after)) != null);
        assertEquals("no photo of a picture that stands", 0, newPhotos().size());
        until("the photo", 20_000, () -> !newPhotos().isEmpty());
        sleep(4000);
        assertEquals("one touch, one photo", 1, newPhotos().size());
        File photo = newPhotos().iterator().next();
        assertTrue("the photo is of what the camera sees, not one flat colour: " + coloursOf(photo), coloursOf(photo) > 4);
        moves("the picture moves after it");
        finished(only(), clock);
    }

    @Test public void f_aPhotoIsGivenUpWithAWord() throws Exception {
        photosHere();
        Stop clock = takeThatClosesIn(12_000);
        long pressed = SystemClock.elapsedRealtime();
        hit(R.id.capture_shot);
        until("the photo is given up with a word", 11_000, () -> startsWith(word(R.string.capture_ui_photo_dropped)) != null);
        Log.i(TAG, "given up " + (SystemClock.elapsedRealtime() - pressed) + " ms after the press");
        saved();
        moves("the picture moves after the take");
        assertEquals("a photo given up does not come later", 0, newPhotos().size());
        finished(only(), clock);
        sleep(3000);
        hit(R.id.capture_shot);
        until("pressed again: the photo", 25_000, () -> !newPhotos().isEmpty());
    }

    /** A film that will not close: the page can be left, and after a minute the camera is there for the next take. */
    @Test public void g_aFilmThatWillNotClose() throws Exception {
        Stop clock = takeThatClosesIn(75_000);
        until("it says that the film is saved", 3000, () -> shown(byId(R.id.capture_saving)));
        captureToLobby();
        lobbyToCapture();
        until("the film is given its own time and the picture comes", 80_000, () -> !shown(byId(R.id.capture_saving)) && live());
        moves("the picture moves although the film is not closed");
        closesIn(0);
        sleep(20_000);
        Log.i(TAG, "the film that closed late: " + kindsIn(only()) + "; the clock said " + clock.pill + " s");
        assertTrue("nothing of it is lost", inIt(only())[1] >= clock.pill * 1000L - 3000);
    }

    // ----

    private Stop takeThatClosesIn(long ms) throws Exception {
        cameraRoom();
        return take(ms);
    }

    private Stop take(long ms) throws Exception {
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 6);
        closesIn(ms);
        return stopByFinger();
    }

    /** The words, if they were there, are gone and the camera's own picture is back. */
    private void saved() {
        until("the film is saved", 40_000, () -> {
            sleep(700);
            return !shown(byId(R.id.capture_saving));
        });
    }

    private void photosHere() {
        prefs.setCustomStorageUri(null);
        prefs.setStorageMode(SharedPreferencesManager.STORAGE_MODE_INTERNAL);     // as on a phone where nobody chose otherwise
        countPhotos();
    }

    private static int coloursOf(File photo) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 8;
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(photo.getAbsolutePath(), o);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 1600; i++) seen.add(b.getPixel((i % 40) * b.getWidth() / 40, (i / 40) * b.getHeight() / 40) & 0xF0F0F0);
        return seen.size();
    }

    private static void closesIn(long ms) throws Exception {
        java.lang.reflect.Field f = Class.forName("com.fadcam.services.OldCameraWork").getDeclaredField("closesSlowlyForTest");
        f.setAccessible(true);
        f.setLong(null, ms);
    }
}
