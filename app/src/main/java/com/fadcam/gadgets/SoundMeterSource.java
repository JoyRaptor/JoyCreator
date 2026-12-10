package com.fadcam.gadgets;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.audio.NoiseMonitor;

/**
 * Where the sound meter (P090) hears from. It never opens a microphone of its own while one is
 * already open:
 * <ul>
 *   <li>Recording: the recorder's own microphone. The recording pipeline hands each PCM read to
 *       {@link #onPcm}; nothing else is opened. With sound off for the recording, the meter says so.</li>
 *   <li>Camera picture only (no recording, so no recorder microphone): the app's existing
 *       {@link NoiseMonitor}, the one the watermark's Noise line uses. If it is already running it
 *       is only read; if the meter started it, the meter stops it again.</li>
 * </ul>
 */
final class SoundMeterSource {

    /** The recorder's microphone counts as gone after this long without a read. */
    private static final long STALE_MS = 1500;
    /** At most this often is a read measured (reads come every ~40 ms while the meter is on). */
    private static final long MEASURE_EVERY_MS = 60;

    private volatile boolean recording;
    private volatile float tapDbfs = SoundLevel.FLOOR_DBFS;
    private volatile long tapAtMs;
    private boolean ownsMonitor;

    /** Audio thread, recording only. Cheap: one pass over the read. */
    void onPcm(byte[] pcm, int length) {
        long now = SystemClock.uptimeMillis();
        if (now - tapAtMs < MEASURE_EVERY_MS) return;
        tapDbfs = SoundLevel.rmsDbfs(pcm, length);
        tapAtMs = now;
    }

    void start(@NonNull Context c, boolean recording) {
        this.recording = recording;
        if (recording) return;
        NoiseMonitor nm = NoiseMonitor.getInstance();
        if (nm.isRunning()) return;
        ownsMonitor = nm.start(c.getApplicationContext());
    }

    void stop(@NonNull Context c) {
        if (ownsMonitor) {
            ownsMonitor = false;
            // The watermark's Noise line may have come to rely on it meanwhile; then it stays.
            boolean watermarkWants = false;
            try {
                watermarkWants = com.fadcam.SharedPreferencesManager.getInstance(c).isNoiseEnabled();
            } catch (Exception ignored) {
            }
            if (!watermarkWants) NoiseMonitor.getInstance().stop();
        }
        tapAtMs = 0L;
    }

    /** The shown dB (watermark scale), or -1 when there is no microphone to hear from. */
    float shownDb() {
        if (recording) {
            if (SystemClock.uptimeMillis() - tapAtMs > STALE_MS) return -1f;
            return SoundLevel.shownDb(tapDbfs);
        }
        NoiseMonitor nm = NoiseMonitor.getInstance();
        if (!nm.isRunning()) return -1f;
        return (float) nm.getCurrentDb();
    }
}
