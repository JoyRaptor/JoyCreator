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
    private final Paint glyphs = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String clean, quiet, bleep;

    public SoundPainter(@NonNull android.content.Context c) {
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        words.setTextAlign(Paint.Align.CENTER);
        glyphs.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(c));
        glyphs.setTextAlign(Paint.Align.CENTER);
        clean = c.getString(com.fadcam.R.string.sound_clean);
        quiet = c.getString(com.fadcam.R.string.sound_quiet);
        bleep = c.getString(com.fadcam.R.string.sound_bleep);
        words.setTypeface(com.fadcam.ui.type.Type.body(c, com.fadcam.ui.type.Type.BOLD));
    }

    /**
     * The cards on stretches of a sound, as bars under its wave; where the sound itself is not heard the wave is dimmed.
     * One being cleaned fills up as it is made.
     */
    public void stretches(@NonNull Canvas c, @NonNull com.fadcam.ui.faditor.model.AudioClip a, @NonNull List<StretchCards.Making> making,
                          @NonNull X x, float left, float right, float top, float bottom, boolean big) {
        for (StretchEdit.Bar b : StretchEdit.bars(a)) {
            float x0 = Math.max(left, x.of(b.from)), x1 = Math.min(right, x.of(b.to));
            if (x1 <= x0) continue;
            if (b.on && !StretchCards.CLEAN.equals(b.kind)) {
                fill.setColor(Studio.alpha(Studio.GROUND, 0xB3));
                c.drawRect(x0, top, x1, bottom, fill);
            }
            bar(c, b.kind, x.of(b.from), x.of(b.to), left, right, bottom, big, b.on ? 1 : 0);
        }
        for (StretchCards.Making m : making) {
            long[] t = m.in(a) ? StretchEdit.heard(a, m.from, m.to) : null;
            if (t != null) bar(c, StretchCards.CLEAN, x.of(t[0]), x.of(t[1]), left, right, bottom, big, m.done);
        }
    }

    /** How far this music steps back, as the dark that comes down over its wave. */
    public void steps(@NonNull Canvas c, @NonNull com.fadcam.ui.faditor.model.AudioClip a, @NonNull X x, float left, float right,
                      float top, float bottom) {
        com.fadcam.ui.faditor.audio.fx.AudioFxCard k = com.fadcam.ui.faditor.audio.StepBack.card(a);
        if (k == null || !k.enabled || k.curveMs == null || k.curveGain == null) return;
        dip.rewind();
        dip.moveTo(x.of(a.getOffsetMs()), top);
        float last = top;
        for (int i = 0; i < k.curveMs.length; i++) {
            last = top + (bottom - top) * (1 - k.curveGain[i]);
            float px = x.of(a.getOffsetMs() + k.curveMs[i]);
            if (i == 0) dip.lineTo(x.of(a.getOffsetMs()), last);
            dip.lineTo(px, last);
        }
        dip.lineTo(x.of(a.getEndOnTimelineMs()), last);
        dip.lineTo(x.of(a.getEndOnTimelineMs()), top);
        dip.close();
        c.save();
        c.clipRect(Math.max(left, x.of(a.getOffsetMs())), top, Math.min(right, x.of(a.getEndOnTimelineMs())), bottom);
        fill.setColor(Studio.alpha(Studio.GROUND, 0x99));
        c.drawPath(dip, fill);
        c.restore();
    }

    /** Who talks when, over the wave in the colour of their name, and by how much each turn is brought up or down. */
    public void voices(@NonNull Canvas c, @NonNull com.fadcam.ui.faditor.model.AudioClip a, @NonNull List<String> people, @NonNull X x, float left, float right, float top) {
        com.fadcam.ui.faditor.audio.fx.AudioFxCard k = VoicesDesk.card(a);
        if (k == null || !k.enabled || k.turns == null) return;
        words.setTextSize(11 * d);
        for (com.fadcam.ui.faditor.audio.fx.VoiceTurns.Turn t : k.turns) {
            if (t.to <= a.getInPointMs() || t.from >= a.getOutPointMs()) continue;
            float x0 = x.of(SoundWords.at(a, t.from)), x1 = x.of(SoundWords.at(a, t.to));
            if (x1 < left || x0 > right) continue;
            int colour = t.who == null ? Studio.INK : com.fadcam.ui.faditor.transcript.TranscriptPanelView.getSpeakerColor(t.who, people);
            r.set(x0 + d, top, Math.max(x1 - d, x0 + 3 * d), top + 4 * d);
            fill.setColor(colour);
            c.drawRoundRect(r, 2 * d, 2 * d, fill);
            int db = Math.round(k.gainOf(t));
            if (db == 0 || x1 - x0 < 30 * d) continue;
            String s = (db > 0 ? "+" : "\u2212") + Math.abs(db);
            float w = words.measureText(s) / 2 + 5 * d, mid = Math.min(Math.max(x0 + d, left + 4 * d), x1 - d - 2 * w) + w;   // where the turn begins
            r.set(mid - w, top + 7 * d, mid + w, top + 22 * d);
            fill.setColor(Studio.alpha(Studio.GROUND, 0xB3));
            c.drawRoundRect(r, 7.5f * d, 7.5f * d, fill);
            words.setColor(colour);
            c.drawText(s, mid, top + 18.5f * d, words);
        }
    }

    private final android.graphics.Path dip = new android.graphics.Path();

    /** One bar, lit as far as {@code lit}. Clean has a row of its own: it can stand with either of the others. */
    private void bar(@NonNull Canvas c, @NonNull String kind, float x0, float x1, float left, float right, float bottom, boolean big, float lit) {
        if (x1 < left || x0 > right) return;
        boolean cleans = StretchCards.CLEAN.equals(kind);
        float h = (big ? 17 : 4) * d, y1 = bottom - (big ? 3 : 2) * d - (cleans ? 0 : h + (big ? 2 : 1.5f) * d), round = Math.min(h / 2, (x1 - x0) / 2);
        r.set(x0, y1 - h, Math.max(x1, x0 + 3 * d), y1);
        fill.setColor(Studio.INK_OFF);
        c.drawRoundRect(r, round, round, fill);
        if (lit > 0) {
            c.save();
            c.clipRect(r.left, r.top, r.left + r.width() * Math.min(1, lit), r.bottom);
            fill.setColor(Studio.INK);
            c.drawRoundRect(r, round, round, fill);
            c.restore();
        }
        if (!big) return;
        float from = Math.max(left, r.left), to = Math.min(right, r.right), room = to - from;   // the name stays on the screen
        if (room < 20 * d) return;
        String name = cleans ? clean : StretchCards.QUIET.equals(kind) ? quiet : bleep;
        words.setTextSize(11 * d);
        float w = words.measureText(name), all = 17 * d + w;
        boolean both = room > all + 12 * d;
        float at = (from + to) / 2 - (both ? all / 2 - 7 * d : 0), base = r.centerY();
        glyphs.setTextSize(14 * d);
        glyphs.setColor(Studio.ON_GO);
        c.drawText(cleans ? "auto_fix_high" : StretchCards.QUIET.equals(kind) ? "volume_off" : "graphic_eq", at, base + 7 * d, glyphs);
        if (!both) return;
        words.setColor(Studio.ON_GO);
        c.drawText(name, at + 10 * d + w / 2, base + 4 * d, words);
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
