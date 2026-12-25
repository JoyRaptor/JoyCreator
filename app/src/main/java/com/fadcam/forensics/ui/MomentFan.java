package com.fadcam.forensics.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.view.View;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** A few pictures held like cards in a hand, the newest in front. */
final class MomentFan extends View {
    static final int MOST = 5;
    private static final float TURN = 9f;

    private final List<Bitmap> pictures = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF card = new RectF();
    private final Matrix fill = new Matrix();
    private int blank;

    MomentFan(@NonNull Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);       // the words say how many there are
    }

    /** These, newest first; or {@code covered} cards face down. */
    void show(@NonNull List<Uri> newest, int covered) {
        blank = covered;
        invalidate();
        Context app = getContext().getApplicationContext();
        int edge = SheetKit.dp(app, 220);
        new Thread(() -> {
            List<Bitmap> made = new ArrayList<>();
            for (Uri u : newest) {
                Bitmap b = small(app, u, edge);
                if (b != null) made.add(b);
            }
            post(() -> {
                pictures.clear();
                pictures.addAll(made);
                invalidate();
            });
        }, "MomentFan").start();
    }

    private static Bitmap small(Context c, Uri u, int edge) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException gone) {
            return null;
        }
        o.inJustDecodeBounds = false;
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth, o.outHeight) / edge)));
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            return BitmapFactory.decodeStream(in, null, o);
        } catch (IOException | RuntimeException gone) {
            FLog.w("MomentFan", "a picture went away", gone);
            return null;
        }
    }

    @Override protected void onDraw(@NonNull Canvas canvas) {
        int n = blank > 0 ? blank : pictures.size();
        if (n == 0) return;
        float h = Math.min(getHeight() * 0.62f, getWidth() * 0.5f), w = h * 0.78f, corner = h * 0.07f, edge = Math.max(2f, h * 0.012f);
        float cx = getWidth() / 2f, cy = getHeight() * 0.46f, below = cy + h * 1.5f;
        for (int i = n - 1; i >= 0; i--) {
            // the newest straight in the middle, the others behind it left and right in turn
            int side = i == 0 ? 0 : (i + 1) / 2 * (i % 2 == 1 ? -1 : 1);
            canvas.save();
            canvas.rotate(side * TURN, cx, below);
            card.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
            paint.setShader(null);
            paint.setColor(0x66000000);
            canvas.drawRoundRect(card.left, card.top + edge * 2, card.right, card.bottom + edge * 3, corner, corner, paint);
            paint.setColor(Studio.INK);
            canvas.drawRoundRect(card, corner, corner, paint);
            card.inset(edge * 2, edge * 2);
            if (blank > 0) {
                paint.setColor(Studio.RAISED);
            } else {
                Bitmap b = pictures.get(i);
                float k = Math.max(card.width() / b.getWidth(), card.height() / b.getHeight());
                fill.setScale(k, k);
                fill.postTranslate(card.centerX() - b.getWidth() * k / 2, card.centerY() - b.getHeight() * k / 2);
                BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                s.setLocalMatrix(fill);
                paint.setColor(0xFF000000);
                paint.setShader(s);
            }
            canvas.drawRoundRect(card, corner * 0.75f, corner * 0.75f, paint);
            canvas.restore();
        }
        paint.setShader(null);
    }
}
