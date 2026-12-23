package com.fadcam.ui.faditor;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.fadcam.R;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * DEBUG BUILDS ONLY (AUD-late). What does the PREVIEW really play? Opens a project in the editor, presses Play and writes down
 * what comes out of the phone's own mixer (Android's playback capture, Android 10 and up), every lane and the film together.
 * tools/cloud/emulator/sound_sync.py hear says how far each lane was from the film, and where it was silent.
 *
 * <p>Android's "start capturing?" is not tapped: the test first runs {@code adb shell appops set com.fadcam.beta PROJECT_MEDIA allow}
 * and {@code pm grant ... RECORD_AUDIO}, and takes the first back afterwards.
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.faditor.HearProofActivity -e project_id ID --el ms 13000 [--ez one_mix true|false] [-e do cuts|scrub|undo|two]</pre>
 * {@code do cuts}: sounds are cut at the playhead while it plays, by the editor's own cut; nothing may be heard of it. {@code do
 * scrub}: it plays a little, is paused and moved to 5 s, and is recorded from the Play after that. {@code do undo}: three sounds
 * are cut while it plays, the cuts are taken back with the editor's own Undo, and it is recorded from the start.
 * {@code do two}: no project; two test sounds, each in an output of its own as the film and the lanes have, and the moment
 * Android says each is really heard. What the recording makes of it says how far the recording can be trusted.
 * {@code one_mix} plays the sound lanes that way for this run only; the setting is put back when it ends.
 * logcat HEARPROOF; the sound lands in the app's external files, hearproof/ID.pcm (48 kHz, 16 bit, mono).
 */
@RequiresApi(Build.VERSION_CODES.Q)
public final class HearProofActivity extends Activity {
    static final String TAG = "HEARPROOF";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT < 29) { Log.e(TAG, "FAIL needs Android 10"); finish(); return; }
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), 1);
    }

    @Override protected void onActivityResult(int request, int result, @Nullable Intent data) {
        if (result != RESULT_OK || data == null) { Log.e(TAG, "FAIL Android did not allow the capture"); finish(); return; }
        startForegroundService(new Intent(this, Ear.class).putExtra("yes", data).putExtra("project_id", getIntent().getStringExtra("project_id"))
                .putExtra("ms", getIntent().getLongExtra("ms", 13_000)).putExtra("do", getIntent().getStringExtra("do")).putExtra("one_mix", getIntent().hasExtra("one_mix") ? getIntent().getBooleanExtra("one_mix", false) ? 1 : 0 : getIntent().getBooleanExtra("automatic", false) ? 2 : -1));
        finish();
    }

    /** Listens for as long as the project plays. */
    public static final class Ear extends Service implements Application.ActivityLifecycleCallbacks {
        private final Handler main = new Handler(Looper.getMainLooper());
        private MediaProjection projection;
        private AudioRecord record;
        private volatile boolean on, keep = true;
        private String what = "";
        private boolean begun;
        private String id;
        private long ms;
        @Nullable private String was, then;

        @Nullable @Override public IBinder onBind(Intent i) { return null; }

        @Override public int onStartCommand(Intent i, int flags, int startId) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(TAG, "Sound test", NotificationManager.IMPORTANCE_LOW));
            startForeground(77_001, new Notification.Builder(this, TAG).setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Sound test").build(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            id = i.getStringExtra("project_id");
            ms = i.getLongExtra("ms", 13_000);
            what = String.valueOf(i.getStringExtra("do"));
            int mix = i.getIntExtra("one_mix", -1);
            if (mix >= 0) {
                was = com.fadcam.ui.faditor.audio.live.LiveLanesSetting.mode(this);
                com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(this, what.equals("switch") ? "off" : mix == 2 ? "auto" : mix == 1 ? "on" : "off");
                then = mix == 2 ? "auto" : mix == 1 ? "on" : "off";
            }
            try {
                projection = getSystemService(MediaProjectionManager.class).getMediaProjection(RESULT_OK, i.getParcelableExtra("yes"));
                projection.registerCallback(new MediaProjection.Callback() { }, main);
                record = new AudioRecord.Builder()
                        .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                        .setBufferSizeInBytes(48_000 * 2 * 2)
                        .setAudioPlaybackCaptureConfig(new AudioPlaybackCaptureConfiguration.Builder(projection)
                                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                                .addMatchingUid(getApplicationInfo().uid).build())
                        .build();
                record.startRecording();
            } catch (RuntimeException e) {
                Log.e(TAG, "FAIL could not listen: " + e, e);
                stopSelf();
                return START_NOT_STICKY;
            }
            on = true;
            new Thread(this::listen, "hearproof").start();
            if (what.equals("two")) {
                new Thread(() -> {
                    for (int k = 0; k < 10; k++) {
                        if (k == 5) keepAwake();
                        two(k);
                        android.os.SystemClock.sleep(k < 5 ? 4_500 : 500);   // after three seconds of nothing Android's mixer sleeps
                    }
                    on = false;
                    main.postDelayed(this::stopSelf, 1_500);
                }, "hearproof-two").start();
                return START_NOT_STICKY;
            }
            keepAwake();
            getApplication().registerActivityLifecycleCallbacks(this);
            startActivity(new Intent(this, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return START_NOT_STICKY;
        }

        /** A silent sound all along, so that the recorder is running before the first sound of the test comes. */
        private void keepAwake() {
            new Thread(() -> {
                android.media.AudioTrack t = track(250);
                t.play();
                short[] nothing = new short[4_800];
                while (on) t.write(nothing, 0, nothing.length);
                t.release();
            }, "hearproof-awake").start();
        }

        /** Two sweeps twice a second, a low and a high one, the second begun a while after the first. */
        private void two(int k) {
            android.media.AudioTrack low = track(250), high = track(120);
            Thread a = new Thread(() -> play(low, 600, 3_000)), b = new Thread(() -> play(high, 6_000, 9_000));
            a.start();
            android.os.SystemClock.sleep(400 + k * 37);
            b.start();
            android.os.SystemClock.sleep(2_600);
            long[] x = begun(low), y = begun(high);
            Log.i(TAG, "TWO " + k + " low " + x[0] + " high " + y[0] + " known " + (x[1] > 0 && y[1] > 0) + " recorder " + (k < 5 ? "asleep" : "awake"));
            try { a.join(); b.join(); } catch (InterruptedException ignored) { }
            low.release();
            high.release();
            android.os.SystemClock.sleep(1_000);
        }

        private static android.media.AudioTrack track(int ms) {
            return new android.media.AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setBufferSizeInBytes(48 * ms * 4).build();
        }

        private static void play(android.media.AudioTrack t, double from, double to) {
            short[] x = new short[24_000 * 2];
            for (int i = 0; i < 4_800; i++) {
                double s = i / 48_000.0, g = 0.4 * Math.sin(Math.PI * i / 4_800);
                x[i * 2] = x[i * 2 + 1] = (short) (32_000 * g * Math.sin(2 * Math.PI * (from * s + (to - from) * s * s / 0.2)));
            }
            t.play();
            for (int n = 0; n < 7; n++) t.write(x, 0, x.length);
            t.stop();
            android.os.SystemClock.sleep(400);
        }

        /** When its first sample was heard, in microseconds, and whether Android knows. */
        private static long[] begun(android.media.AudioTrack t) {
            android.media.AudioTimestamp s = new android.media.AudioTimestamp();
            return t.getTimestamp(s) && s.framePosition > 0 ? new long[]{s.nanoTime / 1000 - s.framePosition * 1_000_000 / 48_000, 1} : new long[]{0, 0};
        }

        private void listen() {
            File dir = new File(getExternalFilesDir(null), "hearproof");
            dir.mkdirs();
            short[] x = new short[480];
            ByteBuffer b = ByteBuffer.allocate(960).order(ByteOrder.LITTLE_ENDIAN);
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(new File(dir, id + ".pcm")), 1 << 20)) {
                while (on) {
                    int n = record.read(x, 0, x.length);
                    if (!keep) continue;
                    if (n < 0) { Log.e(TAG, "FAIL the capture stopped: " + n); break; }
                    b.clear();
                    b.asShortBuffer().put(x, 0, n);
                    out.write(b.array(), 0, n * 2);
                }
            } catch (IOException e) { Log.e(TAG, "FAIL " + e); }
            Log.i(TAG, "HEARPROOF DONE " + id);
        }

        @Override public void onActivityResumed(@NonNull Activity a) {
            if (begun || !(a instanceof FaditorEditorActivity)) return;
            begun = true;
            View play = a.findViewById(R.id.btn_play_pause);
            if (what.equals("scrub")) {
                keep = false;
                main.postDelayed(play::performClick, 3_000);
                main.postDelayed(play::performClick, 5_500);
                for (int k = 0; k <= 10; k++) { final long to = 9_000 - k * 400; main.postDelayed(() -> move(a, to), 6_000 + k * 60L); }
            }
            if (what.equals("undo")) {
                keep = false;
                main.postDelayed(play::performClick, 2_500);
                for (int k = 0; k < 3; k++) { final int lane = k; main.postDelayed(() -> cut(a, lane), 3_800 + k * 700L); }
                for (int k = 0; k < 3; k++) main.postDelayed(() -> undo(a), 6_000 + k * 500L);
                main.postDelayed(() -> move(a, 0), 7_500);
            }
            if (what.equals("switch")) {   // the same project: as before, then the other way, and at the end as before again
                keep = false;
                main.postDelayed(play::performClick, 2_500);
                main.postDelayed(() -> { play.performClick(); lanes(a); }, 5_000);
                main.postDelayed(() -> turn(a, then), 5_600);
                main.postDelayed(() -> move(a, 0), 6_600);
            }
            main.postDelayed(() -> { keep = true; Log.i(TAG, "PLAY"); play.performClick(); }, 8_000);
            if (what.equals("cuts")) for (int k = 0; k < 8; k++) { final int lane = k; main.postDelayed(() -> cut(a, lane), 9_500 + k * 1_100L); }
            main.postDelayed(() -> {
                play.performClick();
                on = false;
                lanes(a);
            }, 8_000 + ms);
            long more = what.equals("switch") ? 6_000 : 0;
            if (more > 0) {
                main.postDelayed(() -> turn(a, "off"), 9_000 + ms);
                main.postDelayed(play::performClick, 11_000 + ms);
                main.postDelayed(() -> { play.performClick(); lanes(a); }, 13_500 + ms);
            }
            main.postDelayed(() -> { a.finish(); stopSelf(); }, 10_000 + ms + more);
        }

        private static void lanes(Activity a) {
            Object live = field(a, "liveLanes");
            Log.i(TAG, "LANES " + (live instanceof com.fadcam.ui.faditor.audio.live.LiveLanes ? "one mix: " + ((com.fadcam.ui.faditor.audio.live.LiveLanes) live).report() : "a player for each piece"));
        }

        /** As the row in Studio's settings does it. */
        private static void turn(Activity a, String mode) {
            com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(a, mode);
            ((FaditorEditorActivity) a).laneSettingChanged();
        }

        /** The editor's own seek, as a finger on the ruler ends in. */
        private static void move(Object editor, long ms) {
            try {
                Object line = field(editor, "editorTimeline");
                line.getClass().getMethod("seekToTimelineMs", long.class).invoke(line, ms);
            } catch (ReflectiveOperationException e) { Log.e(TAG, "FAIL could not move: " + e); }
        }

        /** The editor's own cut, on one of the sounds under the playhead. */
        private static void cut(Object editor, int which) {
            try {
                com.fadcam.ui.faditor.model.Timeline t = ((com.fadcam.ui.faditor.model.FaditorProject) field(editor, "project")).getTimeline();
                Object line = field(editor, "editorTimeline");
                long at = (Long) line.getClass().getMethod("getPlayheadPositionMs").invoke(line);
                java.util.List<Integer> here = new java.util.ArrayList<>();
                for (int i = 0; i < t.getAudioClips().size(); i++) {
                    com.fadcam.ui.faditor.model.AudioClip c = t.getAudioClip(i);
                    if (at > c.getOffsetMs() + 500 && at < c.getEndOnTimelineMs() - 500) here.add(i);
                }
                if (here.isEmpty()) { Log.i(TAG, "no sound to cut at " + at); return; }
                java.lang.reflect.Method m = FaditorEditorActivity.class.getDeclaredMethod("splitAudioAtPlayhead", int.class);
                m.setAccessible(true);
                m.invoke(editor, here.get(which % here.size()));
                Log.i(TAG, "CUT at " + at);
            } catch (ReflectiveOperationException e) { Log.e(TAG, "FAIL could not cut: " + e); }
        }

        /** The editor's own Undo. */
        private static void undo(Object editor) {
            try {
                java.lang.reflect.Method m = FaditorEditorActivity.class.getDeclaredMethod("performUndo");
                m.setAccessible(true);
                m.invoke(editor);
                Log.i(TAG, "CUT taken back, sounds now " + ((com.fadcam.ui.faditor.model.FaditorProject) field(editor, "project")).getTimeline().getAudioClips().size());
            } catch (ReflectiveOperationException e) { Log.e(TAG, "FAIL could not undo: " + e); }
        }

        @Nullable private static Object field(Object of, String name) {
            try {
                java.lang.reflect.Field f = FaditorEditorActivity.class.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(of);
            } catch (ReflectiveOperationException e) { return null; }
        }

        @Override public void onDestroy() {
            on = false;
            if (was != null) com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(this, was);
            getApplication().unregisterActivityLifecycleCallbacks(this);
            main.removeCallbacksAndMessages(null);
            if (record != null) record.release();
            if (projection != null) projection.stop();
        }

        @Override public void onActivityCreated(@NonNull Activity a, Bundle b) { }
        @Override public void onActivityStarted(@NonNull Activity a) { }
        @Override public void onActivityPaused(@NonNull Activity a) { }
        @Override public void onActivityStopped(@NonNull Activity a) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        @Override public void onActivityDestroyed(@NonNull Activity a) { }
    }
}
