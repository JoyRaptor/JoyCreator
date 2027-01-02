package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.capture.CaptureRule.Mode;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.Executor;

import cc.joycreator.takes.TakeFile;

/** The last thing filmed with the camera and the last film of the screen, each with a small picture. */
final class CaptureLast {
    static final class Take {
        String link, name, category;
        boolean image;
        long when;
        @Nullable Bitmap art;
    }

    private static final int SIDE = 220;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private volatile Take camera, screen;

    @Nullable
    Take of(@NonNull Mode m) { return m == Mode.SCREEN ? screen : m == Mode.CAMERA ? camera : null; }

    /** Looks again away from the screen's own thread; {@code then} runs on it when something may have changed. */
    void look(@NonNull Context c, @NonNull Executor io, @NonNull Runnable then) {
        Context app = c.getApplicationContext();
        try {
            io.execute(() -> {
                try {
                    List<TakeFile> all = VideoIndexRepository.getInstance(app).getVideos(SharedPreferencesManager.getInstance(app));
                    camera = newest(app, all, false, camera);
                    screen = newest(app, all, true, screen);
                } catch (Exception e) {
                    FLog.w("CaptureLast", "no last take: " + e);
                }
                main.post(then);
            });
        } catch (java.util.concurrent.RejectedExecutionException closed) {
            // the page is gone
        }
    }

    @Nullable
    private static Take newest(@NonNull Context c, @Nullable List<TakeFile> all, boolean ofScreen, @Nullable Take had) {
        TakeFile best = null;
        if (all != null) for (TakeFile f : all) {
            if (f == null || f.uri == null || f.isSkeleton || f.category == null) continue;
            boolean fits = ofScreen ? f.category == TakeFile.Category.SCREEN
                    : f.category == TakeFile.Category.CAMERA || f.category == TakeFile.Category.DUAL || f.category == TakeFile.Category.SHOT;
            if (fits && (best == null || f.lastModified > best.lastModified)) best = f;
        }
        if (best == null) return null;
        String link = best.uri.toString();
        if (had != null && had.art != null && had.link.equals(link) && had.when == best.lastModified) return had;
        Take t = new Take();
        t.link = link;
        t.name = best.displayName;
        t.category = best.category.name();
        t.image = best.mediaType == TakeFile.MediaType.IMAGE;
        t.when = best.lastModified;
        t.art = t.image ? still(c, best.uri) : frame(c, best.uri);
        return t;
    }

    @Nullable
    private static Bitmap still(@NonNull Context c, @NonNull Uri u) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); } catch (Exception e) { return null; }
        o.inSampleSize = 1;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= SIDE) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { return BitmapFactory.decodeStream(in, null, o); } catch (Exception | OutOfMemoryError e) { return null; }
    }

    @Nullable
    private static Bitmap frame(@NonNull Context c, @NonNull Uri u) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, u);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1)
                return r.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 2 * SIDE, 2 * SIDE);
            return r.getFrameAtTime();
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }
}
