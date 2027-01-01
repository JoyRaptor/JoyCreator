package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.dialogkit.JoyBanner;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/**
 * CAP-oldstill: after every film the camera's picture in Capture moves again by itself, however slowly the film was closed and
 * whatever the person did meanwhile. It films with the recorder that is chosen; the row is about the one before ours.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class StillPictureTest extends StateWalkMoreHands {
    private Object work;
    private long stopped;

    @Test public void a_aQuickFilmOfEachCamera() throws Exception {
        cameraRoom();
        film(0);
        back("a quick film of the back camera");
        other();
        moves("the front camera's picture moves");
        film(0);
        back("a quick film of the front camera");
    }

    @Test public void b_aSlowFilmOfTheFrontCamera() throws Exception {
        cameraRoom();
        other();
        moves("the front camera's picture moves");
        film(12_000);
        says();
        back("a slow film of the front camera");
    }

    /** By the phone's Home button, and back by the icon while the film still closes. */
    @Test public void c_leftAndBackWhileItCloses() throws Exception {
        cameraRoom();
        film(20_000);
        away();
        assertTrue("the film was closed too soon for this case", closes());
        says();
        back("left and back while it closed");
    }

    /** The film is closed while nobody looks. */
    @Test public void d_leftAndBackOnceItIsClosed() throws Exception {
        cameraRoom();
        film(6000);
        shell("input keyevent 3");
        until("the film is closed", 30_000, () -> !closes());
        sleep(3000);
        icon();
        back("back once it was closed");
    }

    @Test public void e_aSecondStop() throws Exception {
        cameraRoom();
        film(12_000);
        sleep(2000);
        rig.app.startService(new Intent(rig.app, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
        sleep(1000);
        assertTrue("the film was closed too soon for this case", closes());
        says();
        back("a second Stop");
    }

    /** Record while the film still closes: the recorder turns that press away and says why. The picture comes back all the same, and a press films. */
    @Test public void f_recordAgainRightAfter() throws Exception {
        cameraRoom();
        film(12_000);
        sleep(1500);
        hit(R.id.capture_record);
        until("it says that the last film is still being saved", 5000, () -> banner().contains(rig.app.getString(R.string.record_refused_still_saving)));
        assertTrue("the film was closed too soon for this case", closes());
        says();
        back("Record pressed while it closed");
        assertFalse("the press that was turned away films after all", prefs.isRecordingInProgress());
        hit(R.id.capture_record);
        until("the second take films", 30_000, () -> prefs.isRecordingInProgress() && clock() >= 3);
        assertFalse("Capture says that it saves, over a take that runs", main(() -> shown(byId(R.id.capture_saving))));
        moves("the picture moves during the second take");
        work = SlowFilmCaptureOpenTest.work();
        stopped = SystemClock.elapsedRealtime();
        stopByFinger();
        back("a second take");
    }

    @Test public void g_theOtherCameraWhileItCloses() throws Exception {
        cameraRoom();
        film(12_000);
        sleep(1500);
        other();
        assertTrue("the film was closed too soon for this case", closes());
        says();
        back("the other camera was chosen while it closed");
        assertTrue("the front camera stays chosen", prefs.getCameraSelection() == CameraType.FRONT);
    }

    /** A take of some seconds and its Stop; the storage holds its film up for so long. */
    private void film(long slow) throws Exception {
        moves("the picture moves before the take");
        hit(R.id.capture_record);
        until("filming", 30_000, () -> clock() >= 4);
        work = SlowFilmCaptureOpenTest.work();
        if (slow > 0) {
            FileLine line = SlowFilmCaptureOpenTest.line(SlowFilmCaptureOpenTest.get(work, "glRecordingPipeline"), 4);
            assertNotNull("the film's own file line", line);
            line.then(() -> SystemClock.sleep(slow));
        }
        stopped = SystemClock.elapsedRealtime();
        stopByFinger();
    }

    /** All the words of the banner that is up. */
    private static String banner() {
        return main(() -> {
            StringBuilder out = new StringBuilder();
            read(JoyBanner.showing(), out);
            return out.toString();
        });
    }

    private static void read(View v, StringBuilder out) {
        if (v instanceof TextView) out.append(((TextView) v).getText()).append('\n');
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) read(((ViewGroup) v).getChildAt(i), out);
    }

    private boolean closes() { return main(() -> (Boolean) SlowFilmCaptureOpenTest.get(work, "puttingAway")); }

    private void says() { until("Capture says that it saves", 5000, () -> shown(byId(R.id.capture_saving))); }

    private void other() {
        CameraType was = prefs.getCameraSelection();
        hit(R.id.capture_flip);
        until("the other camera", 10_000, () -> prefs.getCameraSelection() != was);
    }

    private void away() {
        shell("input keyevent 3");
        sleep(2000);
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        sleep(1000);
    }

    /** Nothing is touched: the film is closed, then the picture moves and nothing says any more that it saves. */
    private void back(String what) {
        until(what + ": the film is closed", 40_000, () -> !closes());
        long closed = SystemClock.elapsedRealtime();
        moves(what + ": the picture moves by itself");
        Log.i(TAG, "STILL PICTURE | " + what + " | film closed " + (closed - stopped) + " ms after Stop | the picture seen moving " + (SystemClock.elapsedRealtime() - closed) + " ms after that");
        rig.shot(shot("moves"));
        assertFalse(what + ": Capture still says that it saves", main(() -> shown(byId(R.id.capture_saving))));
    }
}
