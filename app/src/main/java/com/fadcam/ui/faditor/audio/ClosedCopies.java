package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;
import com.fadcam.ui.faditor.export.AacIndex;
import com.fadcam.ui.faditor.export.SoundHoles;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Cleaned copies from before 2027-01 of a film whose sound has holes (STU-cleanholes): the holes were closed, and all that was missing
 * stood as silence at the end, so the cleaned voice ran earlier and earlier. The silence is laid into the copy where it belongs; the
 * clean-up itself, a quarter of an hour's work for a long film, is not done again.
 *
 * <p>The new copy takes the old one's place under the same name, in one step and only when it is whole. So no project changes, no Undo
 * step is made, steps that name the copy still find it, and whoever shares it has it mended too. Whether a copy is right is written in
 * the file itself ({@link #MARK}), so a film that stops in the middle is begun again and none is filled twice.</p>
 */
public final class ClosedCopies {
    private static final String TAG = "ClosedCopies";
    /** In the tags of every copy whose holes are filled: new ones and mended ones. */
    static final String MARK = "JCholesfilled1";
    private static final int TAIL = 1 << 16;
    /** Room left where a file lies; a test sets another. */
    static java.util.function.ToLongFunction<File> free = File::getUsableSpace;

    public enum End { /** Nothing was wrong with it. */ RIGHT, MENDED, /** The phone is too full. */ NO_ROOM, FAILED }

    private ClosedCopies() {}

    /** Whether the copy says that its holes are filled. FFmpeg writes a film's tags last. */
    static boolean marked(@NonNull File copy) {
        try (RandomAccessFile f = new RandomAccessFile(copy, "r")) {
            byte[] tail = new byte[(int) Math.min(TAIL, f.length())];
            f.seek(f.length() - tail.length);
            f.readFully(tail);
            return new String(tail, StandardCharsets.ISO_8859_1).contains(MARK);
        } catch (Exception e) {
            return false;
        }
    }

    /** What FFmpeg is told. */
    @NonNull
    static String[] command(@NonNull File copy, @NonNull File to, @NonNull SoundHoles holes, long startMs, long endMs) {
        return new String[]{"-nostdin", "-v", "error", "-y", "-i", copy.getPath(), "-vn", "-af",
                holes.filling(startMs, endMs) + String.format(Locale.US, ",atrim=end=%.3f,asetpts=N/SR/TB", endMs / 1000.0),
                "-c:a", "aac", "-b:a", "192k", "-metadata", "comment=" + MARK, "-f", "mp4", to.getPath()};
    }

    /** Mends the copy of {@code film} at {@code path} if it has to be, and waits for whoever is at it, also in the export's own process. */
    @NonNull
    @WorkerThread
    public static End mend(@NonNull Context context, @NonNull String path, @NonNull Uri film) { return mend(context, path, film, () -> { }); }

    /** @param begins run once if there is something to do */
    @NonNull
    @WorkerThread
    static synchronized End mend(@NonNull Context context, @NonNull String path, @NonNull Uri film, @NonNull Runnable begins) {
        File copy = new File(path);
        CleanSpan span = CleanSpan.of(path);
        if (span == null || !copy.isFile() || marked(copy)) return End.RIGHT;
        SoundHoles holes = AacIndex.holes(context, film);
        if (holes == null || holes.of(span.startMs, span.endMs).none()) return End.RIGHT;
        // From before 2026-11-10: begins at 0 and lasts as long as the stretch. EarlyBakeRepair knows it by that and makes it anew.
        long lasts = BakedAudioCache.durationMs(copy);
        if (span.startMs > 60 && Math.abs(lasts - (span.endMs - span.startMs)) < Math.abs(lasts - span.endMs)) return End.RIGHT;
        begins.run();
        File lock = new File(copy.getParentFile(), "." + copy.getName() + ".lock");
        try (RandomAccessFile l = new RandomAccessFile(lock, "rw"); FileLock mine = l.getChannel().lock()) {
            if (marked(copy)) return End.MENDED;    // the other one has done it
            if (free.applyAsLong(copy.getParentFile()) < copy.length() * 5 / 4 + (32L << 20)) return End.NO_ROOM;
            File tmp = BakedAudioCache.outTmp(copy);
            long t0 = System.currentTimeMillis();
            FFmpegSession s = FFmpegKit.executeWithArguments(command(copy, tmp, holes, span.startMs, span.endMs));
            if (ReturnCode.isSuccess(s.getReturnCode()) && marked(tmp) && BakedAudioCache.validAudio(tmp, span.endMs)) {
                Files.move(tmp.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                FLog.i(TAG, String.format(Locale.US, "%s: %d holes, %.1f s laid in, in %d ms", copy.getName(), holes.count(),
                        holes.of(span.startMs, span.endMs).silenceMs() / 1000.0, System.currentTimeMillis() - t0));
                forget(context, copy);
                return End.MENDED;
            }
            tmp.delete();
            FLog.w(TAG, "could not fill " + copy.getName() + " (rc " + s.getReturnCode() + ")");
            return End.FAILED;
        } catch (Exception e) {
            FLog.w(TAG, "could not fill " + copy.getName(), e);
            return End.FAILED;
        } finally {
            lock.delete();
        }
    }

    /** What was read from the copy as it was: its index, its sound for scrubbing, the same turned backward. */
    private static void forget(Context context, File copy) {
        Uri uri = Uri.fromFile(copy);
        AacIndex.forget(uri);
        com.fadcam.ui.faditor.waveform.PcmSidecar.forget(context, uri);
        String base = copy.getName().replace(".m4a", "") + "-rev-";
        File[] turned = copy.getParentFile().listFiles((d, n) -> n.startsWith(base));
        if (turned != null) for (File f : turned) f.delete();
    }
}
