package cc.joycreator.film;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.Os;
import android.system.StructStat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.library.VideoLengths;

import java.io.File;
import java.util.function.ToLongFunction;

/**
 * A film's length that a clip may be shortened by (CAP-lengthlie). Our own reading was wrong for some recordings, and Studio
 * cut clips by it without a word: so a second reader that knows nothing of the first has to say the same, about a film that
 * nobody is writing, and in good time. In every other case the answer is 0 and the clip stays as it is.
 */
public final class SureFilmLength {
    /** Tests only: the second reader. */
    @Nullable public static volatile ToLongFunction<Uri> secondForTest;

    private SureFilmLength() {}

    /**
     * @param first what the first reader said, and {@code askedAt} when it was asked, by {@link SystemClock#elapsedRealtime}
     * @return the film's length, or 0: leave the clip alone
     */
    @WorkerThread
    public static long of(@NonNull Context c, @Nullable File file, @NonNull Uri film, long first, long askedAt) {
        Uri at = file != null ? Uri.fromFile(file) : film;
        long[] was = seen(c, at);
        long second = second(c, file, at);
        long[] is = seen(c, at);
        boolean quiet = TwoReadings.quiet(was, is, System.currentTimeMillis());
        long took = SystemClock.elapsedRealtime() - askedAt, sure = TwoReadings.agreed(first, second, quiet, took);
        FLog.i("SureFilmLength", "read as " + first + " ms and as " + second + " ms, " + (quiet ? "at rest" : "gone or changing") + ", in " + took + " ms: "
                + (sure > 0 ? sure + " ms it is" : "not sure, nothing is cut"));
        return sure;
    }

    private static long second(Context c, @Nullable File file, Uri at) {
        ToLongFunction<Uri> test = secondForTest;
        if (test != null) return test.applyAsLong(at);
        // Android's own reader answers where FFprobe does not run; of a film in pieces what it says is often wrong.
        try {
            if (!VideoLengths.ffprobeRuns() && (file != null ? RawFilm.inPieces(file) : new RawFilm(c).inPieces(at))) return 0;
        } catch (RuntimeException e) {
            return 0;
        }
        return VideoLengths.probe(c, at);
    }

    /** Its size, and when it last changed; null when it cannot be opened. */
    @Nullable
    private static long[] seen(Context c, Uri at) {
        try (ParcelFileDescriptor fd = "file".equals(at.getScheme()) && at.getPath() != null
                ? ParcelFileDescriptor.open(new File(at.getPath()), ParcelFileDescriptor.MODE_READ_ONLY) : c.getContentResolver().openFileDescriptor(at, "r")) {
            if (fd == null) return null;
            StructStat s = Os.fstat(fd.getFileDescriptor());
            return new long[]{s.st_size, s.st_mtime * 1000};
        } catch (Exception e) {
            return null;
        }
    }
}
