package com.fadcam.ui.faditor.sprite;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.gif.GifEncoder;

import java.util.ArrayList;
import java.util.List;

/**
 * One saved sprite clip as a moving GIF (W1-P057's encoder, shared): every frame drawn through
 * {@link SpriteSheetRenderer#drawCellFitted}, as the clip chip and the export draw it, so slicing, background key and
 * per-cell alignment carry over and see-through stays see-through. Used by SpriteLab's "Send as GIF" and by Joybot.
 */
public final class SpriteClipGif {
    private SpriteClipGif() { }

    /** The GIF's bytes; empty when the clip has no frames. Off the main thread. */
    @WorkerThread
    @NonNull
    public static byte[] encode(@NonNull SpriteSheetRenderer renderer, @NonNull SpriteSheet.Preset clip, float sheetFps) {
        float fps = clip.fps > 0f ? clip.fps : sheetFps;
        ClipGifPlan plan = ClipGifPlan.of(clip.frames, clip.weights, fps, clip.type);
        return encode(renderer, plan);
    }

    @WorkerThread
    @NonNull
    static byte[] encode(@NonNull SpriteSheetRenderer renderer, @NonNull ClipGifPlan plan) {
        if (plan.cells.length == 0) return new byte[0];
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
            return GifEncoder.encode(frames, delays, w, h, plan.loopCount);
        } finally {
            bmp.recycle();
        }
    }

    /** "Walk.gif" for a clip called Walk. */
    @NonNull
    public static String fileName(@NonNull String clipName) { return ClipGifPlan.fileName(clipName); }
}
