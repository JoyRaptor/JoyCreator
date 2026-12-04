package com.fadcam.ui.faditor.timeline;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.ItemLabel;

/**
 * The person's own name for a main clip, as a small flat pill at the strip's top-left
 * (NAMING_DESIGN 2026-10-14). It stays at the visible left edge while the clip's start is scrolled
 * away. An unnamed clip draws nothing.
 */
final class NameChip {
    private static final int MAX_LETTERS = 24;

    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pill = new RectF();
    private final Rect visible = new Rect();
    private final float density;

    NameChip(float density) {
        this.density = density;
        ground.setColor(Studio.alpha(Studio.GROUND, 0xCC));
        text.setColor(Studio.INK);
        text.setTextSize(10f * density);
    }

    void draw(@NonNull Canvas canvas, @NonNull RectF segment, @Nullable String name) {
        String own = ItemLabel.clean(name);
        if (own == null || !canvas.getClipBounds(visible)) return;
        String shown = ItemLabel.cut(own, MAX_LETTERS);
        float inset = 4f * density, pad = 6f * density;
        float width = text.measureText(shown) + 2 * pad;
        float left = Math.max(segment.left, visible.left) + inset;
        left = Math.min(left, Math.max(segment.left + inset, segment.right - inset - width));
        pill.set(left, segment.top + inset, left + width, segment.top + inset + 15f * density);
        int save = canvas.save();
        canvas.clipRect(segment);
        canvas.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, ground);
        canvas.drawText(shown, pill.left + pad, pill.centerY() - (text.ascent() + text.descent()) / 2f, text);
        canvas.restoreToCount(save);
    }
}
