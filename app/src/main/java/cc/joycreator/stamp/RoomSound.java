package cc.joycreator.stamp;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.gadgets.SoundLevel;

import java.util.HashSet;
import java.util.Set;

/** How loud it is around the phone. One microphone for all who want to know, let go of when the last of them leaves. */
public final class RoomSound {

    private static final String TAG = "RoomSound";
    private static final int RATE = 44_100, HEAR = AudioFormat.CHANNEL_IN_MONO, BITS = AudioFormat.ENCODING_PCM_16BIT;

    private static final Set<Object> WHO = new HashSet<>();
    private static volatile AudioRecord mic;
    private static volatile float db = -1f;

    private RoomSound() { }

    /** @return false when there is no microphone to hear with */
    @SuppressLint("MissingPermission")
    public static synchronized boolean hold(@NonNull Context c, @NonNull Object who) {
        if (mic == null) {
            if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
            AudioRecord r = null;
            try {
                int size = Math.max(RATE / 5, AudioRecord.getMinBufferSize(RATE, HEAR, BITS));       // a tenth of a second
                r = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, HEAR, BITS, 2 * size);
                r.startRecording();
                if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("not listening");
                AudioRecord open = mic = r;
                new Thread(() -> listen(open, new byte[size]), "room-sound").start();
            } catch (RuntimeException e) {
                FLog.w(TAG, "the microphone would not open: " + e);
                if (r != null) r.release();
                return false;
            }
        }
        WHO.add(who);
        return true;
    }

    public static synchronized void drop(@NonNull Object who) {
        if (!WHO.remove(who) || !WHO.isEmpty()) return;
        mic = null;             // its listener sees that, and closes it
        db = -1f;
    }

    private static void listen(AudioRecord from, byte[] room) {
        while (mic == from) {
            int n = from.read(room, 0, room.length);
            if (n < 0) break;
            if (mic == from) db = SoundLevel.shownDb(SoundLevel.rmsDbfs(room, n));
        }
        synchronized (RoomSound.class) {
            if (mic == from) {              // taken away from us
                mic = null;
                db = -1f;
                WHO.clear();
            }
        }
        try {
            from.stop();
        } catch (IllegalStateException ignored) { }
        from.release();
    }

    /** On the sound meter's scale; below 0: nothing heard yet. */
    public static float db() { return db; }
}
