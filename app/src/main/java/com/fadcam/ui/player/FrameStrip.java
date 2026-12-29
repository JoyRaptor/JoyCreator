package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.LruCache;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.player.edit.LiveLook;
import com.fadcam.ui.type.Type;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The frames beside the one under the finger, while a finger goes frame by frame (PLAY-g4, S2): the chosen one in the
 * middle, larger and ringed, those before and after it at its sides, and the time under it. They are read behind the
 * drag, the middle one first; one not read yet is a dark cell in its place.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class FrameStrip extends View {

    private static final float TALL = 84f, SIDE_TALL = 68f, GAP = 2f, FOOT = 30f, CROP = 0.74f;

    private final float d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path round = new Path();
    private final RectF cell = new RectF();
    private final Rect from = new Rect();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<Long, Bitmap> kept = new LruCache<>(48);
    private ExecutorService reader;
    @Nullable private Uri uri;
    @Nullable private LiveLook edits;
    private long offsetMs, lengthMs;
    private float frameMs = 33.3f, aspect = 9 / 16f;
    private volatile long wanted = -1;
    private volatile int run;
    @NonNull private String time = "";

    public FrameStrip(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** @param offsetMs where in the file what plays begins */
    void film(@NonNull Uri film, long offsetMs, long lengthMs, float frameMs, float aspect, @Nullable LiveLook edits) {
        if (edits != this.edits || !film.equals(uri) || offsetMs != this.offsetMs || Math.abs(frameMs - this.frameMs) > 0.01f) {
            kept.evictAll();
            close();
        }
        uri = film;
        this.edits = edits;
        this.offsetMs = offsetMs;
        this.lengthMs = lengthMs;
        this.frameMs = frameMs;
        if (aspect > 0) this.aspect = Math.max(0.5f, Math.min(1.9f, aspect));
    }

    /** The finger is on this moment. */
    void show(long ms, @NonNull String time) {
        this.time = time;
        long f = (long) Math.ceil(ms / frameMs - 0.05);
        if (f != wanted) {
            wanted = f;
            ask();
        }
        invalidate();
    }

    /** How many of the frames on show are read (for the tests). */
    int ready() {
        int n = 0;
        for (int i = -beside(); i <= beside(); i++) if (kept.get(wanted + i) != null) n++;
        return n;
    }

    void close() {
        run++;
        wanted = -1;
        if (reader != null) reader.shutdown();        // the reader lets go of the file itself
        reader = null;
    }

    /** Three before and three after; the cells give way so that all seven fit. */
    private static final int BESIDE = 3;

    private int beside() { return BESIDE; }

    private float fits() {
        float wide = (TALL + 2 * BESIDE * SIDE_TALL) * aspect * CROP * d, room = getWidth() - (16 + 2 * BESIDE * GAP) * d;
        return room <= 0 ? 1f : Math.min(1f, room / wide);
    }

    private void ask() {
        if (reader != null || uri == null) return;      // it looks at `wanted` after every frame
        final int mine = ++run;
        final Uri film = uri;
        final long offset = offsetMs, length = lengthMs;
        final float each = frameMs;
        final LiveLook look = edits;
        final int beside = beside(), tall = Math.round(TALL * d);
        reader = Executors.newSingleThreadExecutor();
        reader.execute(() -> {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(getContext(), film);
                while (mine == run) {
                    long next = -1, mid = wanted;
                    for (int i = 0; i <= 2 * beside && next < 0; i++) {
                        long f = mid + (i % 2 == 0 ? -i / 2 : (i + 1) / 2);
                        if (f >= 0 && f * each < length && kept.get(f) == null) next = f;
                    }
                    if (next < 0) { Thread.sleep(25); continue; }
                    long us = Math.round((next * (double) each + offset) * 1000);
                    Bitmap b = Build.VERSION.SDK_INT >= 27
                            ? r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, tall * 2, tall)
                            : r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (b == null) b = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565);
                    else if (b.getHeight() > tall * 1.5f) b = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * tall / b.getHeight()), tall, true);
                    if (look != null) b = edited(b, look, tall);
                    if (mine != run) break;
                    kept.put(next, b);
                    main.post(this::invalidate);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception | OutOfMemoryError e) {
                FLog.w("FrameStrip", "frames not read: " + e);
            } finally {
                try { r.release(); } catch (Exception ignored) { }
            }
        });
    }

    /** The frame as the player shows it: turned, cropped and coloured by the edits that are not rendered yet. */
    private static Bitmap edited(Bitmap b, LiveLook l, int tall) {
        double[] c = l.colour();
        if (b.getWidth() <= 1 || (!l.moves() && c == null)) return b;
        Matrix m = new Matrix();
        int w = b.getWidth(), h = b.getHeight();
        if (l.moves() && l.out.width > 0 && l.out.height > 0) {
            double[] a = l.affine();
            m.setScale((float) l.baseW / w, (float) l.baseH / h);
            Matrix steps = new Matrix();
            steps.setValues(new float[]{(float) a[0], (float) a[1], (float) a[2], (float) a[3], (float) a[4], (float) a[5], 0, 0, 1});
            m.postConcat(steps);
            float s = tall / (float) l.out.height;
            m.postScale(s, s);
            w = Math.max(1, Math.round(l.out.width * s));
            h = tall;
        }
        Bitmap o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(o).drawBitmap(b, m, c != null ? LiveEffects.paint(c) : new Paint(Paint.FILTER_BITMAP_FLAG));
        return o;
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round((TALL + FOOT) * d)); }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (wanted < 0) return;
        float mid = getWidth() / 2f, k = CROP * fits(), big = TALL * aspect * k * d, small = SIDE_TALL * aspect * k * d;
        for (int i = beside(); i >= 1; i--) {
            float x = big / 2f + GAP * d + (i - 1) * (small + GAP * d);
            draw(c, wanted - i, mid - x - small, small, false);
            draw(c, wanted + i, mid + x, small, false);
        }
        draw(c, wanted, mid - big / 2f, big, true);
        paint.setTypeface(Type.mono(getContext(), Type.MEDIUM));
        paint.setTextSize(13 * d);
        paint.setTextAlign(Paint.Align.CENTER);
        float half = paint.measureText(time) / 2f + 12 * d, top = (TALL + 6) * d;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xD6111114);
        c.drawRoundRect(mid - half, top, mid + half, top + 22 * d, 11 * d, 11 * d, paint);
        paint.setColor(Studio.INK);
        c.drawText(time, mid, top + 15.5f * d, paint);
    }

    private void draw(Canvas c, long frame, float x, float wide, boolean chosen) {
        if (frame < 0 || frame * frameMs >= lengthMs) return;
        float tall = (chosen ? TALL : SIDE_TALL) * d, top = (TALL * d - tall) / 2f;
        cell.set(x, top, x + wide, top + tall);
        round.reset();
        round.addRoundRect(cell, 6 * d, 6 * d, Path.Direction.CW);
        c.save();
        c.clipPath(round);
        c.drawColor(Studio.RAISED);
        Bitmap b = kept.get(frame);
        if (b != null && b.getWidth() > 1) {
            float s = Math.max(wide / b.getWidth(), tall / b.getHeight());
            int w = Math.round(wide / s), h = Math.round(tall / s);
            from.set((b.getWidth() - w) / 2, (b.getHeight() - h) / 2, (b.getWidth() + w) / 2, (b.getHeight() + h) / 2);
            paint.setAlpha(chosen ? 255 : 178);
            c.drawBitmap(b, from, cell, paint);
            paint.setAlpha(255);
        }
        c.restore();
        if (!chosen) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * d);
        paint.setColor(Studio.ARMED);
        c.drawPath(round, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
