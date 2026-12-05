package com.fadcam.ui.faditor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/**
 * The Joy Creator wallpaper: the owner's film-graffiti art ({@code studio_backdrop_graffiti})
 * that sits behind Studio's canvas, VisLab's room and Avatar's scenes.
 *
 * <p>One decoded copy is shared by every view that asks while any of them still holds it
 * (it is about 3 MB in RGB_565), and it is drawn the way Studio's {@code CanvasFrameView}
 * draws it: covering the area, centred, never stretched out of shape.</p>
 */
public final class RoomWallpaper {
    private static WeakReference<Bitmap> shared = new WeakReference<>(null);

    private final Matrix m = new Matrix();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @Nullable private Bitmap art;

    public RoomWallpaper(@NonNull Context c) {
        art = load(c);
    }

    @Nullable
    private static synchronized Bitmap load(@NonNull Context c) {
        Bitmap b = shared.get();
        if (b != null && !b.isRecycled()) return b;
        try {
            // An opaque JPEG: RGB_565 halves the memory with no visible difference (as Studio).
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            b = BitmapFactory.decodeResource(c.getResources(),
                    com.fadcam.R.drawable.studio_backdrop_graffiti, o);
        } catch (OutOfMemoryError e) {
            b = null;                 // a bare ground beats a crash; the room still works
        }
        shared = new WeakReference<>(b);
        return b;
    }

    /** The ground colour, then the art covering {@code w} x {@code h}, centred. */
    public void draw(@NonNull Canvas canvas, int w, int h) {
        canvas.drawColor(Studio.GROUND);
        Bitmap a = art;
        if (a == null || a.isRecycled() || a.getWidth() <= 0 || a.getHeight() <= 0 || w <= 0 || h <= 0) return;
        float s = Math.max(w / (float) a.getWidth(), h / (float) a.getHeight());
        m.setScale(s, s);
        m.postTranslate((w - a.getWidth() * s) / 2f, (h - a.getHeight() * s) / 2f);
        canvas.drawBitmap(a, m, paint);
    }
}
