package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * Drawn over the player's waveform bar: a cyan flag at each bookmark, the A-B loop as a faint
 * cyan band with its edges, and the play head. Lines up with the bars through the same side
 * padding ({@link VoiceStrip#flagX}). Touch is the parent's (scrubbing).
 */
final class VoicePlayFlags extends View {
    private final Paint flag = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint band = new Paint();
    private final Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final float flagH;
    private float pad;
    private List<VoiceBookmark> marks = new ArrayList<>();
    private long lengthMs, posMs;
    private VoiceAb ab = VoiceAb.OFF;

    VoicePlayFlags(Context c) {
        super(c);
        flagH = VoiceUi.dp(c, 12);
        flag.setColor(VoiceReelView.PINK);
        band.setColor(VoiceReelView.PINK & 0x00FFFFFF | 0x2E000000);
        head.setColor(Studio.INK);
        head.setStrokeWidth(VoiceUi.dp(c, 2));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setPad(float px) { pad = px; }

    void show(List<VoiceBookmark> bookmarks, long lengthMs, long posMs, VoiceAb ab) {
        marks = bookmarks;
        this.lengthMs = lengthMs;
        this.posMs = posMs;
        this.ab = ab;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - pad * 2, h = getHeight();
        if (lengthMs <= 0 || w <= 0) return;
        if (ab.hasA()) {
            float xa = VoiceStrip.flagX(ab.a, lengthMs, pad, w);
            float xb = ab.looping() ? VoiceStrip.flagX(ab.b, lengthMs, pad, w) : xa;
            if (ab.looping()) c.drawRect(xa, 0, xb, h, band);
            c.drawRect(xa - 1.5f, 0, xa + 1.5f, h, flag);
            if (ab.looping()) c.drawRect(xb - 1.5f, 0, xb + 1.5f, h, flag);
        }
        for (VoiceBookmark b : marks) {
            float x = VoiceStrip.flagX(b.atMs, lengthMs, pad, w);
            shape.reset();
            shape.moveTo(x, 0);
            shape.lineTo(x + flagH * 0.7f, flagH * 0.28f);
            shape.lineTo(x, flagH * 0.56f);
            shape.close();
            c.drawPath(shape, flag);
            c.drawRect(x - 1f, 0, x + 1f, h, flag);
        }
        float x = VoiceStrip.flagX(posMs, lengthMs, pad, w);
        c.drawLine(x, 0, x, h, head);
    }
}
