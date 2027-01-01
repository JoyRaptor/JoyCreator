package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.ui.faditor.export.SoundHoles;

import java.io.File;
import java.util.Locale;

/**
 * A cleaned copy from before 2027-01 of a film whose sound has holes (STU-cleanholes): the holes were closed, and all that was missing
 * stood as silence at the end, so the cleaned voice ran earlier and earlier. The silence is laid into a second copy where it belongs;
 * the clean-up itself, a quarter of an hour's work for a long film, is not done again. The old copy stays.
 */
final class ClosedCopy {
    private static final String TAG = "ClosedCopy";
    /** Room left where a file lies; a test sets another. */
    static java.util.function.ToLongFunction<File> free = File::getUsableSpace;

    enum End { MADE, /** The phone is too full. */ NO_ROOM, FAILED }

    private ClosedCopy() {}

    /** What FFmpeg is told. */
    @NonNull
    static String[] command(@NonNull File old, @NonNull File to, @NonNull SoundHoles holes, long startMs, long endMs) {
        return new String[]{"-nostdin", "-v", "error", "-y", "-i", old.getPath(), "-vn", "-af",
                holes.filling(startMs, endMs) + String.format(Locale.US, ",atrim=end=%.3f,asetpts=N/SR/TB", endMs / 1000.0),
                "-c:a", "aac", "-b:a", "192k", "-f", "mp4", to.getPath()};
    }

    /** Makes {@code to} from {@code old}, which holds {@code startMs} to {@code endMs} of the film. It has its name only when it is whole. */
    @NonNull
    @WorkerThread
    static End fill(@NonNull File old, @NonNull File to, @NonNull SoundHoles holes, long startMs, long endMs) {
        if (free.applyAsLong(old.getParentFile()) < old.length() * 5 / 4 + (32L << 20)) return End.NO_ROOM;
        File tmp = BakedAudioCache.outTmp(to);
        long t0 = System.currentTimeMillis();
        try {
            FFmpegSession s = FFmpegKit.executeWithArguments(command(old, tmp, holes, startMs, endMs));
            if (ReturnCode.isSuccess(s.getReturnCode()) && BakedAudioCache.validAudio(tmp, endMs) && tmp.renameTo(to)) {
                FLog.i(TAG, String.format(Locale.US, "%s from %s: %.1f s of silence laid in, in %d ms", to.getName(), old.getName(),
                        holes.of(startMs, endMs).silenceMs() / 1000.0, System.currentTimeMillis() - t0));
                return End.MADE;
            }
            FLog.w(TAG, "could not fill " + old.getName() + " (rc " + s.getReturnCode() + ")");
        } catch (RuntimeException e) {
            FLog.w(TAG, "could not fill " + old.getName(), e);
        }
        tmp.delete();
        return End.FAILED;
    }
}