package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.muxer.Muxer;
import androidx.media3.muxer.MuxerException;
import androidx.media3.transformer.DefaultMuxer;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.google.common.collect.ImmutableList;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.util.function.Consumer;

/**
 * STU-5e (2026-12-10): a Studio export muxed straight into the Joy Creator folder, so no copy
 * follows it. Measured on the Note 9 (queue 30, 1080p 60 s): after the encode finished, copying the
 * file from the app's temporary folder into the folder took 2.9 s (67 MB) to 5.8 s (92 MB), 9-32%
 * of the whole export, on top of the encode that had already written every byte once.
 *
 * <p>The muxer is media3's own (the {@code MediaMuxer} its default factory makes), opened on a
 * document in {@link JoyFolder#WRITING} instead of a path: the same bytes, written once. When the
 * export ends the file is moved into its place (a rename on the same disk). Anything that keeps
 * this from opening, on the first muxer request, leaves that export on the old route: written to
 * the temporary folder and copied, exactly as before.</p>
 */
@OptIn(markerClass = UnstableApi.class)
final class DirectFolderOutput implements Muxer.Factory {
    private static final String TAG = "DirectFolderOutput";

    private final Context context;
    private final String stagingPath;
    private final String name;
    private final Consumer<String> trace;
    private final Muxer.Factory stock = new DefaultMuxer.Factory();

    @Nullable private JoyFolder folder;
    @Nullable private String writingRel;
    @Nullable private volatile ParcelFileDescriptor pfd;
    /** The first muxer request went to the temporary folder: this export copies, as before. */
    private volatile boolean fellBack;

    private DirectFolderOutput(Context context, String stagingPath, String name, Consumer<String> trace) {
        this.context = context.getApplicationContext();
        this.stagingPath = stagingPath;
        this.name = name;
        this.trace = trace;
    }

    /**
     * The route for one export into the Joy Creator folder, or null to copy as before (no
     * muxer of media3's to open on a document). Does no file work: that waits for the muxer
     * request, which comes on media3's own thread rather than the caller's.
     */
    @Nullable
    static DirectFolderOutput forExport(@NonNull Context context, @NonNull String stagingPath,
                                        @NonNull String name, @NonNull Consumer<String> trace) {
        // MediaMuxer takes a file descriptor from Android 8 (API 26).
        return android.os.Build.VERSION.SDK_INT < 26 || frameworkMuxer() == null ? null
                : new DirectFolderOutput(context, stagingPath, name, trace);
    }

    String stagingPath() {
        return stagingPath;
    }

    /** True when the export's bytes went into the folder (finish it); false = it copies as before. */
    synchronized boolean isDirect() {
        return pfd != null && !fellBack;
    }

    /** {@link #isDirect} without waiting on a muxer request in progress (the progress poll). */
    boolean isDirectNow() {
        return pfd != null && !fellBack;
    }

    @Override
    public synchronized Muxer create(@NonNull String path) throws MuxerException {
        if (!stagingPath.equals(path) || fellBack) return stock.create(path);
        if (pfd != null) {
            // media3 started this output over (a trim fast path that could not append): start the file over too.
            try {
                Os.ftruncate(pfd.getFileDescriptor(), 0);
                Os.lseek(pfd.getFileDescriptor(), 0, OsConstants.SEEK_SET);
                return muxerOn(pfd);
            } catch (Exception e) {
                throw new MuxerException("Could not restart the export in the folder", e);
            }
        }
        try {
            JoyFolder jf = JoyFolderHome.open(context);
            SafJoyFs fs = JoyFolderHome.fsOf(jf);
            if (fs == null) throw new IOException("Joy Creator folder unavailable");
            String rel = jf.beginWrite(name, System.currentTimeMillis());
            folder = jf;
            writingRel = rel;
            Uri uri = fs.documentUri(rel);
            if (uri == null) throw new IOException("No document for " + rel);
            pfd = context.getContentResolver().openFileDescriptor(uri, "rw");
            if (pfd == null) throw new IOException("Could not open " + rel);
            Os.lseek(pfd.getFileDescriptor(), 0, OsConstants.SEEK_CUR);   // a pipe cannot hold an MP4
            Muxer m = muxerOn(pfd);
            trace.accept("EXPORT_DIRECT writing into the folder: " + rel);
            return m;
        } catch (Exception | LinkageError e) {
            FLog.w(TAG, "Writing straight into the folder is unavailable; copying after", e);
            trace.accept("EXPORT_DIRECT unavailable (" + e + "); writing to the temporary folder");
            closeQuietly();
            dropQuietly();
            fellBack = true;
            return stock.create(path);
        }
    }

    @Override
    public ImmutableList<String> getSupportedSampleMimeTypes(int trackType) {
        return stock.getSupportedSampleMimeTypes(trackType);
    }

    /** Bytes written so far (the progress line, the trace), or -1. Never waits on the folder. */
    long size() {
        ParcelFileDescriptor p = pfd;
        try {
            return p == null ? -1 : Os.fstat(p.getFileDescriptor()).st_size;
        } catch (Exception e) {
            return -1;
        }
    }

    /** {@link LeadPacket#putBack} on the film written in the folder, before it is moved into its place. */
    synchronized String putLeadBack(@NonNull java.io.File leads) throws IOException {
        if (!isDirect()) return "nothing written in the folder";
        java.io.FileDescriptor fd = pfd.getFileDescriptor();   // still this export's: neither stream is closed
        return LeadPacket.putBack(new java.io.FileInputStream(fd).getChannel(), new java.io.FileOutputStream(fd).getChannel(), leads);
    }

    /**
     * Put the finished export in its place in the folder (beside the project, or in its Exports
     * folder). Off the main thread. Returns its path in the folder.
     */
    synchronized String finish(@Nullable String workRel) throws IOException {
        if (!isDirect() || folder == null || writingRel == null) throw new IOException("Nothing written in the folder");
        try {
            Os.fsync(pfd.getFileDescriptor());
        } catch (Exception e) {
            throw new IOException("Could not flush the export", e);
        } finally {
            closeQuietly();
        }
        String dir = folder.prepareDir(Placement.What.EXPORT, workRel, null, null);
        String rel;
        try {
            rel = folder.finishWrite(writingRel, dir, name, "export");
        } catch (IOException move) {
            // A folder that would not move it: copy it over, as the old route did.
            FLog.w(TAG, "Move into place failed; copying", move);
            try (InputStream in = folder.fs.open(writingRel)) {
                rel = folder.addFile(dir, name, in, "export");
            }
            folder.dropWrite(writingRel);
        }
        writingRel = null;
        return rel;   // the app puts it on the folder's list (LibraryArrivals): two processes writing that list lost it (LIB-indexrace)
    }

    /** The removal under way or done, and whether it failed ({@link #gone}). */
    @Nullable private volatile Thread dropping;
    private volatile boolean dropFailed;

    /** After {@link #drop}: is the half-written file gone? Waits for the folder at most {@code waitMs}; not on the main thread. */
    boolean gone(long waitMs) {
        Thread t = dropping;
        if (t == null) return true;
        try {
            t.join(waitMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return !t.isAlive() && !dropFailed;
    }

    /** A failed or stopped export: remove what it wrote. Any thread; the folder work runs off it. */
    synchronized void drop() {
        closeQuietly();
        final JoyFolder jf = folder;
        final String rel = writingRel;
        writingRel = null;
        if (jf == null || rel == null) return;
        Thread t = new Thread(() -> {
            try {
                jf.dropWrite(rel);
            } catch (Exception e) {
                dropFailed = true;
                FLog.w(TAG, "Could not remove the stopped export " + rel, e);
            }
        }, "faditor-direct-drop");
        dropping = t;
        t.start();
    }

    private void dropQuietly() {
        try {
            if (folder != null && writingRel != null) folder.dropWrite(writingRel);
        } catch (Exception ignored) {
        }
        writingRel = null;
    }

    private void closeQuietly() {
        if (pfd == null) return;
        try {
            pfd.close();
        } catch (IOException ignored) {
        }
        pfd = null;
    }

    /** The muxer media3's DefaultMuxer.Factory makes, on a file descriptor instead of a path. */
    @android.annotation.SuppressLint("NewApi")   // forExport refuses below API 26
    private static Muxer muxerOn(@NonNull ParcelFileDescriptor pfd) throws Exception {
        Constructor<?> ctor = frameworkMuxer();
        if (ctor == null) throw new IllegalStateException("media3 FrameworkMuxer unavailable");
        MediaMuxer mm = new MediaMuxer(pfd.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            return (Muxer) ctor.newInstance(mm, C.TIME_UNSET);
        } catch (Exception e) {
            mm.release();
            throw e;
        }
    }

    private static volatile boolean probed;
    @Nullable private static Constructor<?> frameworkCtor;

    /**
     * FrameworkMuxer(MediaMuxer, long videoDurationUs): what DefaultMuxer.Factory#create builds from
     * a path (videoDurationUs unset, its default). Package-private in media3, so reached by name;
     * proguard keeps androidx.media3.** whole. Null = not there: copy as before.
     */
    @Nullable
    private static Constructor<?> frameworkMuxer() {
        if (!probed) {
            try {
                Constructor<?> c = Class.forName("androidx.media3.transformer.FrameworkMuxer")
                        .getDeclaredConstructor(MediaMuxer.class, long.class);
                c.setAccessible(true);
                frameworkCtor = c;
            } catch (Exception | LinkageError e) {
                FLog.w(TAG, "media3 FrameworkMuxer not reachable", e);
                frameworkCtor = null;
            }
            probed = true;
        }
        return frameworkCtor;
    }
}
