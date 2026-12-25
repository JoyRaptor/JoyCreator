package com.fadcam.opengl;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.fadrec.TurnedScreen;

/** The stamp (app, time, place) as a picture, and where in the film it lies: the upper left corner. */
final class StampDrawing {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap sheet;
    private String text = "";
    private int across, lines;

    StampDrawing(Typeface font) {
        ink.setColor(Color.WHITE);
        ink.setShadowLayer(2.5f, 0f, 1.5f, Color.BLACK);
        ink.setFakeBoldText(true);
        ink.setTypeface(font);
    }

    static Typeface font(Context c) {
        try {
            return Typeface.createFromAsset(c.getAssets(), "ubuntu_regular.ttf");
        } catch (RuntimeException e) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    /**
     * The stamp drawn anew, or null when it is as it was.
     *
     * @param words  its lines, not blank
     * @param across how many pixels wide the film is as it is watched: the letters go by it
     */
    @Nullable
    Bitmap drawn(@NonNull String words, int across) {
        if (words.equals(text) && across == this.across) return null;
        text = words;
        this.across = across;
        String[] all = words.trim().replace("<FADCAM_ICON>", "Joy Creator").replace("<ICON>", "Joy Creator").split("\n");
        lines = all.length;
        float size = Math.max(16f, Math.min(48f, across * 0.020f));
        ink.setTextSize(size);
        Paint.FontMetrics m = ink.getFontMetrics();
        float line = m.descent - m.ascent + Math.max(4f, size * 0.12f);
        int pad = Math.max(14, Math.round(across * 0.012f));
        float above = Math.max(6f, pad * 0.5f), widest = 0f;
        for (String s : all) widest = Math.max(widest, ink.measureText(s));
        int w = Math.max(256, Math.min(2048, Math.round(widest + pad * 2f)));
        int h = Math.max(64, Math.min(512, Math.round(line * lines + above + pad)));
        if (sheet == null || sheet.getWidth() != w || sheet.getHeight() != h) {
            sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } else {
            sheet.eraseColor(Color.TRANSPARENT);
        }
        Canvas c = new Canvas(sheet);
        float y = above + pad - m.ascent;
        for (String s : all) {
            c.drawText(s, pad, y, ink);
            y += line;
        }
        return sheet;
    }

    /**
     * Its corners in a film shown at {@code w} by {@code h}: lower left, lower right, upper left, upper right, -1..1.
     *
     * @param upright  films are upright ones: the stamp may be a little wider
     * @param screen   a film of the screen: below the phone's own top line
     * @param sideways the screen is laid sideways into the film, and the stamp lies down with it
     */
    float[] corners(int w, int h, boolean upright, boolean screen, boolean sideways) {
        float shape = sideways ? h / (float) w : w / (float) h;
        float share = Math.max(0.35f, Math.min(upright ? 0.82f : 0.72f, sheet.getWidth() / (float) across));
        float wide = share * 2f, letters = sheet.getWidth() / (float) sheet.getHeight();
        float high = Math.min(wide * shape / letters, Math.min(0.55f, 0.08f + lines * 0.06f));
        float top = screen ? 1f - 0.06f : 1f;
        float[] at = {-1f, top - high, -1f + wide, top - high, -1f, top, -1f + wide, top};
        if (sideways) TurnedScreen.layDown(at);
        return at;
    }
}
