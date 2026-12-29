package com.fadcam.gadgets;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import cc.joycreator.stamp.RoomSound;

/**
 * Where the sound meter (P090) hears from. It never opens a microphone of its own while one is
 * already open:
 * <ul>
 *   <li>Recording: the recorder's own microphone. The recording pipeline hands each PCM read to
 *       {@link #onPcm}; nothing else is opened. With sound off for the recording, the meter says so.</li>
 *   <li>Camera picture only (no recording, so no recorder microphone): {@link RoomSound}, which the stamp's Noise line hears
 *       with too.</li>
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
        RoomSound.hold(c.getApplicationContext(), this);
    }

    void stop(@NonNull Context c) {
        RoomSound.drop(this);
        tapAtMs = 0L;
    }

    /** The shown dB (watermark scale), or -1 when there is no microphone to hear from. */
    float shownDb() {
        if (recording) {
            if (SystemClock.uptimeMillis() - tapAtMs > STALE_MS) return -1f;
            return SoundLevel.shownDb(tapDbfs);
        }
        return RoomSound.db();
    }
}
