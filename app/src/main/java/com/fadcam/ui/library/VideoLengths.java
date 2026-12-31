package com.fadcam.ui.library;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.data.VideoIndexRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Running times on recording and video cards (REB-REC 12-10: "4:12 · 2h ago", what the classic Records
 * list showed and the Library did not).
 *
 * <p>A length comes from the recordings index's saved lengths first (the same ones the classic list
 * reads, so the two always agree). A video with none is measured once by FFprobe, in the Library's slow
 * pass after the first paint, and the answer is saved back to that index. FFprobe, not the platform's
 * MediaMetadataRetriever: our recordings are fragmented MP4, whose header length MMR reads wrong, and a
 * wrong length saved here would also show in the classic list. No answer means no length on the card.</p>
 */
public final class VideoLengths {

    private static final String TAG = "LibraryLengths";

    /** A measured file: its size when measured and the answer (-1 when FFprobe could not read it). */
    private static final class Tried {
        final long size;
        final long ms;
        Tried(long size, long ms) { this.size = size; this.ms = ms; }
    }

    /** Link to what this run measured. Lives as long as the app does. */
    private static final Map<String, Tried> TRIED = new ConcurrentHashMap<>();

    private static final boolean FFPROBE_RUNS = VideoLengthRule.ffprobeRuns(android.os.Build.SUPPORTED_ABIS);

    /** Whether FFprobe may be asked here ({@link VideoLengthRule#ffprobeRuns}); where not, Android's own reader is. */
    public static boolean ffprobeRuns() { return FFPROBE_RUNS; }

    private VideoLengths() {}

    /**
     * {@code items} with every running time already known filled in. Cards that gain one are copies
     * ({@link LibraryItem#withDuration}); the list and its items are never changed. Cheap, any thread.
     */
    @NonNull
    static List<LibraryItem> apply(@NonNull Context c, @NonNull List<LibraryItem> items) {
        VideoIndexRepository repo = repo(c);
        List<LibraryItem> out = new ArrayList<>(items.size());
        for (LibraryItem it : items) {
            long ms = it.isVideo() && it.uri != null && it.durationMs <= 0 ? known(repo, it) : -1L;
            out.add(ms > 0 ? it.withDuration(ms) : it);
        }
        return out;
    }

    /**
     * Measure every video whose length is not known yet. Slow (FFprobe opens each file): the Library's
     * reading thread only, after the cards are painted. Stops early once {@code wanted} says no.
     *
     * @return true when at least one new length was learned (worth painting again)
     */
    static boolean read(@NonNull Context c, @NonNull List<LibraryItem> items, @NonNull BooleanSupplier wanted) {
        VideoIndexRepository repo = repo(c);
        boolean learned = false;
        // Cards that show nothing first; then those whose saved length nobody knows the origin of.
        for (boolean silent : new boolean[]{true, false}) {
            for (LibraryItem it : items) {
                if (!wanted.getAsBoolean()) return learned;
                Tried t = it.uri == null ? null : TRIED.get(it.uri);
                boolean tried = t != null && t.size == it.size;
                boolean sure = it.durationMs > 0 || it.uri != null && repo != null && repo.isDurationOf(it.uri, it.size, it.modified);
                long now = System.currentTimeMillis();
                if (!VideoLengthRule.shouldMeasure(it.isVideo(), it.uri, sure, it.modified, now, tried)) continue;
                long before = known(repo, it);
                if (before <= 0 != silent) continue;
                long ms = VideoLengthRule.measure(new OnPhone(c, Uri.parse(it.uri)), it.size, now);
                if (ms == VideoLengthRule.NOT_YET || ms == VideoLengthRule.LIST_BEHIND) {
                    FLog.i(TAG, "still changing, not measured: " + it.name);
                    if (repo != null && ms == VideoLengthRule.LIST_BEHIND) repo.invalidateIndex();
                    continue;
                }
                TRIED.put(it.uri, new Tried(it.size, ms));
                if (ms <= 0) continue;
                learned |= ms != before;
                if (repo != null) repo.persistDurationToDb(it.uri, ms, it.size, it.modified);
            }
        }
        return learned;
    }

    private static long known(VideoIndexRepository repo, @NonNull LibraryItem it) {
        Tried t = TRIED.get(it.uri);
        if (t != null && t.size == it.size && t.ms > 0) return t.ms;
        if (repo == null) return -1L;
        return repo.getCachedDuration(it.uri, it.size, it.modified);
    }

    /** A film as the phone's storage knows it this moment. */
    private static final class OnPhone implements VideoLengthRule.Film {
        private final Context c;
        private final Uri uri;
        OnPhone(Context c, Uri uri) { this.c = c; this.uri = uri; }

        @Override public long size() {
            StructStat s = stat();
            return s == null ? -1L : s.st_size;
        }

        @Override public long modified() {
            StructStat s = stat();
            return s == null ? -1L : s.st_mtime * 1000L;
        }

        @Override public long probe() { return VideoLengths.probe(c, uri); }

        /** Null when it is no plain file here (an online folder), or gone. */
        private StructStat stat() {
            try {
                StructStat s;
                if ("file".equals(uri.getScheme())) {
                    s = Os.stat(uri.getPath());
                } else {
                    try (ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(uri, "r")) {
                        if (pfd == null) return null;
                        s = Os.fstat(pfd.getFileDescriptor());
                    }
                }
                return OsConstants.S_ISREG(s.st_mode) ? s : null;
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static VideoIndexRepository repo(@NonNull Context c) {
        try {
            return VideoIndexRepository.getInstance(c);
        } catch (Throwable e) {
            FLog.w(TAG, "recordings index unavailable", e);
            return null;
        }
    }

    /**
     * FFprobe's length in ms, or -1. A file link by its path; a content link through an open descriptor. Android's own answer
     * where FFprobe cannot run.
     */
    public static long probe(@NonNull Context c, @NonNull Uri u) {
        if (!FFPROBE_RUNS) return android(c, u);
        try {
            if ("file".equals(u.getScheme())) {
                return u.getPath() == null ? -1L : ffprobe(u.getPath());
            }
            if (!"content".equals(u.getScheme())) return -1L;
            try (ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(u, "r")) {
                return pfd == null ? -1L : ffprobe("/proc/self/fd/" + pfd.getFd());
            }
        } catch (Throwable e) {
            // gone, no permission any more, or not a video FFprobe can read: no length on the card
            FLog.w(TAG, "no length for " + u, e);
            return -1L;
        }
    }

    private static long ffprobe(@NonNull String path) {
        com.arthenica.ffmpegkit.MediaInformation info =
                com.arthenica.ffmpegkit.FFprobeKit.getMediaInformation(path).getMediaInformation();
        return info == null ? -1L : VideoLengthRule.millis(info.getDuration());
    }

    private static long android(@NonNull Context c, @NonNull Uri u) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(c, u);
            String ms = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            long is = ms == null ? -1L : Long.parseLong(ms);
            return is > 0 ? is : -1L;
        } catch (Exception e) {
            FLog.w(TAG, "no length for " + u, e);
            return -1L;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
