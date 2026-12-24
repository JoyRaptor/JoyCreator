package com.fadcam.doc;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.TextMeasurer;

/** A document look seen, not only named (owner rule 11-20): a tiny page in its own colours and letters, beside its name. */
public final class DocLookMark extends Drawable {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DocLook look;
    private final float d;

    public DocLookMark(@NonNull Context c, @NonNull DocLook look) {
        this.look = look;
        d = c.getResources().getDisplayMetrics().density;
    }

    /** Put the look's page at the start of its chip. */
    public static void on(@NonNull TextView chip, @NonNull DocLook look) {
        DocLookMark m = new DocLookMark(chip.getContext(), look);
        m.setBounds(0, 0, m.getIntrinsicWidth(), m.getIntrinsicHeight());
        chip.setCompoundDrawablesRelative(m, null, null, null);
        chip.setCompoundDrawablePadding(Math.round(7 * m.d));
    }

    @Override public int getIntrinsicWidth() { return Math.round(18 * d); }
    @Override public int getIntrinsicHeight() { return Math.round(22 * d); }

    @Override
    public void draw(@NonNull Canvas c) {
        // a page keeps its shape in the middle of a square place (a menu's row)
        float h = Math.min(getBounds().height(), getBounds().width() * 22f / 18f), w = h * 18f / 22f, d = h / 22f, r = 2.5f * d;
        float x = getBounds().exactCenterX() - w / 2f, y = getBounds().exactCenterY() - h / 2f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(look.background | 0xFF000000);
        c.drawRoundRect(x, y, x + w, y + h, r, r, p);
        p.setColor(look.heading);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(new AndroidTextMeasurer().paint(new TextMeasurer.Font(12, look.headingBold, false, false, look.headingFace)).getTypeface());
        p.setTextSize(11f * d);
        c.drawText("A", x + 3 * d, y + 11 * d, p);
        p.setColor(look.text);
        for (int i = 0; i < 2; i++) c.drawRect(x + 3 * d, y + (14 + 3 * i) * d, x + w - (3 + 4 * i) * d, y + (15.2f + 3 * i) * d, p);
        p.setColor(look.link);
        c.drawRect(x + 12 * d, y + 9.6f * d, x + 15 * d, y + 11 * d, p);
        p.setStyle(Paint.Style.STROKE);                       // the edge, so a dark page shows on a dark chip
        p.setStrokeWidth(d);
        p.setColor(0x40FFFFFF);
        c.drawRoundRect(x + d / 2, y + d / 2, x + w - d / 2, y + h - d / 2, r, r, p);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
