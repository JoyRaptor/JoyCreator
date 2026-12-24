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

    /** One GIF at a time: two quick taps wrote the same file twice at once and opened two share sheets. Main thread. */
    private static boolean busy;

    static void share(@NonNull Activity a, @NonNull SpriteSheetRenderer renderer,
                      @NonNull SpriteSheet.Preset clip, float sheetFps) {
        if (busy) return;
        final float fps = clip.fps > 0f ? clip.fps : sheetFps;
        final ClipGifPlan plan = ClipGifPlan.of(clip.frames, clip.weights, fps, clip.type);
        final String name = ClipGifPlan.fileName(clip.name);
        JoyToast.makeText(a, R.string.spritelab_gif_making, Toast.LENGTH_SHORT).show();
        busy = true;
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
        // The room's own picture of a big sheet is a small one (a cell of 200 is 51 pixels wide in it): the GIF is drawn from the sheet itself.
        SpriteSheetRenderer whole = renderer.isReduced() ? SpriteSheetRenderer.loadForFilm(a, renderer.sheet(), ClipGifPlan.MAX_SIDE * 2) : null;
        byte[] gif;
        try {
            gif = SpriteClipGif.encode(whole != null ? whole : renderer, plan);
        } finally {
            if (whole != null) whole.recycle();
        }
        File dir = new File(a.getCacheDir(), "clip-gif");
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(gif);
        }
        return f;
    }

    private static void open(@NonNull Activity a, @Nullable File f) {
        busy = false;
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
