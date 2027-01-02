package com.fadcam.ui.capture.voice;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * A thin strip showing the whole take with a cyan flag at each bookmark and its name under it.
 * A tap on a flag asks to name it. Placement and hit-testing live in {@link VoiceStrip}.
 */
final class VoiceBookmarkStrip extends View {
    interface OnFlag {
        void tapped(VoiceBookmark b);
    }

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flag = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint words = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final float pad, flagH, slop;
    private List<VoiceBookmark> marks = new ArrayList<>();
    private long takeMs;
    private boolean live;
    private float[] xs = new float[0];
    private OnFlag onFlag;

    VoiceBookmarkStrip(Context c) {
        super(c);
        pad = VoiceUi.dp(c, 20);
        flagH = VoiceUi.dp(c, 14);
        slop = VoiceUi.dp(c, 16);
        line.setColor(Studio.LINE);
        line.setStrokeWidth(VoiceUi.dp(c, 2));
        flag.setColor(VoiceReelView.PINK);
        words.setColor(Studio.INK_DIM);
        words.setTextSize(VoiceUi.dp(c, 10));
        words.setTextAlign(Paint.Align.CENTER);
        VoiceUi.label(this, c.getString(R.string.voice_strip));
    }

    void setOnFlag(OnFlag l) { onFlag = l; }

    /** The bookmarks, the take's length and whether it is recording (the end of the strip turns magenta). */
    void show(List<VoiceBookmark> bookmarks, long takeMs, boolean recording) {
        marks = bookmarks;
        this.takeMs = takeMs;
        live = recording;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - pad * 2, base = flagH + VoiceUi.dp(getContext(), 4);
        long span = VoiceStrip.spanMs(takeMs);
        c.drawLine(pad, base, pad + w, base, line);
        float end = VoiceStrip.flagX(takeMs, span, pad, w);
        line.setColor(live ? Studio.LIVE : Studio.INK_FAINT);
        c.drawLine(pad, base, end, base, line);
        line.setColor(Studio.LINE);
        if (xs.length != marks.size()) xs = new float[marks.size()];
        for (int i = 0; i < marks.size(); i++) {
            VoiceBookmark b = marks.get(i);
            float x = VoiceStrip.flagX(b.atMs, span, pad, w);
            xs[i] = x;
            shape.reset();
            shape.moveTo(x, base);
            shape.lineTo(x, base - flagH);
            shape.lineTo(x + flagH * 0.7f, base - flagH * 0.72f);
            shape.lineTo(x, base - flagH * 0.44f);
            shape.close();
            c.drawPath(shape, flag);
            c.drawRect(x - 1f, base - flagH, x + 1f, base, flag);
            if (!b.name.isEmpty()) {
                CharSequence n = TextUtils.ellipsize(b.name, words, VoiceUi.dp(getContext(), 72), TextUtils.TruncateAt.END);
                c.drawText(n, 0, n.length(), x, base + words.getTextSize() + VoiceUi.dp(getContext(), 4), words);
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return VoiceStrip.hit(e.getX(), xs, slop) >= 0;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            int i = VoiceStrip.hit(e.getX(), xs, slop);
            if (i >= 0 && i < marks.size() && onFlag != null) onFlag.tapped(marks.get(i));
            return true;
        }
        return true;
    }
}
