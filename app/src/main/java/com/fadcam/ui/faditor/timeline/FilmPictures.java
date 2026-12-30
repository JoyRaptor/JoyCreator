package com.fadcam.ui.faditor.timeline;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** The small square pictures along a clip, read from its file. Never on the main thread. */
final class FilmPictures {

    private static final String TAG = "FilmPictures";

    private FilmPictures() {}

    /** A still's one picture; nothing is added when it cannot be read. */
    static void ofStill(@NonNull Context context, @NonNull Uri still, int size, @NonNull List<Bitmap> into) {
        BitmapFactory.Options how = new BitmapFactory.Options();
        try {
            how.inJustDecodeBounds = true;
            read(context, still, how);
            if (how.outWidth <= 0 || how.outHeight <= 0) return;
            how.inJustDecodeBounds = false;
            how.inSampleSize = Math.max(1, Math.max(how.outWidth, how.outHeight) / (2 * size));   // no more of it than is needed
            add(read(context, still, how), size, into);
        } catch (Exception e) {
            FLog.w(TAG, "No picture of a still", e);
        }
    }

    @Nullable
    private static Bitmap read(Context context, Uri still, BitmapFactory.Options how) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(still)) {
            return in == null ? null : BitmapFactory.decodeStream(in, null, how);
        }
    }

    /** A film's, each from the key frame nearest its moment: for a film the exact way ({@link FilmstripSweepExtractor}) cannot read. */
    static void ofKeyFrames(@NonNull Context context, @NonNull Uri film, @NonNull long[] atUs, int size, @NonNull List<Bitmap> into) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, film);
            for (long at : atUs) add(reader.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC), size, into);
        } catch (Exception e) {
            FLog.w(TAG, "No pictures of a film", e);
        } finally {
            try { reader.release(); } catch (Exception ignored) { }
        }
    }

    private static void add(@Nullable Bitmap whole, int size, List<Bitmap> into) {
        if (whole == null) return;
        Bitmap small = square(whole, size);
        if (small != whole) whole.recycle();
        into.add(small);
    }

    /** The middle of a picture as a square of {@code size}. It can be the picture itself. */
    @NonNull
    static Bitmap square(@NonNull Bitmap of, int size) {
        int side = Math.min(of.getWidth(), of.getHeight());
        Matrix m = new Matrix();
        if (side != size) m.setScale(size / (float) side, size / (float) side);
        return Bitmap.createBitmap(of, (of.getWidth() - side) / 2, (of.getHeight() - side) / 2, side, side, m, true);
    }

    static void letGo(@Nullable List<Bitmap> pictures) {
        if (pictures == null) return;
        for (Bitmap b : pictures) if (b != null) b.recycle();
    }
}
