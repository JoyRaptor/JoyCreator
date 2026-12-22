package com.fadcam.ui.player.edit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Words drawn on a see-through picture for FFmpeg to lay over a video: the app's Ubuntu font, bold, white with a dark
 * outline, centred. Drawn by Android because the app's FFmpeg has no subtitle filter, and because Android falls back to
 * the phone's own fonts for emoji and every script Ubuntu lacks.
 */
final class WordPicture {

    private WordPicture() {}

    /** A clear picture. */
    static void clear(File png, int w, int h) throws IOException { save(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888), png); }

    /**
     * {@code words} on a w x h picture, wrapped inside {@code share} of its width; they shrink until they are no taller
     * than {@code tallest}.
     *
     * @param bottom the words' last line sits here, or -1: {@code middle} is their middle
     */
    static void draw(Context app, String words, File png, int w, int h, float size, double share, int tallest, int bottom, int middle) throws IOException {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create(Typeface.createFromAsset(app.getAssets(), "ubuntu_regular.ttf"), Typeface.BOLD));
        int wide = (int) Math.round(w * share);
        StaticLayout l = layout(words, p, wide, size);
        while (size > 10 && (l.getHeight() > tallest || widest(l) > wide)) l = layout(words, p, wide, size *= 0.93f);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.translate((w - wide) / 2f, bottom >= 0 ? bottom - l.getHeight() : middle - l.getHeight() / 2f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(Math.max(3, size / 6));
        p.setColor(0xE6101010);
        l.draw(c);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        l.draw(c);
        save(b, png);
    }

    private static StaticLayout layout(String words, TextPaint p, int wide, float size) {
        p.setTextSize(size);
        return StaticLayout.Builder.obtain(words, 0, words.length(), p, wide).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setIncludePad(false).build();
    }

    private static float widest(StaticLayout l) {
        float m = 0;
        for (int i = 0; i < l.getLineCount(); i++) m = Math.max(m, l.getLineWidth(i));
        return m;
    }

    private static void save(Bitmap b, File png) throws IOException {
        try (FileOutputStream o = new FileOutputStream(png)) {
            if (!b.compress(Bitmap.CompressFormat.PNG, 100, o)) throw new IOException("the words could not be drawn");
        } finally {
            b.recycle();
        }
    }
}
