package com.fadcam.ui.capture;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;

import java.util.Locale;

/** What the camera noticed, on the live picture: a glow where something moves, or a frame and a name around what it knows. */
@SuppressLint("ViewConstructor")
final class SeenView extends View {
    /** The recorder writes a name from here on. */
    static final float SURE = 0.45f;

    private final boolean names;
    private final Bitmap glow = Bitmap.createBitmap(SceneWatch.ACROSS, SceneWatch.DOWN, Bitmap.Config.ARGB_8888);
    private final int[] cells = new int[SceneWatch.ACROSS * SceneWatch.DOWN];
    private final float[] warm = new float[cells.length];
    private final Paint soft = new Paint(Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Matrix turn = new Matrix();
    @Nullable private SceneWatch.Scene scene;
    /** How far the recorder's own picture is turned from upright. */
    private int lies;

    SeenView(@NonNull Context c, boolean names) {
        super(c);
        this.names = names;
        LivePage.round(this);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(SheetKit.dp(c, 2));
        line.setColor(Studio.ARMED);
        fill.setColor(Studio.ARMED);
        ink.setColor(Studio.ON_GO);
        ink.setTextSize(SheetKit.dp(c, 12));
        ink.setTypeface(Typeface.DEFAULT_BOLD);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);       // the page says it in words
    }

    void lies(int degrees) {
        lies = degrees;
    }

    void show(@Nullable SceneWatch.Scene s) {
        scene = s;
        if (!names) {
            int rgb = Studio.ARMED & 0xFFFFFF;
            for (int i = 0; i < cells.length; i++) {
                float now = s == null || s.moved == null || s.shakes ? 0f : (s.moved[i] & 255) / 255f;
                warm[i] = Math.max(now, warm[i] * 0.6f);            // it cools down rather than flickers
                cells[i] = Math.round(warm[i] * 150f) << 24 | rgb;
            }
            glow.setPixels(cells, 0, SceneWatch.ACROSS, 0, 0, SceneWatch.ACROSS, SceneWatch.DOWN);
        }
        invalidate();
    }

    /** "cell phone" is "Cell phone". */
    static String name(@NonNull DetectionResult d) {
        String n = d.className;
        return n.isEmpty() ? n : n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        SceneWatch.Scene s = scene;
        if (s == null) return;
        int w = getWidth(), h = getHeight();
        if (s.frame != null) {
            float fw = s.frame.getWidth(), fh = s.frame.getHeight();
            boolean side = lies % 180 != 0;
            float k = Math.max(w / (side ? fh : fw), h / (side ? fw : fh));
            turn.setTranslate(-fw / 2f, -fh / 2f);
            turn.postRotate(lies);
            turn.postScale(k, k);
            turn.postTranslate(w / 2f, h / 2f);
            c.drawBitmap(s.frame, turn, soft);
            return;
        }
        if (!names) {
            r.set(0, 0, w, h);
            c.drawBitmap(glow, null, r, soft);
            return;
        }
        float corner = SheetKit.dp(getContext(), 8), pad = SheetKit.dp(getContext(), 7), tall = SheetKit.dp(getContext(), 22);
        for (DetectionResult d : s.things) {
            if (d.confidence < SURE) continue;
            r.set((d.centerX - d.width / 2f) * w, (d.centerY - d.height / 2f) * h, (d.centerX + d.width / 2f) * w, (d.centerY + d.height / 2f) * h);
            float half = line.getStrokeWidth() / 2f;
            r.intersect(half, half, w - half, h - half);
            c.drawRoundRect(r, corner, corner, line);
            String words = name(d) + " " + Math.round(d.confidence * 100f) + "%";
            float wide = ink.measureText(words) + 2 * pad, x = Math.max(0f, Math.min(r.left, w - wide));
            float y = r.top >= tall ? r.top - tall : r.top;
            c.drawRoundRect(x, y, x + wide, y + tall, tall / 2f, tall / 2f, fill);
            c.drawText(words, x + pad, y + tall / 2f - (ink.ascent() + ink.descent()) / 2f, ink);
        }
    }
}
