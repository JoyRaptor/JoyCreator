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

    @After public void quickAgain() { closesIn(0); }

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

    /**
     * A film that takes longer than a minute to close: the page can be left, the camera's picture and photos come back after that
     * minute, Record waits and says why, the notification says what goes on, and in the end the film is whole and so is the next.
     */
    @Test public void g_aFilmThatTakesLongerThanAMinute() throws Exception {
        photosHere();
        Stop clock = takeThatClosesIn(150_000);
        File first = only();
        until("the notification says it too", 3000, () -> word(R.string.capture_ui_saving).equals(notice()));
        captureToLobby();
        lobbyToCapture();
        String still = word(R.string.capture_ui_still_saving);
        until("the picture comes although the film is not closed", 80_000, () -> says(still) != null && live());
        moves("and it moves");
        assertEquals("the notification of the film being closed", still, notice());
        rig.shot(shot("still_saving"));
        hit(R.id.capture_record);
        sleep(3000);
        assertFalse("no second take begins beside it", prefs.isRecordingInProgress());
        assertEquals("no second file", 1, fresh().size());
        assertEquals("and the notification stays", still, notice());
        hit(R.id.capture_shot);
        until("a photo can be taken", 25_000, () -> !newPhotos().isEmpty());
        String goesOn = word(R.string.capture_ui_saving_long);
        until("two minutes after Stop it says what to do if it goes on", 90_000, () -> says(goesOn) != null && goesOn.equals(notice()));
        rig.shot(shot("goes_on"));
        until("the film is closed: the words go", 90_000, () -> says(still) == null && says(goesOn) == null && "none".equals(notice()));
        moves("the picture stays when the film is closed");
        finished(first, clock);
        closesIn(0);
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

    /** The same with the app out of sight all the while: Android must not end it over the film. */
    @Test public void h_theAppAwayWhileAFilmTakesVeryLong() throws Exception {
        Stop clock = takeThatClosesIn(100_000);
        File first = only();
        home();
        sleep(70_000);
        assertEquals("the notification of the film being closed", word(R.string.capture_ui_still_saving), notice());
        until("the film is closed: the notification goes", 60_000, () -> "none".equals(notice()));
        finished(first, clock);
        comeBack();
        moves("back in Capture the picture moves");
        closesIn(0);
        before.add(first);
        try {
            Stop second = take(0);
            finished(only(), second);
        } finally {
            before.remove(first);
        }
    }

    /**
     * Two minutes after Stop the film still is not closed: a new take can begin. The first one is closed in the middle of it, and neither
     * the take's notification nor its clock notices. Both films are whole, and the first is in the Library.
     */
    @Test public void i_aNewTakeBesideAFilmThatIsClosedLate() throws Exception {
        Stop clock = takeThatClosesIn(160_000);
        long stopped = SystemClock.elapsedRealtime();
        File first = only();
        aNewTakeCanBegin();
        closesIn(0);
        before.add(first);
        try {
            hit(R.id.capture_record);
            until("a new take films", 30_000, () -> clock() >= 6);
            assertTrue("the first is still being closed", SystemClock.elapsedRealtime() - stopped < 155_000);
            until("the first is closed while it films", 60_000, () -> {
                films();
                return SystemClock.elapsedRealtime() - stopped > 175_000;
            });
            int at = clock();
            sleep(4000);
            films();
            assertTrue("its clock goes on: " + at + " s, then " + clock() + " s", clock() >= at + 2);
            Stop last = stopByFinger();
            File second = only();
            finished(second, last);
            finished(first, clock);
            moves("the picture moves after the second");
            library(R.string.library_kind_recordings);
            until("the first is in the Library", 25_000, () -> startsWith(bare(first) + ". ") != null);
            until("and the second", 25_000, () -> startsWith(bare(second) + ". ") != null);
        } finally {
            before.remove(first);
        }
    }

    /**
     * The first film is never closed: the second take is whole all the same. When the second one will not close either, Record waits with
     * the words: no more than one is left behind. Last in this class, for that first film stays open until the app is ended.
     */
    @Test public void j_aFilmThatIsNeverClosed() throws Exception {
        takeThatClosesIn(3_600_000);
        File first = only();
        aNewTakeCanBegin();
        before.add(first);
        try {
            hit(R.id.capture_record);
            until("a new take films", 30_000, () -> clock() >= 6);
            films();
            closesIn(160_000);
            long stopped = SystemClock.elapsedRealtime();
            Stop last = stopByFinger();
            File second = only();
            until("more than two minutes after the second Stop", 150_000, () -> SystemClock.elapsedRealtime() - stopped > 135_000);
            String still = word(R.string.capture_ui_still_saving);
            assertEquals("it does not say that a third can begin", still, notice());
            hit(R.id.capture_record);
            sleep(4000);
            assertFalse("no third take begins beside two", prefs.isRecordingInProgress());
            assertEquals("no third file", 1, fresh().size());
            until("the second is closed", 60_000, () -> "none".equals(notice()));
            finished(second, last);
            closesIn(0);
            before.add(second);
            hit(R.id.capture_record);
            until("a third take films, the first still open", 30_000, () -> clock() >= 6);
            Stop third = stopByFinger();
            finished(only(), third);
            before.remove(second);
            Log.i(TAG, "the film that was never closed: " + first.length() + " bytes, " + kindsIn(first));
        } finally {
            before.remove(first);
        }
    }

    private void aNewTakeCanBegin() {
        String goesOn = word(R.string.capture_ui_saving_long);
        until("two minutes after Stop it says that a new take can begin", 150_000, () -> says(goesOn) != null && goesOn.equals(notice()));
        sleep(1500);
    }

    /** A take runs, and its notification is the take's: with its button, not the words of a film being closed. */
    private void films() {
        assertTrue("it films", prefs.isRecordingInProgress());
        String n = notice();
        assertTrue("the take's own notification: " + n, n.contains("[" + word(R.string.button_stop) + "]"));
        sleep(500);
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

    private static void closesIn(long ms) { com.fadcam.opengl.EngineWait.closesLateForTestMs = ms; }
}
