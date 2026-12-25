package com.fadcam.opengl;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * Boxes round what the camera has found, for the page only. Each is {@code NAME|sure|middle x|middle y|width|height|KIND},
 * all from 0 to 1, with a semicolon between two. The sheet has the film's shape, so that nothing on it is squashed.
 */
final class FoundBoxes {
    /** What the stamp's text begins with when boxes come along, and what stands between them and the stamp itself. */
    static final String BEGIN = "__DF_OVERLAY__:", STAMP = "||wm||";

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap sheet;

    FoundBoxes(Typeface font) {
        line.setStyle(Paint.Style.STROKE);
        words.setColor(Color.WHITE);
        words.setTypeface(font);
        words.setFakeBoldText(true);
        words.setLetterSpacing(0.02f);
    }

    Bitmap drawn(@NonNull String found, int filmW, int filmH) {
        float k = Math.max(1f, Math.max(640f / Math.max(filmW, filmH), 360f / Math.min(filmW, filmH)));
        int w = Math.round(filmW * k), h = Math.round(filmH * k);
        if (sheet == null || sheet.getWidth() != w || sheet.getHeight() != h) {
            sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } else {
            sheet.eraseColor(Color.TRANSPARENT);
        }
        Canvas c = new Canvas(sheet);
        for (String one : found.split(";")) {
            String[] p = one.trim().split("\\|");
            if (p.length == 7) box(c, p, w, h);
        }
        return sheet;
    }

    private void box(Canvas c, String[] p, int w, int h) {
        float x = part(p[2]), y = part(p[3]), bw = part(p[4]), bh = part(p[5]), sure = part(p[1]);
        if (Float.isNaN(x + y + bw + bh)) return;
        float big = Math.max(w, h), small = Math.min(w, h);
        RectF r = new RectF(Math.max(0f, (x - bw / 2f) * w), Math.max(0f, (y - bh / 2f) * h),
                Math.min(w, (x + bw / 2f) * w), Math.min(h, (y + bh / 2f) * h));
        int ink = ink(p[6].trim());
        line.setColor(ink);
        line.setStrokeWidth(Math.max(2f, big * 0.0022f));
        float round = Math.max(8f, big * 0.010f);
        c.drawRoundRect(r, round, round, line);

        String name = p[0].trim().isEmpty() ? "object" : p[0].trim().toLowerCase(Locale.US);
        String label = name + " " + Math.round(Float.isNaN(sure) ? 0f : sure * 100f) + "%";
        words.setTextSize(Math.max(14f, big * 0.020f));
        float padX = Math.max(8f, big * 0.008f), padY = Math.max(5f, small * 0.010f), high = words.getTextSize() + padY * 2f;
        float top = Math.max(0f, r.top - high - 5f);
        RectF tag = new RectF(r.left, top, r.left + words.measureText(label) + padX * 2f, top + high);
        fill.setColor(ink);
        fill.setAlpha(210);
        round = Math.max(6f, big * 0.007f);
        c.drawRoundRect(tag, round, round, fill);
        c.drawText(label, tag.left + padX, top + padY - words.ascent(), words);
    }

    private static float part(String s) {
        try {
            return Math.max(0f, Math.min(1f, Float.parseFloat(s.trim())));
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    private static int ink(String kind) {
        if (kind.equalsIgnoreCase("PERSON")) return 0xFF33D17A;
        if (kind.equalsIgnoreCase("VEHICLE")) return 0xFF29B6F6;
        return kind.equalsIgnoreCase("PET") ? 0xFFBA68C8 : 0xFFFFB74D;
    }
}
