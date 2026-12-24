package com.fadcam.ui.faditor.links;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.io.File;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The small whole pictures of the list of names, read in the background: whole, so a pin's dot lands on its hand. */
public final class LinkPictures {
    private LinkPictures() {}

    private static final int EDGE = 160;
    private static final Executor WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Hands over the picture on the main thread, or null for something that is not one (a title). */
    public static void of(@NonNull Context c, @NonNull FaditorProject p, @NonNull LinkPose object,
                          @NonNull Consumer<Bitmap> then) {
        final Context app = c.getApplicationContext();
        final String uri = object instanceof TextOverlayItem ? ((TextOverlayItem) object).getImageUri() : null;
        final SpriteSheet sheet = object instanceof SpriteOverlayItem
                ? p.spriteSheetById(((SpriteOverlayItem) object).getSheetId()) : null;
        final String id = p.getId();
        if (uri == null && sheet == null) { then.accept(null); return; }
        WORK.execute(() -> {
            Bitmap b;
            try {
                b = uri != null ? picture(app, where(app, id, uri)) : cell(app, sheet);
            } catch (Exception | OutOfMemoryError e) {
                b = null;
            }
            final Bitmap got = b;
            MAIN.post(() -> then.accept(got));
        });
    }

    /** The object as the timeline holds it. */
    @Nullable
    public static TimedItem timed(@NonNull LinkPose o) {
        return o instanceof TextOverlayItem ? TimedItem.ofTextOverlay((TextOverlayItem) o)
                : o instanceof SpriteOverlayItem ? TimedItem.ofSprite((SpriteOverlayItem) o)
                : o instanceof WaveformOverlayInstance ? TimedItem.ofWaveform((WaveformOverlayInstance) o) : null;
    }

    /** The picture's address, with one kept inside the project found in its folder. */
    @NonNull
    static Uri where(@NonNull Context c, @NonNull String projectId, @NonNull String uri) {
        String own = "project://";
        return !uri.startsWith(own) ? Uri.parse(uri) : Uri.fromFile(new File(
                new File(c.getFilesDir(), "faditor/projects/" + projectId), uri.substring(own.length())));
    }

    /** Its width and height without reading it, or null. */
    @Nullable
    static int[] size(@NonNull Context c, @NonNull Uri u) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
        return o.outWidth > 0 && o.outHeight > 0 ? new int[]{o.outWidth, o.outHeight} : null;
    }

    @Nullable
    private static Bitmap picture(Context c, Uri u) throws java.io.IOException {
        int[] is = size(c, u);
        if (is == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 1;
        while (Math.max(is[0], is[1]) / (o.inSampleSize * 2) >= EDGE) o.inSampleSize *= 2;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            return BitmapFactory.decodeStream(in, null, o);
        }
    }

    @Nullable
    private static Bitmap cell(Context c, SpriteSheet sheet) {
        SpriteSheetRenderer r = SpriteSheetRenderer.load(c, sheet);
        Bitmap all = r == null ? null : r.isSequence() ? r.frameBitmap(0) : r.getBitmap();
        if (all == null || all.isRecycled()) return null;
        Rect cut = r.cellRectBitmap(0);
        if (!cut.intersect(0, 0, all.getWidth(), all.getHeight())) return null;
        float k = Math.min(1f, EDGE / (float) Math.max(cut.width(), cut.height()));
        Bitmap out = Bitmap.createBitmap(Math.max(1, Math.round(cut.width() * k)),
                Math.max(1, Math.round(cut.height() * k)), Bitmap.Config.ARGB_8888);
        new android.graphics.Canvas(out).drawBitmap(all, cut, new Rect(0, 0, out.getWidth(), out.getHeight()),
                new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        return out;
    }
}
