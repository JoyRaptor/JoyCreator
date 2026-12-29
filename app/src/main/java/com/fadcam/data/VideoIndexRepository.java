package com.fadcam.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Utils;
import com.fadcam.data.dao.VideoIndexDao;
import com.fadcam.data.entity.VideoIndexEntity;
import cc.joycreator.takes.TakeFile;
import com.fadcam.ui.library.VideoLengthRule;
import com.fadcam.utils.RecordingStoragePaths;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import cc.joycreator.takes.TakeFinder;

/**
 * The list of takes, kept in a small database so that a room full of them opens at once. The files are the truth: when they may
 * have changed the folders are looked through again, and only what differs is written. Reading is for background threads; what
 * says so may be called from anywhere.
 */
public final class VideoIndexRepository {

    private static final String TAG = "VideoIndex";
    /** The phone's database takes 999 names in one go up to Android 11. */
    private static final int AT_ONCE = 500;

    private static VideoIndexRepository instance;

    private final Context app;
    private final VideoIndexDao rows;
    /** Small changes, one after the other, off the main thread. */
    private final ExecutorService later = Executors.newSingleThreadExecutor();
    private final AtomicBoolean stale = new AtomicBoolean();
    private final Map<String, Length> lengths = new ConcurrentHashMap<>();
    private volatile int count;

    /** A measured length, and what it was measured of. */
    private static final class Length {
        final long ms;
        final String of;
        Length(long ms, String of) { this.ms = ms; this.of = of; }
    }

    private VideoIndexRepository(Context context) {
        app = context.getApplicationContext();
        rows = VideoIndexDatabase.getInstance(app).videoIndexDao();
    }

    public static synchronized VideoIndexRepository getInstance(@NonNull Context context) {
        if (instance == null) instance = new VideoIndexRepository(context);
        return instance;
    }

    // ---- reading

    /** All takes, newest first. */
    @NonNull public List<TakeFile> getVideos(@NonNull SharedPreferencesManager prefs) {
        settle();
        boolean told = stale.getAndSet(false);
        return ownFoldersChanged(prefs) || told || rows.getCount() == 0 ? deltaScan(prefs) : list();
    }

    /** The same, after looking through the folders whether or not anything seems to have changed. */
    @NonNull public synchronized List<TakeFile> deltaScan(@NonNull SharedPreferencesManager prefs) {
        settle();
        TakeFinder seen = TakeFinder.look(app, prefs);
        Map<String, VideoIndexDao.DeltaCheckRow> known = new HashMap<>();
        for (VideoIndexDao.DeltaCheckRow r : rows.getDeltaCheckRows()) known.put(r.uri_string, r);
        List<VideoIndexEntity> changed = new ArrayList<>();
        for (VideoIndexEntity e : seen.takes) {
            VideoIndexDao.DeltaCheckRow r = known.remove(e.uriString);
            if (r == null || r.last_modified != e.lastModified || r.file_size != e.fileSize) changed.add(e);
        }
        List<String> gone = new ArrayList<>();
        for (String uri : known.keySet()) if (!startsLikeOne(uri, seen.unread)) gone.add(uri);
        drop(gone);
        if (!changed.isEmpty()) rows.insertOrReplaceAll(changed);
        FLog.i(TAG, seen.takes.size() + " takes: " + changed.size() + " new or changed, " + gone.size() + " gone, "
                + seen.unread.size() + " places out of reach");
        return list();
    }

    private static boolean startsLikeOne(String uri, List<String> beginnings) {
        for (String b : beginnings) if (uri.startsWith(b)) return true;
        return false;
    }

    /**
     * Whether a film came, went or changed in the app's own folders since the last look ({@link OwnFoldersStamp}). Not while one is
     * being filmed: that grows all the time, and is looked at when it is done.
     */
    private boolean ownFoldersChanged(SharedPreferencesManager prefs) {
        if (prefs.isRecordingInProgress()) return false;
        long now = OwnFoldersStamp.of(RecordingStoragePaths.getInternalBaseDirs(app));
        SharedPreferences kept = app.getSharedPreferences("video_index", Context.MODE_PRIVATE);
        if (kept.contains("own_folders") && kept.getLong("own_folders", 0) == now) return false;
        kept.edit().putLong("own_folders", now).apply();
        return true;
    }

    private List<TakeFile> list() {
        List<TakeFile> out = new ArrayList<>();
        Map<String, Length> known = new HashMap<>();
        for (VideoIndexEntity e : rows.getAllNewestFirst()) {
            if (e.durationResolved && e.durationMs > 0) known.put(e.uriString, new Length(e.durationMs, e.durationOf));
            TakeFile v = new TakeFile(Uri.parse(e.uriString), e.displayName, e.fileSize, e.lastModified,
                    one(e.category, TakeFile.Category.UNKNOWN), one(e.mediaType, TakeFile.MediaType.VIDEO),
                    one(e.shotSubtype, TakeFile.ShotSubtype.UNKNOWN), one(e.cameraSubtype, TakeFile.CameraSubtype.UNKNOWN),
                    one(e.faditorSubtype, TakeFile.FaditorSubtype.UNKNOWN));
            v.isNew = Utils.isVideoConsideredNew(e.lastModified);
            out.add(v);
        }
        lengths.keySet().retainAll(known.keySet());
        lengths.putAll(known);
        count = out.size();
        return out;
    }

    private static <E extends Enum<E>> E one(String name, E otherwise) {
        try {
            return name == null ? otherwise : Enum.valueOf(otherwise.getDeclaringClass(), name);
        } catch (IllegalArgumentException e) {
            return otherwise;
        }
    }

    /** How many takes there are, and their bytes together. */
    @NonNull public long[] getQuickStats() {
        settle();
        return new long[]{count = rows.getCount(), rows.getTotalSize()};
    }

    /** From anywhere: how many there were at the last reading. */
    public int getIndexedCount() { return count; }

    /** From anywhere: how long a film is in milliseconds, or -1 when nobody has measured it yet. */
    public long getCachedDuration(@NonNull String uri) {
        Length l = lengths.get(uri);
        return l != null ? l.ms : -1;
    }

    /** The same for a film of this size and date: -1 too when the length is that of an earlier state of it. */
    public long getCachedDuration(@NonNull String uri, long size, long modified) {
        Length l = lengths.get(uri);
        return l == null ? -1 : VideoLengthRule.shown(l.ms, l.of, size, modified);
    }

    /** Whether the length kept is certainly that of the film at this size and date. */
    public boolean isDurationOf(@NonNull String uri, long size, long modified) {
        Length l = lengths.get(uri);
        return l != null && VideoLengthRule.sure(l.ms, l.of, size, modified);
    }

    // ---- changing; all from anywhere

    /** Something changed in the folders: look through them at the next reading. */
    public void invalidateIndex() {
        stale.set(true);
        count = 0;
    }

    public boolean isIndexInvalidated() { return stale.get(); }

    /** Keeps a length nobody can say what it was measured of: it is shown, and the Library measures the film once more. */
    public void persistDurationToDb(@NonNull String uri, long ms) { keep(uri, ms, null); }

    /** Keeps a measured length: measuring opens the film and is slow. Size and date are the film's when it was measured. */
    public void persistDurationToDb(@NonNull String uri, long ms, long size, long modified) {
        keep(uri, ms, VideoLengthRule.of(size, modified));
    }

    private void keep(String uri, long ms, String of) {
        if (ms <= 0) return;
        lengths.put(uri, new Length(ms, of));
        later.execute(() -> quietly(() -> rows.updateDuration(uri, ms, of)));
    }

    /** A take lies somewhere else now (FR2-d): its row goes along, so nobody measures its length again. For background threads. */
    public void moved(@NonNull String from, @NonNull String to) {
        settle();
        Length ms = lengths.remove(from);
        if (ms != null) lengths.put(to, ms);
        quietly(() -> rows.moved(from, to));
        invalidateIndex();
    }

    public void removeFromIndex(@NonNull String uri) { removeFromIndex(Collections.singletonList(uri)); }

    public void removeFromIndex(@NonNull List<String> uris) {
        List<String> gone = new ArrayList<>(uris);
        lengths.keySet().removeAll(gone);
        count = Math.max(0, count - gone.size());
        later.execute(() -> quietly(() -> drop(gone)));
    }

    private void drop(List<String> uris) {
        for (int i = 0; i < uris.size(); i += AT_ONCE) rows.deleteByUris(uris.subList(i, Math.min(uris.size(), i + AT_ONCE)));
    }

    private static void quietly(Runnable change) {
        try {
            change.run();
        } catch (RuntimeException e) {          // the next look through the folders puts it right
            FLog.w(TAG, "a change to the list of takes was not written", e);
        }
    }

    /** Lets the changes asked for before this moment be written first: a film just thrown away is not in the next list. */
    private void settle() {
        try {
            later.submit(() -> { }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException ignored) { }
    }
}
