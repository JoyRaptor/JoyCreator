package cc.joycreator.sound;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;

/**
 * A film's sound as a file of its own, the very same sound: nothing is decoded. Projects point at these files, so they
 * lie with the app's own files, which Android never clears away.
 */
public final class SoundCopy {
    private static final String TAG = "SoundCopy";

    private SoundCopy() {}

    /** Null when the film has no sound, or none that can be copied. */
    @WorkerThread
    @Nullable
    public static File of(@NonNull Context c, @NonNull Uri film) throws InterruptedIOException {
        return of(c, film, "audio_" + System.currentTimeMillis());
    }

    /** A name as a file can have it. */
    @NonNull
    public static String fileName(@NonNull String called) {
        String s = called.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (s.length() > 60) s = s.substring(0, Character.isHighSurrogate(s.charAt(59)) ? 59 : 60).trim();
        return s.isEmpty() || s.startsWith(".") ? "audio" + s : s;
    }

    /** The same under a name a person knows: lists of sounds show it. */
    @WorkerThread
    @Nullable
    public static File of(@NonNull Context c, @NonNull Uri film, @NonNull String called) throws InterruptedIOException {
        File dir = new File(c.getFilesDir(), "faditor_audio");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        String name = fileName(called);
        File out = new File(dir, name + ".m4a");
        for (int n = 2; out.exists(); n++) out = new File(dir, name + "_" + n + ".m4a");
        try {
            if (copy(c, film, out)) return out;
        } catch (InterruptedIOException e) {
            out.delete();
            throw e;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "a film's sound could not be copied", e);
        }
        out.delete();
        return null;
    }

    /** Whether the film has any sound in it at all: a silent film is no failure. */
    @WorkerThread
    public static boolean hasSound(@NonNull Context c, @NonNull Uri film) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(c, film, null);
            return SoundDecoder.pick(x) != null;
        } catch (IOException | RuntimeException e) {
            return false;
        } finally {
            x.release();
        }
    }

    /** How long a copy is; 0 when the file does not say. */
    @WorkerThread
    public static long lengthMs(@NonNull File sound) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(sound.getPath());
            MediaFormat track = SoundDecoder.pick(x);
            return track != null && track.containsKey(MediaFormat.KEY_DURATION) ? track.getLong(MediaFormat.KEY_DURATION) / 1000 : 0;
        } catch (IOException | RuntimeException e) {
            return 0;
        } finally {
            x.release();
        }
    }

    private static boolean copy(Context c, Uri film, File out) throws IOException {
        MediaExtractor x = new MediaExtractor();
        MediaMuxer to = null;
        try {
            x.setDataSource(c, film, null);
            MediaFormat track = SoundDecoder.pick(x);
            if (track == null) return false;
            to = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int sound = to.addTrack(track);
            to.start();
            int most = track.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) ? track.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 0;
            ByteBuffer b = ByteBuffer.allocate(Math.max(256 * 1024, most));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean any = false;
            for (int size; (size = x.readSampleData(b, 0)) >= 0; x.advance(), any = true) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("not wanted any more");
                info.set(0, size, x.getSampleTime(), MediaCodec.BUFFER_FLAG_KEY_FRAME);
                to.writeSampleData(sound, b, info);
            }
            if (any) to.stop();
            return any;
        } finally {
            if (to != null) to.release();
            x.release();
        }
    }
}
