package com.fadcam.ui.faditor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * PREVIEW-1 (owner rule, 11-20): a tiny preview to the left of a part's name wherever parts are listed or picked.
 *
 * <p>One place that makes the small picture, so every list looks the same and none decodes on the main thread. A
 * picture is drawn once, cached by key, and put on the row when it is ready; a recycled row that has moved on to
 * another part is left alone.</p>
 */
public final class PartThumbs {
    /** The side of the small square, in dp. */
    public static final int DP = 36;
    private static final int PX_CAP = 160;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(48) { };

    /** Rows waiting for a picture already being made (main thread only): a list asks for the same row many times. */
    private static final java.util.Map<String, java.util.List<TextView>> WAITING = new java.util.HashMap<>();
    private static final LruCache<String, Bitmap[]> FRAMES = new LruCache<>(4);
    private static final java.util.Map<String, java.util.List<TextView>> WAITING_FRAMES = new java.util.HashMap<>();

    private PartThumbs() {}

    /** Let go of the small pictures held in memory; a row draws its own again when it is next shown. */
    public static int trimMemory() {
        int n = CACHE.size();
        CACHE.evictAll();
        FRAMES.evictAll();
        return n;
    }

    /** Put the picture left of the text in {@code row}, once it is ready. {@code key} names the part for the cache. */
    public static void startOf(@NonNull TextView row, @NonNull String key, @NonNull Callable<Bitmap> loader) {
        int px = (int) (DP * row.getResources().getDisplayMetrics().density);
        row.setTag(com.fadcam.R.id.part_thumb_key, key);
        row.setCompoundDrawablePadding((int) (10 * row.getResources().getDisplayMetrics().density));
        Bitmap hit = CACHE.get(key);
        if (hit != null) {
            set(row, hit, px);
            return;
        }
        set(row, null, px);                 // a blank square keeps the rows from jumping when the pictures arrive
        java.util.List<TextView> asking = WAITING.get(key);
        if (asking != null) {
            if (!asking.contains(row)) asking.add(row);
            return;
        }
        final java.util.List<TextView> rows = new java.util.ArrayList<>();
        rows.add(row);
        WAITING.put(key, rows);
        POOL.execute(() -> {
            Bitmap b = null;
            try {
                b = loader.call();
            } catch (Throwable ignored) {
                // a part that cannot be drawn keeps its blank square; never break the list
            }
            Bitmap got = b;
            if (got != null) CACHE.put(key, got);
            MAIN.post(() -> {
                WAITING.remove(key);
                if (got == null) return;
                for (TextView r : rows) if (key.equals(r.getTag(com.fadcam.R.id.part_thumb_key))) set(r, got, px);
            });
        });
    }

    /** What a list row needs to show its picture: a cache key and the way to draw it. */
    public interface Source {
        @Nullable String key(int position);
        @Nullable Bitmap load(int position);

        /** A picture that moves, drawn on the main thread; null for a row whose picture stands still. */
        @Nullable default Drawable live(int position) { return null; }
        /** Frames to loop, made on a worker thread; used when there are two or more. */
        @Nullable default Bitmap[] frames(int position) { return null; }
        /** Frames a second for {@link #frames}. */
        default float fps(int position) { return 8f; }
        /** True for a row that names something wrong (a missing sheet): its words are red. */
        default boolean warns(int position) { return false; }
        /** True for the row in use now: it is lit. */
        default boolean chosen(int position) { return false; }
    }

    /** The names with their pictures: the kit's pop-up reads the pictures from here and draws its own rows. */
    public static final class Names extends android.widget.ArrayAdapter<String> {
        public final String[] names;
        public final Source source;
        public final boolean ticks;

        Names(@NonNull Context c, int rowLayout, @NonNull String[] names, @NonNull Source source) {
            super(c, rowLayout, names);
            this.names = names;
            this.source = source;
            this.ticks = rowLayout == android.R.layout.simple_list_item_multiple_choice;
        }

        @NonNull
        @Override
        public android.view.View getView(int position, @Nullable android.view.View convertView,
                                         @NonNull android.view.ViewGroup parent) {
            android.view.View v = super.getView(position, convertView, parent);
            if (v instanceof TextView) onText((TextView) v, source, position);
            return v;
        }
    }

    /** Put row {@code i}'s picture before its words: moving when there is one, else still, else none. */
    public static void onText(@NonNull TextView row, @NonNull Source source, int i) {
        float d = row.getResources().getDisplayMetrics().density;
        int px = (int) (DP * d);
        Drawable live = source.live(i);
        String key = live == null ? source.key(i) : null;
        if (live != null) {
            row.setTag(com.fadcam.R.id.part_thumb_key, null);
            row.setCompoundDrawablePadding((int) (10 * d));
            live.setBounds(0, 0, px, px);
            row.setCompoundDrawablesRelative(live, null, null, null);
        } else if (key != null) {
            startOf(row, key, () -> source.load(i));
            movingFrames(row, key, source, i, px);
        } else {
            row.setTag(com.fadcam.R.id.part_thumb_key, null);
            row.setCompoundDrawablesRelative(null, null, null, null);
        }
    }

    /** When the row's part has several frames, swap the still picture for a loop of them. */
    private static void movingFrames(@NonNull TextView row, @NonNull String key, @NonNull Source source, int i, int px) {
        Bitmap[] hit = FRAMES.get(key);
        if (hit != null) {
            loop(row, hit, source.fps(i), px);
            return;
        }
        java.util.List<TextView> asking = WAITING_FRAMES.get(key);
        if (asking != null) {
            if (!asking.contains(row)) asking.add(row);
            return;
        }
        final java.util.List<TextView> rows = new java.util.ArrayList<>();
        rows.add(row);
        WAITING_FRAMES.put(key, rows);
        final float fps = source.fps(i);
        POOL.execute(() -> {
            Bitmap[] got = null;
            try {
                got = source.frames(i);
            } catch (Throwable ignored) {
                // the still picture stays
            }
            final Bitmap[] f = got;
            MAIN.post(() -> {
                WAITING_FRAMES.remove(key);
                if (f == null || f.length < 2) return;
                FRAMES.put(key, f);
                for (TextView r : rows) if (key.equals(r.getTag(com.fadcam.R.id.part_thumb_key))) loop(r, f, fps, px);
            });
        });
    }

    private static void loop(@NonNull TextView row, @NonNull Bitmap[] f, float fps, int px) {
        android.graphics.Rect dst = new android.graphics.Rect();
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        float rate = Math.max(1f, Math.min(20f, fps));
        Drawable moving = new MovingThumb((long) (f.length * 1000f / rate), (c, w, h, at) -> {
            Bitmap b = f[Math.min(f.length - 1, (int) (at * f.length))];
            if (b == null) return;
            dst.set(0, 0, w, h);
            c.drawBitmap(b, null, dst, p);
        });
        moving.setBounds(0, 0, px, px);
        row.setCompoundDrawablesRelative(moving, null, null, null);
    }

    /** A plain list of names where each row gets its picture; a null key leaves a row as a name. For {@code setAdapter}. */
    @NonNull
    public static android.widget.ArrayAdapter<String> listAdapter(@NonNull Context c, @NonNull String[] names,
                                                                  @NonNull Source source) {
        return listAdapter(c, names, source, android.R.layout.simple_list_item_1);
    }

    /** The same with a chosen row layout (for example {@code simple_list_item_multiple_choice} for ticks). */
    @NonNull
    public static android.widget.ArrayAdapter<String> listAdapter(@NonNull Context c, @NonNull String[] names,
                                                                  @NonNull Source source, int rowLayout) {
        return new Names(c, rowLayout, names, source);
    }

    /** The same for a sheet row: the glyph gives way to the picture. */
    public static void onRow(@NonNull SheetKit.Row row, @NonNull String key, @NonNull Callable<Bitmap> loader) {
        if (row.icon != null) row.icon.setVisibility(android.view.View.GONE);
        startOf(row.label, key, loader);
    }

    private static void set(@NonNull TextView row, @Nullable Bitmap b, int px) {
        Drawable d = b == null ? new BitmapDrawable(row.getResources(), blank(px)) : new BitmapDrawable(row.getResources(), b);
        d.setBounds(0, 0, px, px);
        row.setCompoundDrawablesRelative(d, null, null, null);
    }

    /** The picture for a sprite sheet: its first cell (or the first frame of a sequence), fitted into a square. */
    @Nullable
    public static Bitmap sheetCell(@NonNull Context c, @NonNull SpriteSheet sheet, int cell) {
        SpriteSheetRenderer r = SpriteSheetRenderer.load(c, sheet);
        if (r == null) return null;
        Bitmap src = r.isSequence() ? r.frameBitmap(cell) : r.getBitmap();
        if (src == null || src.isRecycled()) return null;
        Rect rc = r.cellRectBitmap(cell);
        rc.intersect(0, 0, src.getWidth(), src.getHeight());
        return square(src, rc);
    }

    /** A sheet's first {@code most} cells in order, small, for a moving preview. Worker thread only. */
    @Nullable
    public static Bitmap[] sheetCells(@NonNull Context c, @NonNull SpriteSheet sheet, int most) {
        int n = Math.min(most, sheet.cellCount());
        if (n < 2) return null;
        SpriteSheetRenderer r = SpriteSheetRenderer.load(c, sheet);
        if (r == null) return null;
        Bitmap[] out = new Bitmap[n];
        for (int i = 0; i < n; i++) {
            Bitmap src = r.isSequence() ? r.frameBitmap(i) : r.getBitmap();
            if (src == null || src.isRecycled()) return null;
            Rect rc = r.cellRectBitmap(i);
            rc.intersect(0, 0, src.getWidth(), src.getHeight());
            out[i] = square(src, rc);
        }
        return out;
    }

    /**
     * The picture for a media clip: a still's own picture, or a video's first frame. Null when the source cannot be opened
     * (the row keeps its blank square). Worker thread only.
     */
    @Nullable
    public static Bitmap mediaFrame(@NonNull Context c, @NonNull android.net.Uri uri) {
        try {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(c, uri);
                Bitmap f = r.getFrameAtTime(0);
                if (f != null) return square(f, new Rect(0, 0, f.getWidth(), f.getHeight()));
            } finally {
                r.release();
            }
        } catch (Exception ignored) {
            // not a video; try it as a picture
        }
        try (java.io.InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeStream(in, null, o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= PX_CAP) sample *= 2;
            try (java.io.InputStream again = c.getContentResolver().openInputStream(uri)) {
                if (again == null) return null;
                android.graphics.BitmapFactory.Options d = new android.graphics.BitmapFactory.Options();
                d.inSampleSize = sample;
                Bitmap b = android.graphics.BitmapFactory.decodeStream(again, null, d);
                return b == null ? null : square(b, new Rect(0, 0, b.getWidth(), b.getHeight()));
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** One frame of a video at {@code ms}, fitted into the small square; null when it cannot be read. Worker thread only. */
    @Nullable
    public static Bitmap videoFrameAt(@NonNull Context c, @NonNull android.net.Uri uri, long ms) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(c, uri);
            Bitmap f = r.getFrameAtTime(Math.max(0L, ms) * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            return f == null ? null : square(f, new Rect(0, 0, f.getWidth(), f.getHeight()));
        } catch (Exception e) {
            return null;
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
                // nothing to release
            }
        }
    }

    /** {@code region} of {@code src}, scaled to fit inside a square with its proportions kept. */
    @Nullable
    public static Bitmap square(@NonNull Bitmap src, @NonNull Rect region) {
        if (region.width() <= 0 || region.height() <= 0) return null;
        int side = Math.min(PX_CAP, Math.max(region.width(), region.height()));
        Bitmap out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        float s = Math.min((float) side / region.width(), (float) side / region.height());
        float w = region.width() * s, h = region.height() * s;
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        new Canvas(out).drawBitmap(src, region, new RectF((side - w) / 2f, (side - h) / 2f, (side + w) / 2f, (side + h) / 2f), p);
        return out;
    }

    private static Bitmap blank(int px) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, px), Math.max(1, px), Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(0x14FFFFFF);   // a faint square, the grey that rows already use
        return b;
    }
}
