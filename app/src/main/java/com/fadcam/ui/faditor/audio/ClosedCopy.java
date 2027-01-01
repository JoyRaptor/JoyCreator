package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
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
public final class ClosedCopy {
    private static final String TAG = "ClosedCopy";
    /** Room left where a file lies; a test sets another. */
    static java.util.function.ToLongFunction<File> free = File::getUsableSpace;

    public enum End { MADE, /** The phone is too full. */ NO_ROOM, FAILED }

    /** Who waits for a copy: hears how far it is, and may stop it. Both come off the main thread. */
    public interface Waits {
        /** 0 to 1. */
        void at(float done);
        boolean stopped();
    }

    private ClosedCopy() {}

    /** Where the right copy of {@code old} goes, and lies if it has been made: beside it. */
    @NonNull
    public static File right(@NonNull File old) {
        String n = old.getName(), un = "unlevelled-";
        return new File(old.getParentFile(), n.startsWith(un) ? un + CleanSpan.IN_TIME + n.substring(un.length()) : CleanSpan.IN_TIME + n);
    }

    /** The holes that are closed in the copy at {@code path}; null when it is right, is no such copy, or cannot be looked at. */
    @Nullable
    @WorkerThread
    public static SoundHoles closed(@NonNull Context context, @NonNull Uri film, @NonNull String path) {
        CleanSpan span = CleanSpan.of(path);
        if (span == null || CleanSpan.inTime(path) || !new File(path).isFile()) return null;
        SoundHoles holes = com.fadcam.ui.faditor.export.AacIndex.holes(context, film);
        return holes == null || holes.of(span.startMs, span.endMs).none() ? null : holes;
    }

    /** Whether a clip that plays {@code old} until {@code outMs} of the film runs early anywhere. */
    public static boolean early(@NonNull SoundHoles holes, @NonNull String old, long outMs) {
        CleanSpan span = CleanSpan.of(old);
        return span != null && !holes.of(span.startMs, Math.max(span.startMs + 1, Math.min(span.endMs, outMs))).none();
    }

    /** Makes the right copy of {@code old}, unless it lies there from an earlier time. */
    @NonNull
    @WorkerThread
    public static End make(@NonNull File old, @NonNull SoundHoles holes) { return make(old, holes, null); }

    /** Stopped, it says FAILED, and nothing is left of it. */
    @NonNull
    @WorkerThread
    public static End make(@NonNull File old, @NonNull SoundHoles holes, @Nullable Waits waits) {
        CleanSpan span = CleanSpan.of(old.getPath());
        File to = right(old);
        return span == null ? End.FAILED : to.isFile() && to.length() > 0 ? End.MADE : fill(old, to, holes, span.startMs, span.endMs, waits);
    }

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
    static End fill(@NonNull File old, @NonNull File to, @NonNull SoundHoles holes, long startMs, long endMs) { return fill(old, to, holes, startMs, endMs, null); }

    @NonNull
    @WorkerThread
    private static End fill(File old, File to, SoundHoles holes, long startMs, long endMs, @Nullable Waits waits) {
        if (free.applyAsLong(old.getParentFile()) < old.length() * 5 / 4 + (32L << 20)) return End.NO_ROOM;
        File tmp = BakedAudioCache.outTmp(to);
        long t0 = System.currentTimeMillis();
        try {
            long[] id = {0};
            FFmpegSession s = FFmpegSession.create(command(old, tmp, holes, startMs, endMs), null, null, stats -> {
                if (waits == null || stats == null) return;
                if (waits.stopped()) FFmpegKit.cancel(id[0]);
                else waits.at((float) Math.max(0, Math.min(1, (double) stats.getTime() / Math.max(1, endMs))));
            });
            id[0] = s.getSessionId();
            if (waits != null && waits.stopped()) return End.FAILED;
            FFmpegKitConfig.ffmpegExecute(s);
            if (waits != null && waits.stopped()) FLog.i(TAG, "stopped: " + to.getName());
            else if (ReturnCode.isSuccess(s.getReturnCode()) && BakedAudioCache.validAudio(tmp, endMs) && tmp.renameTo(to)) {
                FLog.i(TAG, String.format(Locale.US, "%s from %s: %.1f s of silence laid in, in %d ms", to.getName(), old.getName(),
                        holes.of(startMs, endMs).silenceMs() / 1000.0, System.currentTimeMillis() - t0));
                return End.MADE;
            } else FLog.w(TAG, "could not fill " + old.getName() + " (rc " + s.getReturnCode() + ")");
        } catch (RuntimeException e) {
            FLog.w(TAG, "could not fill " + old.getName(), e);
        }
        tmp.delete();
        return End.FAILED;
    }
}
