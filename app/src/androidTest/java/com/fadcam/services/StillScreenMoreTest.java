package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.MediaCodec;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.ui.FloatingWebcamService;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Locale;

/**
 * CAP-stillscreen: what a kill leaves where no sound comes in though the screen does not stand quite still, where the sound broke on
 * the way, of our camera's film and of the webcam's. See {@link StillScreenTake}.
 */
@RunWith(AndroidJUnit4.class)
public class StillScreenMoreTest extends StillScreenTake {
    private static final double MOST_GONE = 6;
    private Boolean webcamWas;
    private int encodersWere = -1;

    @After public void webcamBack() throws Exception {
        if (webcamWas == null) return;
        t.rig.app.stopService(new Intent(t.rig.app, FloatingWebcamService.class));
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, webcamWas).commit();
        if (encodersWere != -1) encoders().setInt(null, encodersWere);
    }

    @Test public void oldPageBeingRead() throws Exception { page(true); }

    @Test public void oursPageBeingRead() throws Exception { page(false); }

    private void page(boolean old) throws Exception {
        begin(old, false, false);
        while (filmed() < 30) {
            again(old);
            SystemClock.sleep(200);
        }
        killed((old ? "old" : "ours") + ", 5 a second without sound", asItStands(), filmed());
    }

    @Test public void oldSoundBreaks() throws Exception { soundBreaks(true); }

    @Test public void oursSoundBreaks() throws Exception { soundBreaks(false); }

    private void soundBreaks(boolean old) throws Exception {
        begin(old, true, false);
        SystemClock.sleep(10_000);
        MediaCodec encoder = (MediaCodec) (old ? TakeTrouble.field(film, "audioEncoder")
                : TakeTrouble.field(TakeTrouble.field(film, "sound"), "encoder"));
        try {
            encoder.stop();
        } catch (IllegalStateException e) {     // the app's own threads were in it: it is broken all the same
            Log.i(TAG, "the encoder broke as it was stopped", e);
        }
        assertTrue("nobody was told", t.until(3, () -> t.heard("sound_stopped")));
        while (filmed() < 40) SystemClock.sleep(200);
        Kept k = asItStands();
        killed((old ? "old" : "ours") + ", the sound broke at 10 s", k, filmed());
        assertTrue("the sound before it is not there: " + k, k.soundTo > 5 && k.soundTo < 14);
    }

    @Test public void oursCameraWithoutSound() throws Exception {
        beginCamera(false, false);
        SystemClock.sleep(30_000);
        double ran = filmed();
        Kept k = asItStands();
        t.go(true, false);
        t.until(30, () -> !t.rig.prefs.isRecordingInProgress());
        SystemClock.sleep(3000);
        said("our camera without sound", k, ran);
    }

    @Test public void webcamBesideOld() throws Exception { webcam(true); }

    @Test public void webcamBesideOurs() throws Exception { webcam(false); }

    private void webcam(boolean old) throws Exception {
        t.rig.shell("appops set " + t.rig.app.getPackageName() + " SYSTEM_ALERT_WINDOW allow");
        webcamWas = t.rig.prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
        t.rig.prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, true).commit();
        DualEncoderCapabilityChecker.maxHardwareAvcEncoderInstances();
        encodersWere = encoders().getInt(null);
        encoders().setInt(null, 2);     // the emulator has none of hardware, and its own can do two
        t.rig.app.startForegroundService(new Intent(t.rig.app, FloatingWebcamService.class));
        assertTrue("no webcam", t.until(20, () -> FloatingWebcamService.isPlainWebcamActive() && FloatingWebcamService.getActivePreviewSize() != null));
        SystemClock.sleep(3000);
        begin(old, false, false);
        SystemClock.sleep(30_000);
        double ran = filmed();
        Kept cam = null, screen = null;
        int films = 0;
        for (File f : t.rig.fresh()) {
            films++;
            Kept k = asItStands(f);
            if (f.getName().toLowerCase(Locale.US).contains("webcam")) cam = k;
            else screen = k;
        }
        String beside = "the webcam beside " + (old ? "old" : "ours");
        Log.i(TAG, beside + ": its screen: " + screen);
        end();
        assertEquals("films: " + t.rig.fresh(), 2, films);
        said(beside, cam, ran);
        said("the screen of " + beside, screen, ran);
    }

    private static Field encoders() throws Exception {
        Field f = DualEncoderCapabilityChecker.class.getDeclaredField("cachedMaxInstances");
        f.setAccessible(true);
        return f;
    }

    private void killed(String what, Kept k, double ran) throws Exception {
        end();
        said(what, k, ran);
    }

    private void end() throws Exception {
        t.go(false, false);
        assertTrue("the take does not end", t.until(30, () -> !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(4000);
    }

    private static void said(String what, Kept k, double ran) {
        Log.i(TAG, String.format(Locale.US, "%s: after %.1f s a kill leaves %s", what, ran, k));
        assertTrue(String.format(Locale.US, "%s: of %.1f s of film a kill left %.1f s of picture", what, ran, k == null ? 0 : k.to), k != null && k.to > ran - MOST_GONE);
    }
}
