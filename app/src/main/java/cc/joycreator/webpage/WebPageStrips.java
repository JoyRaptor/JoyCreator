package cc.joycreator.webpage;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.doc.DocPage;

/**
 * A saved page's picture, a strip at a time: unpacked when it is about to show, and only a few kept, so the tallest page
 * takes no more memory than a short one. Any thread.
 */
public final class WebPageStrips implements DocPage.Strips {

    /** Enough for a window two strips tall and the next one. 1080 x 1024 at 4 bytes: 4.2 MB each. */
    private static final int KEPT = 4;

    @NonNull public final WebPageFile file;
    private final LruCache<Integer, Bitmap> kept = new LruCache<>(KEPT);       // let go, never recycled: another thread may be drawing it

    public WebPageStrips(@NonNull WebPageFile file) {
        this.file = file;
    }

    /** Strip {@code i}, or null when it is damaged. Its size is asked for before any room is made for it. */
    @Override
    @Nullable
    public synchronized Bitmap strip(int i) {
        if (i < 0 || i >= file.strips()) return null;
        Bitmap b = kept.get(i);
        if (b != null) return b;
        try {
            byte[] packed = file.strip(i);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(packed, 0, packed.length, o);
            if (o.outWidth != WebPageFile.WIDTH || o.outHeight != file.stripHeight(i) || !"image/webp".equals(o.outMimeType)) return null;
            o = new BitmapFactory.Options();
            o.inScaled = false;
            b = BitmapFactory.decodeByteArray(packed, 0, packed.length, o);
        } catch (WebPageFile.Unreadable | OutOfMemoryError e) {
            return null;
        }
        if (b != null) kept.put(i, b);
        return b;
    }
}
