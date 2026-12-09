package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.util.UUID;

/**
 * P059: reads frames out of a video clip and packs them into one sprite sheet picture (a PNG in the project
 * bundle), ready for the same slicing, clip and Bg-key tools every other sheet has. The arithmetic is in
 * {@link VideoFramePlan} and the backdrop guess in {@link CornerKey}; this is the part that touches the clip.
 * Runs off the UI thread. Never throws: a clip that cannot be read is a null result.
 */
public final class VideoSheetBuilder {
    /** What was made. {@code keyRgb} is opaque 0xFFRRGGBB, or 0 when no flat backdrop was found (or keying was off). */
    public static final class Result {
        public final File png;
        public final int cols, rows, frames;
        public final float fps;
        public final int keyRgb;
        Result(File png, int cols, int rows, int frames, float fps, int keyRgb) {
            this.png = png; this.cols = cols; this.rows = rows; this.frames = frames; this.fps = fps; this.keyRgb = keyRgb;
        }
    }

    private VideoSheetBuilder() {}

    @Nullable
    public static Result build(@NonNull Context ctx, @NonNull Uri video, int wantFrames, boolean key, @NonNull File assetsDir) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        Bitmap sheet = null;
        try {
            mmr.setDataSource(ctx, video);
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durMs = d == null ? 0 : Long.parseLong(d);
            if (durMs <= 0) return null;
            long[] at = VideoFramePlan.timesUs(durMs, wantFrames);
            int n = at.length;
            int[] g = VideoFramePlan.grid(n);
            int cols = g[0], rows = g[1];
            if (!assetsDir.exists() && !assetsDir.mkdirs()) return null;

            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            Canvas canvas = null;
            int cw = 0, ch = 0, got = 0, keyRgb = 0;
            for (int i = 0; i < n; i++) {
                Bitmap f = mmr.getFrameAtTime(at[i], MediaMetadataRetriever.OPTION_CLOSEST);
                if (f == null) continue;   // that moment would not decode: its cell stays empty, the others keep their places
                if (canvas == null) {
                    int[] c = VideoFramePlan.cell(f.getWidth(), f.getHeight(), cols, rows);
                    cw = c[0]; ch = c[1];
                    sheet = Bitmap.createBitmap(cols * cw, rows * ch, Bitmap.Config.ARGB_8888);
                    canvas = new Canvas(sheet);
                    if (key) {
                        int[] px = new int[f.getWidth() * f.getHeight()];
                        f.getPixels(px, 0, f.getWidth(), 0, 0, f.getWidth(), f.getHeight());
                        keyRgb = CornerKey.pick(px, f.getWidth(), f.getHeight());
                    }
                }
                int x = (i % cols) * cw, y = (i / cols) * ch;
                canvas.drawBitmap(f, null, new Rect(x, y, x + cw, y + ch), paint);
                f.recycle();
                got++;
            }
            if (got == 0 || sheet == null) return null;
            File dest = new File(assetsDir, "video-" + UUID.randomUUID() + ".png");
            try (FileOutputStream out = new FileOutputStream(dest)) {
                sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return new Result(dest, cols, rows, n, VideoFramePlan.fps(n, durMs), keyRgb);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            try { mmr.release(); } catch (Exception ignored) { }
            if (sheet != null && !sheet.isRecycled()) sheet.recycle();
        }
    }
}
