package cc.joycreator.film;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Fragment indexes of raw recordings, scanned once and kept: in memory for this run and in the cache folder for the next.
 * An entry belongs to one version of a file (path, size, time changed), so a recording that grew is scanned again.
 *
 * <p>Blocks while it scans: call it from a loading thread, never the main one. Players opening the same file at once
 * share one scan, and a player that gives up waiting does not stop it for the others.
 */
final class PieceShelf {

    private static final String TAG = "Fmp4IndexCache";
    private static final int MAGIC = 0x464D3437;   // "FM47": raise the last digit when the layout, or how it is measured, changes
    private static final int KEPT_IN_MEMORY = 8;
    private static final int KEPT_ON_DISK = 64;

    private static PieceShelf shared;

    private final File dir;
    private final ExecutorService scans = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "fmp4-index");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, Future<FilmPieces>> running = new HashMap<>();
    private final Map<String, FilmPieces> memory =
            new LinkedHashMap<String, FilmPieces>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, FilmPieces> e) {
                    return size() > KEPT_IN_MEMORY;
                }
            };

    PieceShelf(@NonNull File dir) {
        this.dir = dir;
    }

    @NonNull
    static synchronized PieceShelf get(@NonNull Context context) {
        if (shared == null) shared = new PieceShelf(new File(context.getCacheDir(), "fmp4-index"));
        return shared;
    }

    private interface Scan { @NonNull FilmPieces run() throws IOException; }

    /** The index of {@code file}; null when it cannot be read. */
    @Nullable
    FilmPieces of(@NonNull File file) throws InterruptedIOException {
        if (!file.canRead()) return null;
        return of(version(file), () -> PieceScan.of(file));
    }

    /** Changes when the file does: what is known of a recording is known of one version of it. */
    @NonNull
    static String version(@NonNull File file) {
        return file.getPath() + '|' + file.length() + '|' + file.lastModified();
    }

    /** The index of a content:// recording with no readable path; null when its provider has no seekable file. */
    @Nullable
    FilmPieces of(@NonNull Context context, @NonNull Uri uri) throws InterruptedIOException {
        String key;
        try (ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (fd == null) return null;
            android.system.StructStat stat = android.system.Os.fstat(fd.getFileDescriptor());
            key = uri + "|" + stat.st_size + "|" + stat.st_mtime;
        } catch (Exception e) {
            FLog.w(TAG, "No descriptor for a content recording: " + e.getMessage());
            return null;
        }
        return of(key, () -> {
            try (ParcelFileDescriptor fd = context.getContentResolver().openFileDescriptor(uri, "r")) {
                if (fd == null) throw new IOException("no descriptor");
                try (FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
                    return PieceScan.of(in.getChannel());
                }
            }
        });
    }

    @Nullable
    private FilmPieces of(String key, Scan scan) throws InterruptedIOException {
        Future<FilmPieces> job;
        synchronized (this) {
            FilmPieces kept = memory.get(key);
            if (kept != null) return kept;
            job = running.get(key);
            if (job == null) {
                job = scans.submit(() -> loadOrScan(key, scan));
                running.put(key, job);
            }
        }
        try {
            return job.get();
        } catch (InterruptedException e) {
            throw new InterruptedIOException("stopped waiting for a recording's index");
        } catch (ExecutionException e) {
            FLog.w(TAG, "Index scan failed", e);
            return null;
        }
    }

    private FilmPieces loadOrScan(String key, Scan scan) throws IOException {
        FilmPieces index = null;
        try {
            long start = System.nanoTime();
            index = readFromDisk(key);
            boolean kept = index != null;
            if (!kept) {
                index = scan.run();
                if (index.complete && index.count > 0) writeToDisk(key, index);
            }
            FLog.i(TAG, (kept ? "Index kept from before, " : "Index scanned, ") + index.count + " fragments, "
                    + (index.durationUs / 1000000.0) + "s, in " + (System.nanoTime() - start) / 1000000 + "ms");
            return index;
        } finally {
            synchronized (this) {
                if (index != null && index.complete) memory.put(key, index);
                running.remove(key);
            }
        }
    }

    private File fileFor(String key) {
        return new File(dir, java.util.UUID.nameUUIDFromBytes(
                key.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".idx");
    }

    /** Null when there is none, or it is damaged or another file's (both are scanned again). */
    @Nullable
    private FilmPieces readFromDisk(String key) {
        File f = fileFor(key);
        if (!f.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != MAGIC || !key.equals(in.readUTF())) return null;
            long timescale = in.readLong();
            in.readLong();   // the whole length: the last piece tells it
            long oldDurationUs = in.readLong(), shortUs = in.readLong();
            long clockUs = in.readLong();
            int count = in.readInt();
            if (count <= 0 || count > f.length() / 32) return null;
            long[] at = new long[count], bytes = new long[count], startUs = new long[count], lengthUs = new long[count];
            for (int i = 0; i < count; i++) {
                at[i] = in.readLong();
                bytes[i] = in.readLong();
                startUs[i] = in.readLong();
                lengthUs[i] = in.readLong();
            }
            if (in.readInt() != MAGIC) return null;
            //noinspection ResultOfMethodCallIgnored: only keeps it from being the oldest
            f.setLastModified(System.currentTimeMillis());
            return new FilmPieces(count, at, bytes, startUs, lengthUs, oldDurationUs, shortUs, timescale, true, clockUs);
        } catch (IOException e) {
            FLog.w(TAG, "Kept index unreadable, scanning again: " + e.getMessage());
            return null;
        }
    }

    private void writeToDisk(String key, FilmPieces index) {
        File to = fileFor(key);
        File part = new File(dir, to.getName() + "." + Long.toHexString(System.nanoTime()) + ".tmp");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(part)))) {
            out.writeInt(MAGIC);
            out.writeUTF(key);
            out.writeLong(index.ticks);
            out.writeLong(index.durationUs);
            out.writeLong(index.oldDurationUs);
            out.writeLong(index.shortUs);
            out.writeLong(index.clockUs);
            out.writeInt(index.count);
            for (int i = 0; i < index.count; i++) {
                out.writeLong(index.at[i]);
                out.writeLong(index.bytes[i]);
                out.writeLong(index.startUs[i]);
                out.writeLong(index.lengthUs[i]);
            }
            out.writeInt(MAGIC);
        } catch (IOException e) {
            FLog.w(TAG, "Index not kept: " + e.getMessage());
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            return;
        }
        if (!part.renameTo(to)) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
        File[] all = dir.listFiles();
        if (all == null || all.length <= KEPT_ON_DISK) return;
        Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        //noinspection ResultOfMethodCallIgnored
        for (int i = 0; i < all.length - KEPT_ON_DISK; i++) all[i].delete();
    }
}
