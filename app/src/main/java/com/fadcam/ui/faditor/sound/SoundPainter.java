package com.fadcam.ui.faditor.sound;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;

import java.util.List;

/** What is drawn over a wave, the same in the close-up and on the timeline: the marks, the seams, the picked stretch. */
public final class SoundPainter {

    /** A timeline moment to a place across the canvas. */
    public interface X { float of(long ms); }

    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    public SoundPainter(@NonNull android.content.Context c) {
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        words.setTextAlign(Paint.Align.CENTER);
        words.setTypeface(com.fadcam.ui.type.Type.body(c, com.fadcam.ui.type.Type.BOLD));
    }

    public void marks(@NonNull Canvas c, @NonNull SoundFocus f, @NonNull X x, float left, float right, float top, float bottom,
                      boolean big) {
        for (SoundMarks.Mark m : f.marks()) {
            float a = x.of(m.from), b = x.of(m.to);
            if (b < left || a > right) continue;
            boolean goes = !f.keeps(m);
            fill.setColor(goes ? Studio.alpha(Studio.CAREFUL, 0x4D) : Studio.alpha(Studio.INK, 0x14));
            c.drawRect(a, top, b, bottom, fill);
            float w = big ? 26 * d : 9 * d, h = big ? 22 * d : 9 * d, mid = (a + b) / 2f;
            fill.setColor(goes ? Studio.CAREFUL : Studio.INK_OFF);
            r.set(mid - w / 2, top + 2 * d, mid + w / 2, top + 2 * d + h);
            c.drawRoundRect(r, big ? 7 * d : 3 * d, big ? 7 * d : 3 * d, fill);
            if (!big) continue;
            words.setTextSize(11 * d);
            words.setColor(goes ? Studio.ON_GO : Studio.INK);
            String s = !goes ? "✓" : m.kind == SoundMarks.Kind.GAP ? "–" : m.kind == SoundMarks.Kind.UM ? "um" : "×2";
            c.drawText(s, mid, r.centerY() + 4 * d, words);
        }
    }

    /** A dark line where a piece was cut out, and a + to put it back; the + only where a finger can tell it from the next. */
    public void seams(@NonNull Canvas c, @NonNull List<Seams.Seam> seams, @NonNull X x, float left, float right, float top,
                      float bottom, boolean big) {
        float size = (big ? 9 : 6) * d;
        for (int i = 0; i < seams.size(); i++) {
            float at = x.of(seams.get(i).atMs);
            if (at < left - 20 * d || at > right + 20 * d) continue;
            fill.setColor(Studio.GROUND);
            c.drawRect(at - 1.5f * d, top, at + 1.5f * d, bottom, fill);
            if (!apart(seams, i, x, big)) continue;
            float y = bottom - size - 2 * d;
            fill.setColor(Studio.INK);
            c.drawCircle(at, y, size, fill);
            line.setColor(Studio.ON_GO);
            line.setStrokeWidth((big ? 2f : 1.5f) * d);
            float k = size * 0.5f;
            c.drawLine(at - k, y, at + k, y, line);
            c.drawLine(at, y - k, at, y + k, line);
        }
    }

    /** Whether seam {@code i} has room for a finger. */
    private boolean apart(@NonNull List<Seams.Seam> s, int i, @NonNull X x, boolean big) {
        float at = x.of(s.get(i).atMs), room = (big ? 24 : 32) * d;
        return (i == 0 || !s.get(i).left.equals(s.get(i - 1).right) || at - x.of(s.get(i - 1).atMs) >= room)
                && (i + 1 >= s.size() || !s.get(i + 1).left.equals(s.get(i).right) || x.of(s.get(i + 1).atMs) - at >= room);
    }

    /** The seam whose + is under a finger at {@code px}; null when there is none. */
    @androidx.annotation.Nullable
    public Seams.Seam seamAt(@NonNull List<Seams.Seam> seams, @NonNull X x, float px, boolean big) {
        Seams.Seam best = null;
        float near = (big ? 20 : 16) * d;
        for (int i = 0; i < seams.size(); i++) {
            float off = Math.abs(x.of(seams.get(i).atMs) - px);
            if (off < near && apart(seams, i, x, big)) { near = off; best = seams.get(i); }
        }
        return best;
    }

    /** The picked stretch with its two handles, or where a stretch was marked to start, up to {@code playhead}. */
    public void picked(@NonNull Canvas c, @NonNull SoundFocus f, @NonNull X x, long playhead, float top, float bottom,
                       boolean big) {
        if (f.markedAt() >= 0) {
            float a = x.of(f.markedAt()), b = x.of(playhead);
            fill.setColor(Studio.alpha(Studio.ARMED, 0x40));
            c.drawRect(Math.min(a, b), top, Math.max(a, b), bottom, fill);
            fill.setColor(Studio.ARMED);
            c.drawRect(a - 1.5f * d, top, a + 1.5f * d, bottom, fill);
        }
        if (!f.picked()) return;
        float a = x.of(f.from()), b = x.of(f.to());
        fill.setColor(Studio.alpha(Studio.ARMED, 0x3D));
        c.drawRect(a, top, b, bottom, fill);
        fill.setColor(Studio.ARMED);
        c.drawRect(a - 1.5f * d, top, a + 1.5f * d, bottom, fill);
        c.drawRect(b - 1.5f * d, top, b + 1.5f * d, bottom, fill);
        if (!big) return;
        float mid = (top + bottom) / 2f, w = 16 * d, h = 20 * d;
        r.set(a - w + 1.5f * d, mid - h, a + 1.5f * d, mid + h);
        c.drawRoundRect(r, 6 * d, 6 * d, fill);
        r.set(b - 1.5f * d, mid - h, b + w - 1.5f * d, mid + h);
        c.drawRoundRect(r, 6 * d, 6 * d, fill);
    }
}
