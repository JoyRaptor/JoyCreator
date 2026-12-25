package com.fadcam.ui.faditor.timeline;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * The film's clips as a row of tiles, to be put in another order: it lies over the whole timeline while it is open. The
 * strip at the foot shows every clip at its length; with more tiles than fit, a finger on it goes to that part of the row,
 * also with a tile in hand.
 */
final class ReorderWindow {

    /** The timeline underneath. Clips are named by the place they have now. */
    interface Film {
        int clips();
        long lengthMs(int clip);
        /** A picture of it, or null while there is none yet. */
        @Nullable Bitmap picture(int clip);
        /** Whether its file is gone, so that it can be linked again from here. */
        boolean lost(int clip);
        /** How high the strip is, in pixels. */
        float stripHeight();
        /** The purple line where a thing will land, the same everywhere on the timeline. */
        void seam(@NonNull Canvas canvas, float x, float top, float bottom);
        void link(int clip);
        /** A button was pressed. {@code done}: what {@link #moves} says is wanted. */
        void close(boolean done);
    }

    interface Move { void to(int from, int to); }

    private static final int TICK_MS = 16;

    private final View on;
    private final Film film;
    private final float dp, side, gap, bar;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), word = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path round = new Path();
    private final RectF cancel = new RectF(), link = new RectF(), done = new RectF(), strip = new RectF();
    /** The clips, in the order they stand in now. */
    private final List<Integer> order = new ArrayList<>();
    /** The clip it was opened on. */
    private int about;
    /** The place in {@link #order} whose tile the finger holds, or -1, and where the finger is. */
    private int held = -1;
    private float fingerX, fingerY;
    private float tile, first, middle, scroll, most;
    private boolean onStrip, sliding;

    ReorderWindow(@NonNull View on, @NonNull Film film) {
        this.on = on;
        this.film = film;
        dp = on.getResources().getDisplayMetrics().density;
        side = 14 * dp;
        gap = 8 * dp;
        bar = 36 * dp;
        word.setTextSize(14 * dp);
        word.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
    }

    void open(int clip) {
        order.clear();
        for (int i = 0; i < film.clips(); i++) order.add(i);
        about = clip;
        held = -1;
        scroll = most = 0;
        onStrip = false;
    }

    /** Leaves nothing running. */
    void shut() {
        stopSliding();
        held = -1;
        order.clear();
    }

    /** What was changed, as moves of one clip at a time from the order the film still has. */
    void moves(@NonNull Move move) {
        List<Integer> now = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) now.add(i);
        for (int to = 0; to < order.size(); to++) {
            int from = now.indexOf(order.get(to));
            if (from == to) continue;
            move.to(from, to);
            now.add(to, now.remove(from));
        }
    }

    // ── what it looks like ──

    void draw(@NonNull Canvas canvas) {
        int n = order.size();
        if (n == 0) return;
        float w = on.getWidth(), h = on.getHeight();
        fill(canvas, 0, 0, w, h, Studio.alpha(Studio.SURFACE, 0xE0));
        fill(canvas, 0, 0, w, bar, Studio.PANEL);
        drawBar(canvas, w);
        layOut(n, w, h);

        int landing = held < 0 ? -1 : landing();
        for (int i = 0, at = 0; i < n; i++) {
            if (i == held) continue;
            float x = left(landing >= 0 && at >= landing ? at + 1 : at);   // the others make room
            at++;
            if (x + tile >= 0 && x <= w) drawTile(canvas, x, middle - tile / 2, order.get(i), Studio.LINE);
        }
        if (held >= 0) {
            film.seam(canvas, left(landing) - gap / 2, middle - tile / 2 - 4 * dp, middle + tile / 2 + 4 * dp);
            float x = fingerX - tile / 2, y = fingerY - tile / 2;
            drawTile(canvas, x, y, order.get(held), Studio.OFF);
            ring(2.5f * dp, Studio.ARMED);
            canvas.drawRoundRect(x, y, x + tile, y + tile, 8 * dp, 8 * dp, paint);
        }
        drawStrip(canvas, w, h);
    }

    private void drawBar(Canvas canvas, float w) {
        float y = bar / 2 + word.getTextSize() / 3;
        String no = "✕  Cancel", yes = "Done", again = "Link", title = "Reorder";
        cancel.set(0, 0, word.measureText(no) + 2 * side, bar);
        done.set(w - word.measureText(yes) - 2 * side, 0, w, bar);
        write(canvas, no, side, y, Paint.Align.LEFT, Studio.ARMED);
        write(canvas, yes, w - side, y, Paint.Align.RIGHT, Studio.ARMED);
        link.setEmpty();
        float centre = w / 2;
        if (about >= 0 && about < film.clips() && film.lost(about)) {
            float x = cancel.right + side;
            link.set(x - side / 2, 0, x + word.measureText(again) + side / 2, bar);
            write(canvas, again, x, y, Paint.Align.LEFT, Studio.DANGER);
            centre = (link.right + done.left) / 2;
        }
        write(canvas, title, centre, y, Paint.Align.CENTER, Studio.alpha(Studio.INK, 0xAA));
    }

    /** As big as fits, all of them beside each other; too many, and the row is longer than the window. */
    private void layOut(int n, float w, float h) {
        float room = w - 2 * side;
        tile = Math.max(36 * dp, Math.min(0.8f * (h - bar - 16 * dp), (room - (n - 1) * gap) / n));
        float row = n * tile + (n - 1) * gap;
        most = Math.max(0, row - room);
        first = most > 0 ? side : (w - row) / 2;
        scroll = within(scroll, most);
        middle = (bar + h) / 2;
    }

    private void drawTile(Canvas canvas, float x, float y, int clip, int back) {
        RectF r = new RectF(x, y, x + tile, y + tile);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(back);
        canvas.drawRoundRect(r, 8 * dp, 8 * dp, paint);
        Bitmap picture = film.picture(clip);
        if (picture != null) {
            canvas.save();
            round.reset();
            round.addRoundRect(r, 8 * dp, 8 * dp, Path.Direction.CW);
            canvas.clipPath(round);
            float big = Math.max(tile / picture.getWidth(), tile / picture.getHeight()) / 2;
            float hw = big * picture.getWidth(), hh = big * picture.getHeight();
            canvas.drawBitmap(picture, null, new RectF(r.centerX() - hw, r.centerY() - hh, r.centerX() + hw, r.centerY() + hh), null);
            canvas.drawColor(Studio.alpha(Studio.GROUND, 0x55));   // for the number
            canvas.restore();
        }
        write(canvas, String.valueOf(clip + 1), r.centerX(), r.centerY() + word.getTextSize() / 3, Paint.Align.CENTER, Studio.alpha(Studio.INK, 0xDD));
    }

    private void drawStrip(Canvas canvas, float w, float h) {
        long all = 0;   // laid end to end: how clips blend is worked out again after the drop
        for (int clip : order) all += film.lengthMs(clip);
        float margin = 8 * dp, wide = w - 2 * margin, foot = h - 6 * dp;
        if (all <= 0 || wide <= 0) return;
        strip.set(margin, foot - Math.max(6 * dp, film.stripHeight() - 6 * dp), margin + wide, foot);
        float hair = Math.min(1.5f * dp, wide / (order.size() * 8f));
        paint.setStyle(Paint.Style.FILL);
        long before = 0;
        for (int i = 0; i < order.size(); i++) {
            float x = margin + wide * before / all;
            before += film.lengthMs(order.get(i));
            paint.setColor(i == held ? Studio.GO : Studio.INK_OFF);
            canvas.drawRoundRect(x, i == held ? strip.top - 2 * dp : strip.top, Math.max(x + 1, margin + wide * before / all - hair), foot, 2 * dp, 2 * dp, paint);
        }
        if (most <= 0) return;
        // which part of the row is in the window
        float room = w - 2 * side, row = most + room;
        float a = margin + wide * scroll / row, b = margin + wide * Math.min(1, (scroll + room) / row);
        if (onStrip) fill(canvas, a, strip.top - 2 * dp, b, foot + 2 * dp, Studio.alpha(Studio.ARMED, 0x33));
        ring(Math.max(1, dp), Studio.ARMED);
        canvas.drawRect(a, strip.top - 2 * dp, b, foot + 2 * dp, paint);
    }

    private void fill(Canvas canvas, float l, float t, float r, float b, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawRect(l, t, r, b, paint);
    }

    private void ring(float wide, int colour) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(wide);
        paint.setColor(colour);
    }

    private void write(Canvas canvas, String what, float x, float y, Paint.Align from, int colour) {
        word.setTextAlign(from);
        word.setColor(colour);
        canvas.drawText(what, x, y, word);
    }

    private float left(int place) { return first + place * (tile + gap) - scroll; }

    /** Where the held tile lands, counted without it. */
    private int landing() {
        int to = 0;
        while (to < order.size() && fingerX >= left(to) + tile / 2) to++;
        return to > held ? to - 1 : to;
    }

    /** For tests: the middle of the tile at this place, how far apart tiles are, and the place that is held. */
    float[] tileAt(int place) { return new float[]{left(place) + tile / 2, middle, tile + gap, held}; }

    // ── what a finger does ──

    void touch(@NonNull MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down(x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                fingerX = x;
                fingerY = y;
                if (held >= 0) {
                    onStrip = most > 0 && y >= strip.top - 8 * dp;
                    if (!onStrip && slideBy() != 0) startSliding(); else stopSliding();
                }
                if (onStrip) goTo(x);
                if (onStrip || held >= 0) on.invalidate();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                stopSliding();
                if (held >= 0) {
                    int to = landing();
                    order.add(to, order.remove(held));
                    held = -1;
                }
                onStrip = false;
                on.invalidate();
                break;
            default:
        }
    }

    private void down(float x, float y) {
        if (cancel.contains(x, y)) {
            film.close(false);
            return;
        }
        if (link.contains(x, y)) {
            int clip = about;
            film.link(clip);
            film.close(false);
            return;
        }
        if (done.contains(x, y)) {
            film.close(true);
            return;
        }
        for (int i = 0; i < order.size(); i++) {
            if (x < left(i) || x > left(i) + tile || Math.abs(y - middle) > tile / 2) continue;
            held = i;
            fingerX = left(i) + tile / 2;   // it lifts where it stands and follows from the first move on
            fingerY = middle;
            on.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            on.invalidate();
            return;
        }
        if (most > 0 && y >= strip.top - 12 * dp) {
            onStrip = true;
            goTo(x);
            on.invalidate();
        }
    }

    private void goTo(float x) { scroll = within((x - strip.left) / strip.width(), 1) * most; }

    // ── a tile held at the window's edge moves the row along ──

    private final Runnable slide = new Runnable() {
        @Override public void run() {
            float by = slideBy();
            if (held < 0 || by == 0) {
                sliding = false;
                return;
            }
            scroll = within(scroll + by, most);
            on.invalidate();
            on.postDelayed(this, TICK_MS);
        }
    };

    /** Faster the nearer the edge; 0 away from it. */
    private float slideBy() {
        float zone = 60 * dp, fast = 12 * dp, right = on.getWidth() - fingerX;
        if (most <= 0) return 0;
        return fingerX < zone ? -fast * (1 - fingerX / zone) : right < zone ? fast * (1 - right / zone) : 0;
    }

    private void startSliding() {
        if (sliding) return;
        sliding = true;
        on.post(slide);
    }

    private void stopSliding() {
        sliding = false;
        on.removeCallbacks(slide);
    }

    private static float within(float v, float top) { return Math.max(0, Math.min(top, v)); }
}
