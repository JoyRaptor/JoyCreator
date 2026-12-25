package com.fadcam.forensics.service;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * One picture of a moment: the thing cut out of the camera's picture, turned the way the film is, with when it was taken in its
 * corner. {@link #look} says roughly what it shows, so that the same picture is not kept twice.
 */
final class MomentPicture {

    final byte[] jpeg;
    final long look;

    private MomentPicture(byte[] jpeg, long look) {
        this.jpeg = jpeg;
        this.look = look;
    }

    /** What the camera saw at one look; everything found in it is cut from the same opened picture. Close it when done. */
    static final class Frame implements AutoCloseable {
        private final Context app;
        private final byte[] jpeg;
        private final int turn;
        private Bitmap open;
        private boolean unreadable;

        /** @param turn how far the camera's picture is turned to stand as in the film, in degrees */
        Frame(@NonNull Context app, @Nullable byte[] jpeg, int turn) {
            this.app = app;
            this.jpeg = jpeg;
            this.turn = turn;
        }

        boolean none() { return unreadable || jpeg == null || jpeg.length == 0; }

        /** Null when the picture cannot be read or the phone has no memory for it: the next look tries again. */
        @Nullable
        MomentPicture of(@NonNull MomentRules.Place thing, long takenAt) {
            if (none()) return null;
            Bitmap cut = null;
            try {
                if (open == null) open = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                if (open == null) {
                    unreadable = true;
                    return null;
                }
                int[] box = MomentRules.cut(thing, open.getWidth(), open.getHeight());
                Matrix turned = null;
                if (turn != 0) {
                    turned = new Matrix();
                    turned.postRotate(turn);
                }
                cut = Bitmap.createBitmap(open, box[0], box[1], box[2], box[3], turned, true);
                if (cut == open || !cut.isMutable()) {
                    Bitmap own = cut.copy(Bitmap.Config.ARGB_8888, true);
                    if (cut != open) cut.recycle();
                    cut = own;
                }
                stamp(app, cut, takenAt);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (!cut.compress(Bitmap.CompressFormat.JPEG, 84, out)) return null;
                return new MomentPicture(out.toByteArray(), look(cut));
            } catch (RuntimeException | OutOfMemoryError e) {
                com.fadcam.FLog.w("MomentPicture", "This picture could not be made", e);
                return null;
            } finally {
                if (cut != null) cut.recycle();
            }
        }

        @Override
        public void close() {
            if (open != null) open.recycle();
            open = null;
        }
    }

    // ── the stamp ──

    private static Typeface face;

    /** Small, at the top: who took it and when. On a narrow picture in two lines, and the time is the last thing to go. */
    private static void stamp(Context app, Bitmap on, long takenAt) {
        int w = on.getWidth(), h = on.getHeight();
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.WHITE);
        ink.setShadowLayer(1.4f, 0f, 0.6f, Color.BLACK);
        if (face == null) {
            try {
                face = Typeface.createFromAsset(app.getAssets(), "ubuntu_regular.ttf");
            } catch (RuntimeException e) {
                face = Typeface.DEFAULT_BOLD;
            }
        }
        ink.setTypeface(face);
        int edge = Math.max(1, Math.round(Math.min(w, h) * 0.0035f));
        float big = Math.max(8f, Math.min(13f, w * 0.026f)), small = Math.max(7f, big * 0.75f);
        Date at = new Date(Math.max(0L, takenAt));
        String who = app.getString(R.string.watermark_captured_by).replace('\n', ' ');
        String day = new SimpleDateFormat("dd/MMM/yyyy", Locale.ENGLISH).format(at);
        String time = new SimpleDateFormat("hh:mm:ss a", Locale.ENGLISH).format(at);
        for (List<String> lines : MomentRules.stamps(who, day, time)) {
            for (float size = big; ; size = Math.max(small, size - 1f)) {
                ink.setTextSize(size);
                Paint.FontMetrics m = ink.getFontMetrics();
                float line = m.descent - m.ascent, widest = 0;
                for (String s : lines) widest = Math.max(widest, ink.measureText(s));
                // Two lines may take a third of the picture, one line whatever there is.
                if (widest <= w - 2 * edge && (lines.size() == 1 || lines.size() * line <= h / 3f)) {
                    Canvas c = new Canvas(on);
                    for (int i = 0; i < lines.size(); i++) c.drawText(lines.get(i), edge, edge - m.ascent + i * line, ink);
                    return;
                }
                if (size <= small) break;
            }
        }
    }

    // ── what it shows ──

    /** 64 yes-or-noes: at each of 8 by 8 places, whether it is lighter than the place to its right. */
    private static long look(Bitmap of) {
        Bitmap tiny = Bitmap.createScaledBitmap(of, 9, 8, true);
        int[] px = new int[72];
        tiny.getPixels(px, 0, 9, 0, 0, 9, 8);
        if (tiny != of) tiny.recycle();
        long out = 0;
        for (int i = 0; i < 64; i++) {
            int at = i / 8 * 9 + i % 8;
            if (light(px[at]) > light(px[at + 1])) out |= 1L << i;
        }
        return out;
    }

    private static int light(int argb) { return (Color.red(argb) * 3 + Color.green(argb) * 6 + Color.blue(argb)) / 10; }

    static int apart(long a, long b) { return Long.bitCount(a ^ b); }
}
