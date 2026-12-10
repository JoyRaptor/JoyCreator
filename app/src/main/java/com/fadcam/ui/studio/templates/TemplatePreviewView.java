package com.fadcam.ui.studio.templates;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * A template's moving preview (P095, owner rules "part previews everywhere" and "honest previews"): drawn from the
 * template itself, never a stock picture. The frame has the template's own shape; each clip on the track shows its
 * real picture (the template's stand-in, or the person's pick once they made one) for its share of the film, with the
 * template's blend between clips, its fades at the ends, its words where and when they appear, and, when it has a
 * visualiser, bars in that look's own colours moving where the visualiser sits. The film is squeezed into a loop of
 * four to eight seconds; nothing else is changed.
 */
public final class TemplatePreviewView extends View {

    private static final long LOOP_MIN_MS = 4000, LOOP_MAX_MS = 8000;
    private static final int BARS = 24;

    @Nullable private TemplateSpec spec;
    private final List<Bitmap> frames = new ArrayList<>();
    private final List<String> words = new ArrayList<>();
    private int[] vizColours = {Studio.ARMED, 0xFF3D5AFE, 0xFFB517FF, 0xFFFF2BD6};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final long born = SystemClock.uptimeMillis();
    private boolean still;

    public TemplatePreviewView(@NonNull Context c) {
        super(c);
        setWillNotDraw(false);
    }

    /** The template to show; frames come later through {@link #setFrame}. */
    public void setTemplate(@NonNull TemplateSpec t, @NonNull List<String> resolvedWords) {
        spec = t;
        frames.clear();
        for (int i = 0; i < t.track.size(); i++) frames.add(null);
        words.clear();
        words.addAll(resolvedWords);
        invalidate();
    }

    /** The picture for the track's clip {@code index} (a stand-in or the person's pick). */
    public void setFrame(int index, @Nullable Bitmap b) {
        if (index < 0 || index >= frames.size()) return;
        frames.set(index, b);
        invalidate();
    }

    /** The visualiser's colours (the VisLab look's own palette). */
    public void setVisualizerColours(@Nullable int[] colours) {
        if (colours != null && colours.length > 0) vizColours = colours;
        invalidate();
    }

    /** The words shown, after the person typed their own. */
    public void setWords(@NonNull List<String> resolvedWords) {
        words.clear();
        words.addAll(resolvedWords);
        invalidate();
    }

    /** Hold the first frame still (a test or a screenshot). */
    public void setStill(boolean hold) {
        still = hold;
        invalidate();
    }

    /** The template's film length, the way Studio lays it out: stills end to end, overlapping at each blend. */
    static long filmMs(@NonNull TemplateSpec t) {
        long total = 0;
        for (String sid : t.track) total += t.slot(sid).stillMs;
        if (t.between != null && t.track.size() > 1) total -= t.between.ms * (t.track.size() - 1);
        return Math.max(1, total);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        TemplateSpec t = spec;
        if (t == null || getWidth() == 0 || getHeight() == 0) return;
        float aspect = t.aspect();
        float w = getWidth(), h = getHeight();
        float fw = Math.min(w, h * aspect), fh = fw / aspect;
        frame.set((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f);

        long film = filmMs(t);
        long loop = Math.max(LOOP_MIN_MS, Math.min(LOOP_MAX_MS, film));
        float scale = film / (float) loop;
        long now = still ? 0 : (long) (((SystemClock.uptimeMillis() - born) % loop) * scale);

        c.save();
        c.clipRect(frame);
        paint.setColor(Color.BLACK);
        paint.setAlpha(255);
        c.drawRect(frame, paint);

        // Clips: each from its start, blended into the next over the blend's length.
        long start = 0;
        long blend = t.between != null ? t.between.ms : 0;
        for (int i = 0; i < t.track.size(); i++) {
            long len = t.slot(t.track.get(i)).stillMs;
            long end = start + len;
            if (now >= start && now < end) {
                float a = 1f;
                if (i > 0 && blend > 0 && now < start + blend) a = (now - start) / (float) blend;
                drawFrame(c, frames.get(i), a);
            }
            start = end - blend;
        }
        // Fades at the ends of the film, from and to black.
        float fade = 0f;
        if (t.fadeInMs > 0 && now < t.fadeInMs) fade = 1f - now / (float) t.fadeInMs;
        if (t.fadeOutMs > 0 && now > film - t.fadeOutMs) fade = Math.max(fade, (now - (film - t.fadeOutMs)) / (float) t.fadeOutMs);

        if (t.visualizer != null) drawBars(c, t.visualizer, now);
        for (int i = 0; i < t.texts.size() && i < words.size(); i++) {
            TemplateSpec.Text x = t.texts.get(i);
            long to = x.toMs < 0 ? film : x.toMs;
            if (now >= x.fromMs && now < to) drawWords(c, x, words.get(i));
        }
        if (fade > 0f) {
            paint.setColor(Color.BLACK);
            paint.setAlpha(Math.round(255 * Math.min(1f, fade)));
            c.drawRect(frame, paint);
        }
        c.restore();
        if (!still && isAttachedToWindow() && getWindowVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    /** A picture filling the frame (cropped to it, as Studio fills a canvas). */
    private void drawFrame(@NonNull Canvas c, @Nullable Bitmap b, float alpha) {
        if (b == null || b.isRecycled()) {
            paint.setColor(Studio.RAISED);
            paint.setAlpha(Math.round(255 * alpha));
            c.drawRect(frame, paint);
            return;
        }
        float fa = frame.width() / frame.height(), ba = b.getWidth() / (float) b.getHeight();
        if (ba > fa) {
            int sw = Math.round(b.getHeight() * fa);
            src.set((b.getWidth() - sw) / 2, 0, (b.getWidth() + sw) / 2, b.getHeight());
        } else {
            int sh = Math.round(b.getWidth() / fa);
            src.set(0, (b.getHeight() - sh) / 2, b.getWidth(), (b.getHeight() + sh) / 2);
        }
        paint.setColor(Color.WHITE);
        paint.setAlpha(Math.round(255 * alpha));
        c.drawBitmap(b, src, frame, paint);
    }

    private void drawBars(@NonNull Canvas c, @NonNull TemplateSpec.Visualizer v, long now) {
        float bw = v.w * frame.width(), bh = v.h * frame.height();
        float left = frame.left + v.x * frame.width() - bw / 2f, bottom = frame.top + v.y * frame.height() + bh / 2f;
        float step = bw / BARS, gap = step * 0.28f;
        double t = now / 1000.0;
        for (int i = 0; i < BARS; i++) {
            double e = 0.35 + 0.3 * Math.sin(t * 3.1 + i * 0.55) + 0.2 * Math.sin(t * 7.3 + i * 1.7) + 0.15 * Math.sin(t * 1.3 - i * 0.2);
            float bar = (float) Math.max(0.06, Math.min(1.0, e)) * bh;
            paint.setColor(vizColours[(i * vizColours.length) / BARS]);
            paint.setAlpha(230);
            dst.set(left + i * step + gap / 2f, bottom - bar, left + (i + 1) * step - gap / 2f, bottom);
            c.drawRoundRect(dst, gap, gap, paint);
        }
    }

    private void drawWords(@NonNull Canvas c, @NonNull TemplateSpec.Text x, @NonNull String s) {
        float size = x.size * frame.height();
        text.setTextSize(size);
        text.setTypeface(x.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        float width = text.measureText(s);
        float max = frame.width() * 0.92f;
        if (width > max) {
            size *= max / width;
            text.setTextSize(size);
            width = max;
        }
        float cx = frame.left + x.x * frame.width(), cy = frame.top + x.y * frame.height();
        Paint.FontMetrics fm = text.getFontMetrics();
        float base = cy - (fm.ascent + fm.descent) / 2f;
        if (x.box != 0) {
            float pad = size * 0.3f;
            paint.setColor(x.box);
            dst.set(cx - width / 2f - pad, cy + fm.ascent / 1.6f - pad, cx + width / 2f + pad, cy - fm.ascent / 1.6f + pad);
            c.drawRoundRect(dst, pad * 0.6f, pad * 0.6f, paint);
        }
        text.setColor(x.color);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, cx, base, text);
    }
}
