package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache;
import com.fadcam.ui.faditor.waveform.TapeTileCache;
import com.fadcam.ui.faditor.waveform.TapeWaveformStyle;
import com.fadcam.ui.type.Type;

import java.util.List;

/**
 * The wave around the playhead, big enough to touch, with the words under the sound that made them (W1-P014, pick A4).
 * Slide to move, hold and sweep to pick a stretch, tap a word to pick it, tap a + to put a cut back, tap a mark to keep it.
 */
@SuppressLint("ViewConstructor")
public final class CloseUpView extends View {

    /** What it shows, asked each time it draws. */
    public interface Source {
        @Nullable AudioClip voice();
        @NonNull List<AudioClip> lane();
        @NonNull SoundWords words();
        @NonNull List<Seams.Seam> seams();
        /** The stretches being cleaned. */
        @NonNull List<StretchCards.Making> making();
        long playheadMs();
        long endMs();
        @Nullable BandedTimelineWaveformCache.Shaped tape(@NonNull AudioClip a);
        @NonNull TapeWaveformStyle style();
        /** The nearest quiet spot. */
        long quietEdge(long ms);
        /** Moves the playhead; {@code done} when the finger has lifted. */
        void scrub(long ms, boolean done);
        void putBack(@NonNull Seams.Seam s);
    }

    /** How long a second is drawn. */
    static final float DP_PER_S = 112f;
    /** The same hold that picks a thing up on the timeline. */
    static final long HOLD_MS = 450;
    private static final float WORD_ROW_DP = 24f;

    private final Source src;
    private final SoundFocus focus;
    private final SoundPainter painter;
    private final TapeTileCache tiles;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private float slop;

    private enum Do { NOTHING, WAIT, SCRUB, SWEEP, FROM, TO }
    private Do now = Do.NOTHING;
    private float downX, downY, lastX;
    private long downPlayhead, sweepStart;
    private final Runnable hold = this::startSweep;
    private final Runnable push = this::pushAtEdge;

    public CloseUpView(@NonNull Context c, @NonNull Source src, @NonNull SoundFocus focus) {
        super(c);
        this.src = src;
        this.focus = focus;
        painter = new SoundPainter(c);
        d = c.getResources().getDisplayMetrics().density;
        tiles = new TapeTileCache(d);
        text.setTypeface(Type.body(c, Type.MEDIUM));
        text.setTextSize(15 * c.getResources().getDisplayMetrics().scaledDensity);
        setContentDescription(c.getString(R.string.sound_closeup_desc));
        focus.addListener(this::invalidate);
    }

    private float pxPerMs() { return DP_PER_S * d / 1000f; }

    private float waveBottom() { return getHeight() - 2 * WORD_ROW_DP * d - 6 * d; }

    private float x(long ms) { return getWidth() / 2f + (ms - src.playheadMs()) * pxPerMs(); }

    private long at(float px) {
        return Math.max(0, src.playheadMs() + Math.round((px - getWidth() / 2f) / pxPerMs()));
    }

    // ── drawing ──────────────────────────────────────────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        AudioClip voice = src.voice();
        if (voice == null) return;
        float w = getWidth(), top = 4 * d, bottom = waveBottom();
        for (AudioClip a : src.lane()) {
            float x0 = x(a.getOffsetMs()), x1 = x(a.getEndOnTimelineMs());
            if (x1 < 0 || x0 > w) continue;
            r.set(x0, top, x1, bottom);
            c.save();
            c.clipRect(Math.max(0, x0), top, Math.min(w, x1), bottom);
            BandedTimelineWaveformCache.Shaped t = src.tape(a);
            if (t != null) {
                tiles.forSound(a, !a.isMuted()).draw(c, r, t.raw, t.tape, t.serial, src.style(), a.getInPointMs(), Math.max(1, a.getSourceSpanMs()),
                        a.getId(), 0, w);
            } else {
                rough(c, a, x0, x1, top, bottom);
            }
            fill.setColor(Studio.alpha(Studio.GROUND, 0xB3));
            for (long[] g : a.getRemovedSpans()) {
                c.drawRect(x(SoundWords.at(a, g[0])), top, x(SoundWords.at(a, g[1])), bottom, fill);
            }
            c.restore();
        }
        for (AudioClip a : src.lane()) painter.steps(c, a, this::x, 0, w, top, bottom);
        for (AudioClip a : src.lane()) painter.stretches(c, a, src.making(), this::x, 0, w, top, bottom, true);
        for (AudioClip a : src.lane()) painter.voices(c, a, src.words().people, this::x, 0, w, top);
        painter.marks(c, focus, this::x, 0, w, top, bottom, true);
        painter.picked(c, focus, this::x, src.playheadMs(), top, bottom, true);
        words(c, bottom + 4 * d);
        fill.setColor(Studio.LIVE);
        c.drawRect(w / 2f - d, 0, w / 2f + d, bottom + 2 * d, fill);
        painter.seams(c, src.seams(), this::x, 0, w, top, bottom, true);   // over the playhead, which stands there after a cut
    }

    /** Before the sound is read in full: the plain wave the project already has, or a line. */
    private void rough(@NonNull Canvas c, @NonNull AudioClip a, float x0, float x1, float top, float bottom) {
        int[] v = a.getWaveform();
        float mid = (top + bottom) / 2f, half = (bottom - top) / 2f - 2 * d, step = 3 * d;
        fill.setColor(Studio.alpha(Studio.AUDIO, 0x80));
        int max = 1;
        if (v != null) for (int i : v) max = Math.max(max, i);
        for (float x = Math.max(0, x0); x < Math.min(getWidth(), x1); x += step) {
            float h = d;
            if (v != null && v.length > 0 && a.getSourceDurationMs() > 0) {
                long s = a.timelineToSourceMs(at(x));
                int i = (int) Math.max(0, Math.min(v.length - 1, s * v.length / a.getSourceDurationMs()));
                h = Math.max(d, half * v[i] / max);
            }
            c.drawRect(x, mid - h, x + 1.6f * d, mid + h, fill);
        }
    }

    private void words(@NonNull Canvas c, float top) {
        float w = getWidth(), row = WORD_ROW_DP * d;
        float[] taken = {-1e9f, -1e9f};
        Paint.FontMetrics fm = text.getFontMetrics();
        long head = src.playheadMs();
        for (SoundWords.Word k : src.words().words) {
            if (k.gone) continue;
            float a = x(k.from);
            if (a > w) break;
            if (a < -w) continue;   // a talk has thousands: only the ones near the screen are measured
            float len = text.measureText(k.text);
            int line = a >= taken[0] ? 0 : a >= taken[1] ? 1 : taken[0] <= taken[1] ? 0 : 1;
            a = Math.max(a, taken[line]);
            taken[line] = a + len + 7 * d;
            if (a + len < 0) continue;
            SoundMarks.Mark m = focus.finding() ? focus.markAt((k.from + k.to) / 2, 0) : null;
            boolean picked = focus.picked() && k.to - 20 > focus.from() && k.from + 20 < focus.to();
            boolean going = m != null && !focus.keeps(m);
            float y = top + line * row;
            if (picked || going) {
                fill.setColor(picked ? Studio.ARMED : Studio.CAREFUL);
                r.set(a - 3 * d, y + d, a + len + 3 * d, y + row - d);
                c.drawRoundRect(r, 5 * d, 5 * d, fill);
            }
            text.setColor(picked || going ? Studio.ON_GO : k.struck ? Studio.INK_FAINT
                    : k.speaker != null ? TranscriptPanelView.getSpeakerColor(k.speaker, src.words().people)
                    : head >= k.from && head < k.to ? Studio.LIVE : Studio.INK);
            float base = y + (row - fm.ascent - fm.descent) / 2f;
            c.drawText(k.text, a, base, text);
            if (k.struck) c.drawRect(a, y + row / 2f, a + len, y + row / 2f + 1.5f * d, text);
            else if (!picked && !going && src.words().ums.contains(k.index)) {
                fill.setColor(Studio.CAREFUL);
                c.drawRect(a, base + 3 * d, a + len, base + 5 * d, fill);
            }
        }
    }

    // ── touch ────────────────────────────────────────────────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (src.voice() == null) return false;
        lastX = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = e.getX();
                downY = e.getY();
                slop = com.fadcam.ui.faditor.pick.HoldSlop.px(e, d);
                downPlayhead = src.playheadMs();
                now = Do.WAIT;
                if (focus.picked()) {
                    float a = x(focus.from()) - 7 * d, b = x(focus.to()) + 7 * d, near = 24 * d;
                    if (Math.min(Math.abs(downX - a), Math.abs(downX - b)) < near && downY < waveBottom()) {
                        now = Math.abs(downX - a) < Math.abs(downX - b) ? Do.FROM : Do.TO;
                        return true;
                    }
                }
                if (!focus.finding()) postDelayed(hold, HOLD_MS);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (now == Do.WAIT && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) {
                    removeCallbacks(hold);
                    now = Do.SCRUB;
                    downX = e.getX();
                    downPlayhead = src.playheadMs();
                }
                if (now == Do.SCRUB) scrubTo(false);
                else if (now != Do.WAIT) { grow(); removeCallbacks(push); post(push); }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                removeCallbacks(push);
                Do was = now;
                now = Do.NOTHING;
                if (was == Do.SCRUB) scrubTo(true);
                else if (was == Do.SWEEP || was == Do.FROM || was == Do.TO) settle(was);
                else if (was == Do.WAIT && e.getActionMasked() == MotionEvent.ACTION_UP) tap(e.getX(), e.getY());
                return true;
            default:
                return true;
        }
    }

    private void scrubTo(boolean done) {
        long ms = downPlayhead - Math.round((lastX - downX) / pxPerMs());
        src.scrub(Math.max(0, Math.min(src.endMs(), ms)), done);
        invalidate();
    }

    private void startSweep() {
        if (now != Do.WAIT) return;
        now = Do.SWEEP;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        SoundWords.Word k = src.words().playingAt(at(downX), 0);
        sweepStart = at(downX);
        if (k != null) focus.pickWords(k.from - 30, k.to + 30, k.index, k.index);
        else focus.pick(sweepStart, sweepStart + SoundFocus.LEAST_MS);
    }

    private void grow() {
        long t = Math.min(src.endMs(), at(lastX));
        if (now == Do.SWEEP) {
            if (Math.abs(lastX - downX) > slop || focus.oneWord() < 0) focus.pick(sweepStart, t);
        } else if (now == Do.FROM) focus.pick(Math.min(t, focus.to() - SoundFocus.LEAST_MS), focus.to());
        else if (now == Do.TO) focus.pick(focus.from(), Math.max(t, focus.from() + SoundFocus.LEAST_MS));
    }

    /** A finger near the side of the screen moves the sound along under it, so a stretch can be longer than the screen. */
    private void pushAtEdge() {
        if (now != Do.SWEEP && now != Do.FROM && now != Do.TO) return;
        float room = 36 * d, over = lastX < room ? lastX - room : lastX > getWidth() - room ? lastX - getWidth() + room : 0;
        if (over == 0) return;
        long ms = src.playheadMs() + Math.round(over / room * 14 * d / pxPerMs() / 2);
        src.scrub(Math.max(0, Math.min(src.endMs(), ms)), false);
        if (now == Do.SWEEP) downX = -1e6f;   // it has moved, whatever the finger did
        grow();
        postOnAnimation(push);
    }

    /** The edges jump to the nearest quiet spots, unless that leaves nothing. */
    private void settle(@NonNull Do was) {
        src.scrub(src.playheadMs(), true);
        if (focus.oneWord() >= 0) return;
        long a = was == Do.TO ? focus.from() : src.quietEdge(focus.from()), b = was == Do.FROM ? focus.to() : src.quietEdge(focus.to());
        if (b - a >= 80) focus.pick(a, b);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void tap(float px, float py) {
        long ms = at(px);
        if (focus.finding()) {
            SoundMarks.Mark m = focus.markAt(ms, Math.round(16 * d / pxPerMs()));
            if (m != null) { focus.toggleKeep(m); return; }
        }
        if (!focus.picked() && py > waveBottom() - 44 * d && py < waveBottom() + 6 * d) {
            Seams.Seam s = painter.seamAt(src.seams(), this::x, px, true);
            if (s != null) { src.putBack(s); return; }
        }
        if (py > waveBottom() - 40 * d && py < waveBottom() + 2 * d) {   // a card's bar: that stretch is picked again
            for (AudioClip a : src.lane()) for (StretchEdit.Bar b : StretchEdit.bars(a)) {
                if (ms >= b.from - Math.round(8 * d / pxPerMs()) && ms <= b.to + Math.round(8 * d / pxPerMs())) { focus.pick(b.from, b.to); return; }
            }
        }
        if (py > waveBottom() && !focus.finding()) {
            SoundWords.Word k = src.words().playingAt(ms, 120);
            if (k != null) { focus.pickWords(k.from - 30, k.to + 30, k.index, k.index); return; }
        }
        if (focus.picked()) { focus.dropPick(); return; }
        src.scrub(Math.min(src.endMs(), ms), true);
        invalidate();
    }
}
