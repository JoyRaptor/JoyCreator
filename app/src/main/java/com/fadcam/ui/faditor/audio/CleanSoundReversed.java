package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.ui.faditor.export.ReversedSegmentCache;
import com.fadcam.ui.faditor.model.Clip;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AUD-1c: the clean copy of a ping-pong clip's backward legs. A backward leg plays the baked reversed picture file of
 * {@code [in, out]} (ReversedSegmentCache: file time t = source time out - t); its sound must be the clean copy read
 * backward over the same span, or a cleaned clip would get its noise back on every other pass. This writes exactly
 * that: {@code [in, out]} of the clean copy, reversed, so file time t = clean copy at source time out - t, the same
 * mapping as the picture.
 *
 * <p>The file sits beside the clean copy (the project's {@code audio_baked/}), named by the span, and is made once.
 * The export makes it synchronously while it prepares (as it does the reversed picture); the preview asks for it
 * in the background and plays the file's own sound on a backward leg until it exists.</p>
 */
public final class CleanSoundReversed {

    private static final String TAG = "CleanSoundReversed";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String, Boolean> MAKING = new ConcurrentHashMap<>();

    private CleanSoundReversed() {}

    /** Where the reversed clean copy of {@code [in, out]} of {@code clean} lives (made or not). */
    @NonNull
    public static File fileFor(@NonNull String clean, long inMs, long outMs) {
        File f = new File(clean);
        String base = f.getName().endsWith(".m4a") ? f.getName().substring(0, f.getName().length() - 4) : f.getName();
        return new File(f.getParentFile(), base + "-rev-" + inMs + "-" + outMs + ".m4a");
    }

    /** The reversed clean copy for {@code clip}'s current span when it exists; null otherwise. */
    @Nullable
    public static String readyFor(@NonNull Clip clip) {
        String clean = clip.getCleanSoundFile();
        if (clean == null || !ReversedSegmentCache.canBake(clip.getInPointMs(), clip.getOutPointMs())) return null;
        File f = fileFor(clean, clip.getInPointMs(), clip.getOutPointMs());
        return f.isFile() && f.length() > 0 ? f.getAbsolutePath() : null;
    }

    /** Makes the reversed clean copy for {@code clip} (if it has a clean copy and is ping-pong); the path, or null. */
    @WorkerThread
    @Nullable
    public static String makeSync(@NonNull Clip clip) {
        String clean = clip.getCleanSoundFile();
        if (clean == null || clip.getLoopMode() != Clip.LOOP_MODE_PING_PONG) return null;
        long in = clip.getInPointMs();
        long out = clip.getOutPointMs();
        if (!ReversedSegmentCache.canBake(in, out) || !new File(clean).isFile()) return null;
        String ready = readyFor(clip);
        if (ready != null) return ready;
        File dst = fileFor(clean, in, out);
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp.m4a");
        String cmd = String.format(Locale.US,
                "-y -ss %.3f -to %.3f -i \"%s\" -vn -af areverse -c:a aac -b:a 192k \"%s\"",
                in / 1000.0, out / 1000.0, clean, tmp.getAbsolutePath());
        FFmpegSession s = FFmpegKit.execute(cmd);
        if (ReturnCode.isSuccess(s.getReturnCode()) && tmp.isFile() && tmp.length() > 0 && tmp.renameTo(dst)) {
            FLog.i(TAG, "made " + dst.getName());
            return dst.getAbsolutePath();
        }
        tmp.delete();
        FLog.w(TAG, "could not reverse the clean copy (rc " + s.getReturnCode() + ")");
        return null;
    }

    /** Makes it in the background (once per span) and runs {@code done} on that thread when a new file exists. */
    public static void makeAsync(@NonNull Clip clip, @Nullable Runnable done) {
        String clean = clip.getCleanSoundFile();
        if (clean == null || clip.getLoopMode() != Clip.LOOP_MODE_PING_PONG || readyFor(clip) != null) return;
        String key = fileFor(clean, clip.getInPointMs(), clip.getOutPointMs()).getAbsolutePath();
        if (MAKING.putIfAbsent(key, Boolean.TRUE) != null) return;
        Clip snapshot = new Clip(clip);
        IO.execute(() -> {
            try {
                if (makeSync(snapshot) != null && done != null) done.run();
            } finally {
                MAKING.remove(key);
            }
        });
    }
}
