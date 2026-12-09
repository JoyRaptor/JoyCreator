package com.fadcam.ui.faditor.sprite;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.gif.GifEncoder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns one saved sprite clip into a small moving GIF and opens the share sheet (W1-P057), so a
 * clip can be checked in a message or on another phone without opening Joy Creator.
 *
 * <p>Every frame is drawn through {@link SpriteSheetRenderer#drawCellFitted}, the same call the
 * clip chip and the export use, so slicing, background key and per-cell alignment all carry
 * over. The see-through parts stay see-through. Work runs off the main thread; the file goes to
 * the app's cache (the share sheet's apps copy what they keep).</p>
 */
final class ClipGifShare {
    private ClipGifShare() {}

    static void share(@NonNull Activity a, @NonNull SpriteSheetRenderer renderer,
                      @NonNull SpriteSheet.Preset clip, float sheetFps) {
        final float fps = clip.fps > 0f ? clip.fps : sheetFps;
        final ClipGifPlan plan = ClipGifPlan.of(clip.frames, clip.weights, fps, clip.type);
        final String name = ClipGifPlan.fileName(clip.name);
        JoyToast.makeText(a, R.string.spritelab_gif_making, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File out = null;
            try {
                out = write(a, renderer, plan, name);
            } catch (Exception | OutOfMemoryError e) {
                out = null;
            }
            final File f = out;
            a.runOnUiThread(() -> open(a, f));
        }, "clip-gif").start();
    }

    @Nullable
    private static File write(@NonNull Activity a, @NonNull SpriteSheetRenderer renderer,
                              @NonNull ClipGifPlan plan, @NonNull String name) throws Exception {
        if (plan.cells.length == 0) return null;
        int[] wh = ClipGifPlan.size(renderer.cellAspect(), ClipGifPlan.MAX_SIDE);
        int w = wh[0], h = wh[1];
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            Canvas c = new Canvas(bmp);
            RectF box = new RectF(0, 0, w, h);
            List<int[]> frames = new ArrayList<>(plan.cells.length);
            List<Integer> delays = new ArrayList<>(plan.cells.length);
            for (int k = 0; k < plan.cells.length; k++) {
                bmp.eraseColor(Color.TRANSPARENT);
                renderer.drawCellFitted(c, plan.cells[k], box, null);
                int[] px = new int[w * h];
                bmp.getPixels(px, 0, w, 0, 0, w, h);
                frames.add(px);
                delays.add(plan.delaysMs[k]);
            }
            byte[] gif = GifEncoder.encode(frames, delays, w, h, plan.loopCount);
            File dir = new File(a.getCacheDir(), "clip-gif");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            File f = new File(dir, name);
            try (FileOutputStream o = new FileOutputStream(f)) {
                o.write(gif);
            }
            return f;
        } finally {
            bmp.recycle();
        }
    }

    private static void open(@NonNull Activity a, @Nullable File f) {
        if (a.isFinishing()) return;
        if (f == null) {
            JoyToast.error(a, R.string.spritelab_gif_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri u = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".provider", f);
            Intent send = new Intent(Intent.ACTION_SEND).setType("image/gif")
                    .putExtra(Intent.EXTRA_STREAM, u)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send, f.getName()));
        } catch (RuntimeException e) {
            JoyToast.error(a, R.string.spritelab_gif_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
