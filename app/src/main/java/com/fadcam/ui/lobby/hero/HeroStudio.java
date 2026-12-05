package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Studio's hero, tier (a) (HERO-1): the project's own finished video, muted, jumping between a few one-second moments
 * with short crossfades. Zero rendering: the export is already made; picking the moments decodes about sixteen tiny
 * frames once (off the main thread) and is remembered until the export or the project changes.
 *
 * <p>Which export is a project's: the export service writes it down when an export finishes
 * ({@link #rememberExport}), in a small file per project under the app's own files. A file, not preferences, because
 * exports run in their own process, and a file read is always current across processes.</p>
 */
public final class HeroStudio {

    private static final String TAG = "HeroClip";
    /** The moments the hero jumps between, and how long each plays. */
    public static final int MOMENTS = 4;
    public static final long PIECE_MS = 1000;
    /** How many tiny frames are looked at to pick them. */
    private static final int SAMPLES = 16;
    private static final int SW = 48, SH = 27;

    private HeroStudio() {}

    @NonNull
    private static File dir(@NonNull Context c, @NonNull String kind) {
        return new File(new File(c.getFilesDir(), "hero"), kind);
    }

    /** A project id as a file name (ids are plain, but never trust a path piece). */
    @NonNull
    static String safe(@NonNull String id) {
        return id.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /** Any process, any thread: {@code projectId}'s newest export is at {@code where} (a path or a content:// address). */
    public static void rememberExport(@NonNull Context c, @Nullable String projectId, @Nullable String where) {
        if (projectId == null || projectId.isEmpty() || where == null || where.isEmpty()) return;
        try {
            File d = dir(c, "exports");
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
            File f = new File(d, safe(projectId) + ".txt"), tmp = new File(d, safe(projectId) + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(where.getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(f);
            }
        } catch (Exception e) {
            Log.w(TAG, "the export was not noted for the lobby", e);
        }
    }

    /** Worker thread: the project's newest export when it is still there to play, else null. */
    @WorkerThread
    @Nullable
    public static Uri exportOf(@NonNull Context c, @NonNull String projectId) {
        String where = readText(new File(dir(c, "exports"), safe(projectId) + ".txt"));
        if (where == null || where.isEmpty()) return exportInFolder(c, projectId);
        if (!where.contains("://")) {
            File f = new File(where);
            return f.isFile() && f.length() > 0 ? Uri.fromFile(f) : null;
        }
        Uri u = Uri.parse(where);
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            return in != null ? u : null;   // moved or deleted in the folder: no export
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * An export made before the export service noted them: in the Joy Creator folder, exports are filed beside the
     * project's own file with the origin "export"; the newest video there. Null without a folder or an export.
     */
    @Nullable
    private static Uri exportInFolder(@NonNull Context c, @NonNull String projectId) {
        try {
            com.fadcam.joyfolder.JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(c);
            if (jf == null || !(jf.fs instanceof com.fadcam.joyfolder.android.SafJoyFs)) return null;
            String rel = com.fadcam.joyfolder.studio.StudioMirror.folderPathOf(c, projectId);
            if (rel == null) return null;
            int slash = rel.lastIndexOf('/');
            String dir = slash >= 0 ? rel.substring(0, slash + 1) : "";
            com.fadcam.joyfolder.FolderIndex.Item best = null;
            for (com.fadcam.joyfolder.FolderIndex.Item it : jf.index.items()) {
                if (!"export".equals(it.origin) || !it.path.startsWith(dir)) continue;
                if (it.path.indexOf('/', dir.length()) >= 0) continue;   // only beside the project, not deeper
                if (!it.path.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4") || it.size <= 0) continue;
                if (best == null || it.modified > best.modified) best = it;
            }
            return best == null ? null : ((com.fadcam.joyfolder.android.SafJoyFs) jf.fs).documentUri(best.path);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Worker thread: where the hero's moments start in {@code video}, remembered per project until the video or the
     * project changes ({@code projectModified}); null when the video cannot be read (the hero drifts instead).
     */
    @WorkerThread
    @Nullable
    public static long[] momentsOf(@NonNull Context c, @NonNull String projectId, @NonNull Uri video,
                                   long projectModified) {
        File cache = new File(dir(c, "moments"), safe(projectId) + ".txt");
        String key = video + "|" + projectModified;
        String had = readText(cache);
        if (had != null && had.startsWith(key + "\n")) {
            long[] at = parse(had.substring(key.length() + 1));
            if (at != null) return at;
        }
        long[] at = pick(c, video);
        if (at == null) return null;
        StringBuilder b = new StringBuilder(key).append('\n');
        for (int i = 0; i < at.length; i++) b.append(i == 0 ? "" : ",").append(at[i]);
        try {
            //noinspection ResultOfMethodCallIgnored
            cache.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(cache)) {
                o.write(b.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            // picked again next time
        }
        return at;
    }

    /** Look at a few tiny frames spread across the video and pick the moments ({@link HeroMoments}). */
    @Nullable
    private static long[] pick(@NonNull Context c, @NonNull Uri video) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if ("file".equals(video.getScheme())) r.setDataSource(video.getPath());
            else r.setDataSource(c, video);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
            long dur = d == null ? 0 : Long.parseLong(d);
            if (dur <= 0 || !"yes".equals(hasVideo)) return null;
            List<HeroMoments.Sample> samples = new ArrayList<>();
            int[] px = new int[SW * SH];
            float[] prev = null, luma = new float[SW * SH];
            for (int i = 0; i < SAMPLES; i++) {
                long at = Math.round(dur * (i + 0.5) / SAMPLES);
                Bitmap f = frame(r, at * 1000L);
                if (f == null) continue;
                f.getPixels(px, 0, SW, 0, 0, SW, SH);
                f.recycle();
                float[] m = HeroMoments.measure(px, prev, luma);
                samples.add(new HeroMoments.Sample(at, m[0], m[1], m[2], false));
                prev = luma.clone();
            }
            return HeroMoments.pick(dur, MOMENTS, PIECE_MS, samples);
        } catch (Exception e) {
            Log.w(TAG, "the export's moments were not picked", e);
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    @Nullable
    private static Bitmap frame(@NonNull MediaMetadataRetriever r, long atUs) {
        try {
            Bitmap big = Build.VERSION.SDK_INT >= 27
                    ? r.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SW * 2, SH * 2)
                    : r.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (big == null) return null;
            // the scaled frame keeps the video's shape: always measure exactly SW x SH
            if (big.getWidth() == SW && big.getHeight() == SH) return big;
            Bitmap small = Bitmap.createScaledBitmap(big, SW, SH, true);
            if (small != big) big.recycle();
            return small;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /** "2000,9000,22000" back to moments; null when it is not that. */
    @Nullable
    static long[] parse(@NonNull String s) {
        try {
            String[] p = s.trim().split(",");
            long[] out = new long[p.length];
            for (int i = 0; i < p.length; i++) out[i] = Long.parseLong(p[i].trim());
            return out.length > 0 ? out : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Nullable
    private static String readText(@NonNull File f) {
        if (!f.isFile() || f.length() > 64 * 1024) return null;
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }
}
