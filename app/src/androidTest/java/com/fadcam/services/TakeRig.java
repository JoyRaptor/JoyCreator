package com.fadcam.services;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.media.FilmWatch;
import com.fadcam.media.MicReader;
import com.fadcam.media.RecorderSays;

import org.junit.Assume;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Starts and stops the two real recorders on a throwaway emulator and looks into what they filmed. */
final class TakeRig {
    final Instrumentation ins = InstrumentationRegistry.getInstrumentation();
    final Context app = ins.getTargetContext().getApplicationContext();
    final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final boolean wantsSound = prefs.isRecordAudioEnabled();
    private final String screenSound = prefs.getScreenRecordingAudioSource();
    private final boolean screenMuted = prefs.isScreenRecordingMuted();
    private final Set<File> before;
    /** Ours unless the test says otherwise; checked when the test is over. */
    final RecorderChoice recorder;
    /** False on a real phone: nothing of the phone itself is changed there. */
    final boolean emulator = Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish");

    TakeRig() {
        Assume.assumeTrue("SKIPPED: emulators, or a phone asked with phoneTakes", emulator
                || "true".equals(InstrumentationRegistry.getArguments().getString("phoneTakes")));
        if (emulator) for (String p : new String[]{"CAMERA", "RECORD_AUDIO"}) {
            ins.getUiAutomation().grantRuntimePermission(app.getPackageName(), "android.permission." + p);
        }
        recorder = new RecorderChoice(app);     // after the line above: a real phone's own choice is not touched
        before = videos();
        MicReader.forTest = MicReader.NORMAL;
        MicReader.reopenedForTest = 0;
        FilmWatch.filmlessForTest.set(0);
        RecorderSays.saidForTest.clear();
        sound(true);
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
    }

    void sound(boolean on) {
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_RECORD_AUDIO, on).commit();
    }

    void back() {
        MicReader.forTest = MicReader.NORMAL;
        FilmWatch.filmlessForTest.set(0);
        app.stopService(new Intent(app, RecordingService.class));
        app.stopService(new Intent(app, com.fadcam.fadrec.services.ScreenRecordingService.class));
        prefs.setRecordingInProgress(false);
        sound(wantsSound);
        prefs.setScreenRecordingAudioSource(screenSound);
        prefs.setScreenRecordingMuted(screenMuted);
        SystemClock.sleep(3000);
        for (File f : fresh()) f.delete();      // only what this test filmed
        recorder.back();
    }

    void camera(boolean on) {
        Intent i = new Intent(app, RecordingService.class)
                .setAction(on ? Constants.INTENT_ACTION_START_RECORDING : Constants.INTENT_ACTION_STOP_RECORDING);
        if (on) ContextCompat.startForegroundService(app, i);
        else app.startService(i);
    }

    /** The app's own consent screen; with the permission set beforehand it answers itself. */
    void screen(boolean on) {
        if (!on) {
            new MediaProjectionHelper(app).stopScreenRecording();
            return;
        }
        shell("appops set " + app.getPackageName() + " PROJECT_MEDIA allow");
        screenUnasked();
    }

    /** The same door, without an answer given beforehand. */
    void screenUnasked() {
        app.startActivity(new Intent(app, com.fadcam.fadrec.ui.TransparentPermissionActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(com.fadcam.fadrec.ui.TransparentPermissionActivity.EXTRA_START_HERE, true));
    }

    boolean said(int words) { return RecorderSays.saidForTest.contains(words); }

    String heard() {
        StringBuilder s = new StringBuilder();
        for (int w : RecorderSays.saidForTest) s.append(app.getResources().getResourceEntryName(w)).append(' ');
        return s.length() == 0 ? "nothing" : s.toString().trim();
    }

    /** The newest take of this test, or null. */
    File take() {
        File last = null;
        for (File f : fresh()) if (last == null || f.lastModified() > last.lastModified()) last = f;
        return last;
    }

    /** {pictures or pieces of sound, where the last one is in seconds}; {0, 0} when there is no such track. */
    static double[] track(File f, String kind) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith(kind)) continue;
                x.selectTrack(i);
                int n = 0;
                long last = 0;
                do {
                    if (x.getSampleTime() < 0) break;
                    n++;
                    last = Math.max(last, x.getSampleTime());
                } while (x.advance());
                return new double[]{n, last / 1e6};
            }
            return new double[]{0, 0};
        } finally {
            x.release();
        }
    }

    Set<File> fresh() {
        Set<File> now = videos();
        now.removeAll(before);
        return now;
    }

    void shell(String line) {
        try (ParcelFileDescriptor.AutoCloseInputStream in =
                     new ParcelFileDescriptor.AutoCloseInputStream(ins.getUiAutomation().executeShellCommand(line))) {
            while (in.read() >= 0) { /* until it is done */ }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private Set<File> videos() {
        Set<File> out = new HashSet<>();
        walk(app.getExternalFilesDir(null), out);
        walk(app.getFilesDir(), out);
        return out;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
