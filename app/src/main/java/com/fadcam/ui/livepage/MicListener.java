package com.fadcam.ui.livepage;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.Microphone;

/**
 * Listens as the next take will, for a page that shows the sound: the same microphone, opened the same way. Keeps the
 * last seconds so they can be heard. Nothing is written anywhere. Main thread only, but for the reading itself.
 */
final class MicListener {

    interface Host {
        /** Peak of the last moment, 0..1 of full scale; about 25 a second. */
        void onLevel(float peak);
        /** Opened, lost or refused. */
        void onState();
    }

    static final int KEPT_S = 5;
    private static final String TAG = "MicListener";
    private static final long NOTHING_MS = 1500L;

    private final Context app;
    private final Host host;
    private final SharedPreferencesManager prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private Run run;
    @Nullable private AudioTrack playing;
    private boolean silent;

    MicListener(@NonNull Context c, @NonNull Host host) {
        app = c.getApplicationContext();
        this.host = host;
        prefs = SharedPreferencesManager.getInstance(app);
    }

    boolean allowed() {
        return ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    boolean listening() {
        return run != null;
    }

    /** It is open and gives nothing: something else has it, or it is switched off. */
    boolean gives() {
        return !silent;
    }

    void start() {
        if (run != null || !allowed()) return;
        silent = false;
        run = new Run(Microphone.chosen(app), prefs.getAudioSamplingRate());
        run.start();
        host.onState();
    }

    void stop() {
        stopPlaying();
        Run r = run;
        run = null;
        if (r != null) r.on = false;
    }

    /** Another microphone or another way of listening. */
    void again() {
        if (run == null) return;
        stop();
        start();
    }

    // ── hearing it ──────────────────────────────────────────────────────────

    boolean playing() {
        return playing != null;
    }

    void play() {
        Run r = run;
        if (r == null || playing != null) return;
        byte[] pcm = r.kept();
        if (pcm.length < r.rate / 2) return;
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(r.rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length).build();
            t.write(pcm, 0, pcm.length);
            t.play();
            playing = t;
            r.hold = true;      // the speaker is not what should be kept next
            main.postDelayed(this::stopPlaying, pcm.length / 4 * 1000L / r.rate + 150L);
        } catch (RuntimeException e) {
            FLog.w(TAG, "play: " + e);
        }
        host.onState();
    }

    void stopPlaying() {
        AudioTrack t = playing;
        if (t == null) return;
        playing = null;
        try {
            t.stop();
        } catch (IllegalStateException ignored) { }
        t.release();
        if (run != null) run.hold = false;
        host.onState();
    }

    private final class Run extends Thread {
        final int rate;
        @Nullable private final AudioDeviceInfo from;
        volatile boolean on = true, hold;
        private final byte[] ring;
        private int at;
        private boolean full;

        Run(@Nullable AudioDeviceInfo from, int rate) {
            super("MicListener");
            this.from = from;
            this.rate = rate;
            ring = new byte[rate * 4 * KEPT_S];
        }

        synchronized byte[] kept() {
            byte[] out = new byte[full ? ring.length : at];
            if (full) {
                System.arraycopy(ring, at, out, 0, ring.length - at);
                System.arraycopy(ring, 0, out, ring.length - at, at);
            } else {
                System.arraycopy(ring, 0, out, 0, at);
            }
            return out;
        }

        private synchronized void keep(byte[] b, int n) {
            int first = Math.min(n, ring.length - at);
            System.arraycopy(b, 0, ring, at, first);
            System.arraycopy(b, first, ring, 0, n - first);
            if (at + n >= ring.length) full = true;
            at = (at + n) % ring.length;
        }

        @Override public void run() {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            boolean line = Microphone.bluetooth(from) && am != null;
            AudioRecord mic = null;
            try {
                if (line) {
                    am.startBluetoothSco();
                    am.setBluetoothScoOn(true);
                }
                mic = Microphone.open(app, rate, 2, from, from != null);
                mic.startRecording();
                byte[] b = new byte[rate / 25 * 4];
                long heard = SystemClock.elapsedRealtime();
                while (on) {
                    int n = mic.read(b, 0, b.length, AudioRecord.READ_NON_BLOCKING);
                    int peak = 0;
                    for (int i = 0; i + 1 < n; i += 2) peak = Math.max(peak, Math.abs((short) (b[i] & 255 | b[i + 1] << 8)));
                    long now = SystemClock.elapsedRealtime();
                    if (peak > 0) heard = now;          // a room is never perfectly still; zeros are a microphone switched off
                    tell(now - heard > NOTHING_MS);
                    if (n > 0 && !hold) {
                        keep(b, n);
                        float level = Math.min(1f, peak / 32767f);
                        main.post(() -> {
                            if (on) host.onLevel(level);
                        });
                    }
                    if (n < b.length) SystemClock.sleep(20);
                }
            } catch (RuntimeException e) {
                FLog.w(TAG, "listen: " + e);
                tell(true);
            } finally {
                if (mic != null) mic.release();
                if (line) {
                    am.setBluetoothScoOn(false);
                    am.stopBluetoothSco();
                }
            }
        }

        private void tell(boolean none) {
            if (none == silent) return;
            main.post(() -> {
                if (!on || silent == none) return;
                silent = none;
                host.onState();
            });
        }
    }
}
