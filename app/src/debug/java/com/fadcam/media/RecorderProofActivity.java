package com.fadcam.media;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Choreographer;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.services.RecordingService;
import com.fadcam.ui.faditor.audio.VoiceoverRecorder;

import java.io.File;

/**
 * DEBUG BUILDS ONLY (AUD-rec). Is a take of our own recorders in step? The whole screen flashes white and the phone clicks,
 * again and again, while one of our recorders films it; the phone's own clock says when each click was really heard
 * ({@link AudioTrack#getTimestamp}) and when each flash was asked for (SurfaceFlinger's own list says when it was shown:
 * {@code dumpsys SurfaceFlinger --latency}). tools/cloud/emulator/recorder_sync.py compares that with the file.
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.media.RecorderProofActivity -e what camera|screen|voice --ei seconds 30 [--ei every 1500] [-e sound microphone|internal]</pre>
 * The front camera sees the screen's light on the room. The screen recorder needs {@code appops set ... PROJECT_MEDIA allow}
 * first (HearProofActivity says how). It never touches the phone's volume. Settings it needs are put back at the end.
 * logcat RECPROOF; the voice recorder's file lands in the app's external files, recproof/.
 */
public final class RecorderProofActivity extends Activity {
    static final String TAG = "RECPROOF";
    private static final int RATE = 48_000, FLASH_MS = 200, LEAD_MS = 3_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private View light;
    private String what;
    private long lengthMs, everyMs;
    private volatile boolean on;
    private AudioTrack track;
    private SharedPreferences prefs;
    private String cameraWas, soundWas;
    private VoiceoverRecorder voice;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        what = String.valueOf(getIntent().getStringExtra("what"));
        lengthMs = getIntent().getIntExtra("seconds", 30) * 1000L;
        everyMs = getIntent().getIntExtra("every", 1500);
        prefs = SharedPreferencesManager.getInstance(this).sharedPreferences;
        light = new View(this);
        light.setBackgroundColor(Color.BLACK);
        setContentView(light);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 1f;
        getWindow().setAttributes(lp);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        light.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN);
        if ("screen".equals(what)) {
            soundWas = prefs.getString(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, null);
            String sound = getIntent().getStringExtra("sound");
            prefs.edit().putString(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, sound == null ? Constants.AUDIO_SOURCE_MIC : sound).commit();
            startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 1);
            return;
        }
        main.postDelayed(this::begin, 800);
    }

    @Override protected void onActivityResult(int request, int result, @Nullable Intent data) {
        if (result != RESULT_OK || data == null) { Log.e(TAG, "FAIL Android did not allow the capture"); finish(); return; }
        Intent i = new Intent(this, ScreenRecordingService.class).setAction(Constants.INTENT_ACTION_START_SCREEN_RECORDING)
                .putExtra("resultCode", result).putExtra("permissionData", data);
        if (data.getExtras() != null) i.putExtras(data.getExtras());
        main.postDelayed(() -> { ContextCompat.startForegroundService(this, i); run(); }, 800);
    }

    private void begin() {
        if ("camera".equals(what)) {
            cameraWas = prefs.getString(Constants.PREF_CAMERA_SELECTION, null);
            prefs.edit().putString(Constants.PREF_CAMERA_SELECTION, com.fadcam.CameraType.FRONT.toString()).commit();
            ContextCompat.startForegroundService(this, new Intent(this, RecordingService.class).setAction(Constants.INTENT_ACTION_START_RECORDING));
        } else if ("voice".equals(what)) {
            voice = new VoiceoverRecorder();
            long before = System.nanoTime();
            boolean ok = voice.start(this, 0);
            Log.i(TAG, "VOICE start asked " + before + " returned " + System.nanoTime() + " ok " + ok);
        } else { Log.e(TAG, "FAIL what?"); finish(); return; }
        run();
    }

    /** When each click is meant, in ms after the sound began: never twice the same gap, so it lines up in one way only. */
    private long at(int i) {
        long t = LEAD_MS;
        for (int k = 0; k < i; k++) t += everyMs + (k * 7919L + 13) % 11 * everyMs / 30;
        return t;
    }

    private void run() {
        on = true;
        Log.i(TAG, "RUN " + what + " " + lengthMs + " ms, clock " + System.nanoTime());
        new Thread(this::sound, "recproof").start();
    }

    private void sound() {
        int least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(least, RATE / 5 * 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
        // a click that is found again among other sounds: 30 ms gliding from 1 to 7 kHz
        short[] click = new short[RATE * 30 / 1000];
        for (int i = 0; i < click.length; i++) {
            double t = i / (double) RATE, u = i / (double) click.length;
            click[i] = (short) (28_000 * Math.sin(Math.PI * u) * Math.sin(2 * Math.PI * (1000 * t + 6000 / 0.03 * t * t / 2)));
        }
        track.play();
        short[] block = new short[RATE / 100];
        long written = 0, said = 0;
        int next = 0;
        AudioTimestamp s = new AudioTimestamp();
        while (on && written < lengthMs * RATE / 1000) {
            java.util.Arrays.fill(block, (short) 0);
            for (int i = Math.max(0, next - 1); at(i) * RATE / 1000 < written + block.length; i++) {
                long from = at(i) * RATE / 1000;
                for (int k = 0; k < block.length; k++) {
                    long p = written + k - from;
                    if (p >= 0 && p < click.length) block[k] = click[(int) p];
                }
                if (i == next) next++;
            }
            track.write(block, 0, block.length);
            written += block.length;
            if (written - said >= RATE / 2 && track.getTimestamp(s) && s.framePosition > 0) {
                said = written;
                Log.i(TAG, "HEARD frame " + s.framePosition + " at " + s.nanoTime);
                if (said == written && s.framePosition < 3L * RATE) flashes(s.nanoTime - s.framePosition * 1_000_000_000L / RATE);
            }
        }
        for (int i = 0; at(i) < lengthMs - 200; i++) Log.i(TAG, "CLICK " + i + " frame " + at(i) * RATE / 1000);
        main.postDelayed(this::end, 1500);
    }

    private boolean planned;

    /** Every flash is asked for so that it is shown about when its click is heard. */
    private void flashes(long soundZeroNanos) {
        if (planned) return;
        planned = true;
        for (int i = 0; at(i) < lengthMs - 200; i++) {
            final int n = i;
            long when = soundZeroNanos / 1_000_000 + at(i) - System.nanoTime() / 1_000_000 - 30;
            main.postDelayed(() -> show(n, Color.WHITE), Math.max(0, when));
            main.postDelayed(() -> show(n, Color.BLACK), Math.max(0, when) + FLASH_MS);
        }
    }

    private void show(int i, int colour) {
        if (!on) return;
        Choreographer.getInstance().postFrameCallback(t -> {
            light.setBackgroundColor(colour);
            Log.i(TAG, (colour == Color.WHITE ? "FLASH " : "DARK ") + i + " frame time " + t);
        });
    }

    private void end() {
        if (!on) return;
        on = false;
        Log.i(TAG, "SHOWN ask SurfaceFlinger now");   // the window is still there: its list of shown frames can be read
        if ("camera".equals(what)) startService(new Intent(this, RecordingService.class).setAction(Constants.INTENT_ACTION_STOP_RECORDING));
        else if ("screen".equals(what)) startService(new Intent(this, ScreenRecordingService.class).setAction(Constants.INTENT_ACTION_STOP_SCREEN_RECORDING));
        else if (voice != null) {
            File f = voice.stop(), dir = new File(getExternalFilesDir(null), "recproof");
            dir.mkdirs();
            File to = new File(dir, "TEST-voice.wav");
            try (java.io.InputStream in = new java.io.FileInputStream(f); java.io.OutputStream out = new java.io.FileOutputStream(to)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                f.delete();
                Log.i(TAG, "VOICE file " + to);
            } catch (Exception e) { Log.e(TAG, "FAIL voice file", e); }
        }
        main.postDelayed(() -> { putBack(); Log.i(TAG, "RECPROOF DONE"); finish(); }, 6000);
    }

    private void putBack() {
        if (track != null) { try { track.release(); } catch (RuntimeException ignored) { } track = null; }
        if ("camera".equals(what)) set(Constants.PREF_CAMERA_SELECTION, cameraWas);
        if ("screen".equals(what)) set(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, soundWas);
    }

    private void set(@NonNull String key, @Nullable String was) {
        if (was == null) prefs.edit().remove(key).commit(); else prefs.edit().putString(key, was).commit();
    }

    @Override protected void onDestroy() {
        if (on) { on = false; putBack(); }
        super.onDestroy();
    }
}
