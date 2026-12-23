package com.fadcam.vislab.room;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.library.LibraryPreviewPlan;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * LF-b: looks' stills kept in the app's cache, so the Library draws a look once and not on every visit. Named by the
 * look's own text, the size and the app's build: an edited look, or an app that draws it differently, gets a new one.
 * Never in the person's folder. Call off the main thread ({@link #IO}).
 */
final class LookStillFiles {

    static final Executor IO = Executors.newSingleThreadExecutor();
    private static final long MAX_BYTES = 12L * 1024 * 1024, MAX_AGE_MS = 60L * 24 * 3600 * 1000;

    private LookStillFiles() {}

    @NonNull
    private static File file(@NonNull Context c, @NonNull String json, int w, int h) {
        String key = LibraryPreviewPlan.cacheKey(json, com.fadcam.BuildConfig.VERSION_CODE, json.length(), w);
        return new File(new File(c.getCacheDir(), "look_stills"), key + "x" + h + ".webp");
    }

    @Nullable
    static Bitmap read(@NonNull Context c, @NonNull String json, int w, int h) {
        File f = file(c, json, w, h);
        if (!f.isFile()) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getPath());
        if (b != null) f.setLastModified(System.currentTimeMillis());   // still in use: the evictor goes by this
        return b;
    }

    static void write(@NonNull Context c, @NonNull String json, int w, int h, @NonNull Bitmap b) {
        File f = file(c, json, w, h);
        File dir = f.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) return;
        File part = new File(dir, f.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            b.compress(Bitmap.CompressFormat.WEBP, 90, out);
        } catch (java.io.IOException e) {
            FLog.w("LookStillFiles", "not kept: " + e.getMessage());
            part.delete();
            return;
        }
        if (!part.renameTo(f)) part.delete();
        File[] all = dir.listFiles();
        if (all == null) return;
        List<LibraryPreviewPlan.Entry> have = new ArrayList<>();
        for (File x : all) have.add(new LibraryPreviewPlan.Entry(x.getName(), x.length(), x.lastModified()));
        for (String gone : LibraryPreviewPlan.evict(have, MAX_BYTES, MAX_AGE_MS, System.currentTimeMillis())) {
            new File(dir, gone).delete();
        }
    }
}
