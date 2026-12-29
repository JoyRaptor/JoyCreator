package com.fadcam.playback;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
final class FragmentedMp4IndexCache {

    private static final String TAG = "Fmp4IndexCache";
    private static final int MAGIC = 0x464D3434;   // "FM44": raise the last digit when the layout, or how it is measured, changes
    private static final int KEPT_IN_MEMORY = 8;
    private static final int KEPT_ON_DISK = 64;

    private static FragmentedMp4IndexCache shared;

    private final File dir;
    private final FragmentedMp4IndexBuilder builder = new FragmentedMp4IndexBuilder();
    private final ExecutorService scans = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "fmp4-index");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, Future<FragmentedMp4IndexBuilder.FragmentIndex>> running = new HashMap<>();
    private final Map<String, FragmentedMp4IndexBuilder.FragmentIndex> memory =
            new LinkedHashMap<String, FragmentedMp4IndexBuilder.FragmentIndex>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, FragmentedMp4IndexBuilder.FragmentIndex> e) {
                    return size() > KEPT_IN_MEMORY;
                }
            };

    FragmentedMp4IndexCache(@NonNull File dir) {
        this.dir = dir;
    }

    @NonNull
    static synchronized FragmentedMp4IndexCache get(@NonNull Context context) {
        if (shared == null) shared = new FragmentedMp4IndexCache(new File(context.getCacheDir(), "fmp4-index"));
        return shared;
    }

    private interface Scan { @NonNull FragmentedMp4IndexBuilder.FragmentIndex run() throws IOException; }

    /** The index of {@code file}; null when it cannot be read. */
    @Nullable
    FragmentedMp4IndexBuilder.FragmentIndex of(@NonNull File file) throws InterruptedIOException {
        if (!file.canRead()) return null;
        String key = file.getPath() + '|' + file.length() + '|' + file.lastModified();
        return of(key, () -> builder.buildIndex(file));
    }

    /** The index of a content:// recording with no readable path; null when its provider has no seekable file. */
    @Nullable
    FragmentedMp4IndexBuilder.FragmentIndex of(@NonNull Context context, @NonNull Uri uri) throws InterruptedIOException {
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
                    return builder.buildIndex(in.getChannel());
                }
            }
        });
    }

    @Nullable
    private FragmentedMp4IndexBuilder.FragmentIndex of(String key, Scan scan) throws InterruptedIOException {
        Future<FragmentedMp4IndexBuilder.FragmentIndex> job;
        synchronized (this) {
            FragmentedMp4IndexBuilder.FragmentIndex kept = memory.get(key);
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

    private FragmentedMp4IndexBuilder.FragmentIndex loadOrScan(String key, Scan scan) throws IOException {
        FragmentedMp4IndexBuilder.FragmentIndex index = null;
        try {
            long start = System.nanoTime();
            index = readFromDisk(key);
            boolean kept = index != null;
            if (!kept) {
                index = scan.run();
                if (index.complete && index.isSeekable) writeToDisk(key, index);
            }
            FLog.i(TAG, (kept ? "Index kept from before, " : "Index scanned, ") + index.fragments.size() + " fragments, "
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
    private FragmentedMp4IndexBuilder.FragmentIndex readFromDisk(String key) {
        File f = fileFor(key);
        if (!f.isFile()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != MAGIC || !key.equals(in.readUTF())) return null;
            long timescale = in.readLong();
            long durationUs = in.readLong();
            long oldDurationUs = in.readLong();
            long startUs = in.readLong();
            int count = in.readInt();
            if (count <= 0 || count > f.length() / 32) return null;
            List<FragmentedMp4IndexBuilder.FragmentEntry> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                FragmentedMp4IndexBuilder.FragmentEntry e =
                        new FragmentedMp4IndexBuilder.FragmentEntry(in.readLong(), in.readLong(), in.readLong());
                e.durationUs = in.readLong();
                list.add(e);
            }
            if (in.readInt() != MAGIC) return null;
            //noinspection ResultOfMethodCallIgnored: only keeps it from being the oldest
            f.setLastModified(System.currentTimeMillis());
            FragmentedMp4IndexBuilder.FragmentIndex index = new FragmentedMp4IndexBuilder.FragmentIndex(list, durationUs, timescale);
            index.oldDurationUs = oldDurationUs;
            index.startUs = startUs;
            return index;
        } catch (IOException e) {
            FLog.w(TAG, "Kept index unreadable, scanning again: " + e.getMessage());
            return null;
        }
    }

    private void writeToDisk(String key, FragmentedMp4IndexBuilder.FragmentIndex index) {
        File to = fileFor(key);
        File part = new File(dir, to.getName() + "." + Long.toHexString(System.nanoTime()) + ".tmp");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(part)))) {
            out.writeInt(MAGIC);
            out.writeUTF(key);
            out.writeLong(index.timescale);
            out.writeLong(index.durationUs);
            out.writeLong(index.oldDurationUs);
            out.writeLong(index.startUs);
            out.writeInt(index.fragments.size());
            for (FragmentedMp4IndexBuilder.FragmentEntry e : index.fragments) {
                out.writeLong(e.position);
                out.writeLong(e.size);
                out.writeLong(e.timeUs);
                out.writeLong(e.durationUs);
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
