package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/** How Capture's words and signs look: words on the wall itself, glass with a thin outline where a sign is switched on. */
public final class CaptureSigns {
    static final int PINK = 0xFFFF4F9A, WORD = 0xFFCFCBE2, REST = 0xFFA9A3C0, OFF = 0xFF6F6A85;

    private static final android.util.SparseArray<android.graphics.Typeface> WIDE = new android.util.SparseArray<>();

    private CaptureSigns() { }

    /** The app's display letters at their widest, for the time and for the word that is chosen. */
    @NonNull
    public static android.graphics.Typeface wide(@NonNull Context c, int weight) {
        android.graphics.Typeface have = WIDE.get(weight);
        if (have != null) return have;
        have = Type.display(c, weight);
        if (android.os.Build.VERSION.SDK_INT >= 26) try {
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(c, com.fadcam.R.font.archivo_variable));
            if (p.setFontVariationSettings("'wdth' 118, 'wght' " + weight) && p.getTypeface() != null) have = p.getTypeface();
        } catch (RuntimeException e) {
            // the plain ones will do
        }
        WIDE.put(weight, have);
        return have;
    }

    /** A word a thumb high. */
    static void word(@NonNull TextView t, int padDp) {
        Context c = t.getContext();
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTypeface(Type.display(c, Type.SEMIBOLD));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(c, padDp), 0, dp(c, padDp), 0);
        t.setBackground(null);
        t.setTextColor(WORD);
    }

    /** The chosen word is white, wide and heavy, and glows pink; the others rest. */
    static void lit(@NonNull TextView t, boolean on, boolean can) {
        t.setSelected(on);
        t.setTextColor(on ? can ? Studio.INK : WORD : can ? REST : OFF);
        t.setTypeface(on ? wide(t.getContext(), Type.EXTRA) : Type.display(t.getContext(), Type.SEMIBOLD));
        t.setShadowLayer(on && can ? dp(t.getContext(), 7) : 0, 0, 0, 0xCCFF4F9A);
    }

    /** What lies behind a sign that is on: clear pink glass with its outline, as on the game controllers. */
    @NonNull
    static Drawable on(@NonNull Context c) { return disc(c, 0x38FF4F9A, PINK); }

    /** Behind a sign that stands on a picture. */
    @NonNull
    static Drawable glass(@NonNull Context c) { return disc(c, 0x73040309, 0x40EDEBF7); }

    @NonNull
    private static Drawable disc(@NonNull Context c, int fill, int line) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        g.setStroke(Math.max(1, Math.round(1.3f * c.getResources().getDisplayMetrics().density)), line);
        return g;
    }

    /** The running time: big on the wall, a small glass pill on a picture that fills the screen. */
    static void time(@NonNull TextView t, boolean onPicture) {
        Context c = t.getContext();
        t.setTypeface(wide(c, Type.EXTRA));
        t.setFontFeatureSettings("tnum");
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, onPicture ? 14 : 27);
        t.setMinWidth(dp(c, onPicture ? 78 : 0));
        pill(t, onPicture);
    }

    /** Words on a picture stand on a dark pill, on the wall on nothing. */
    static void pill(@NonNull TextView t, boolean onPicture) {
        Context c = t.getContext();
        int side = dp(c, onPicture ? 12 : 0), up = dp(c, onPicture ? 6 : 0);
        t.setPadding(side, up, side, up);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xD9111114);
        g.setCornerRadius(dp(c, 99));
        t.setBackground(onPicture ? g : null);
    }

    /** One stroke of the brush under the chosen word. */
    @NonNull
    static Drawable brush(@NonNull Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(PINK);
        Path one = new Path();
        return new Plain() {
            @Override public void draw(@NonNull Canvas k) {
                float w = Math.min(44 * d, getBounds().width() * 0.7f), x = getBounds().exactCenterX() - w / 2, y = getBounds().bottom - 10 * d;
                one.rewind();
                one.moveTo(x, y + 1.6f * d);
                one.cubicTo(x + w * .3f, y - .6f * d, x + w * .7f, y - 1.3f * d, x + w, y - 1.2f * d);
                one.cubicTo(x + w * .98f, y + .9f * d, x + w * .5f, y + 1.3f * d, x + w * .28f, y + 2.3f * d);
                one.cubicTo(x + w * .12f, y + 2.8f * d, x + w * .03f, y + 2.6f * d, x, y + 1.6f * d);
                one.close();
                k.drawPath(one, p);
            }
        };
    }

    /** A picture in a pane that leans as the lobby's panels do. */
    @NonNull
    static Drawable leaning(@NonNull Context c, @NonNull Bitmap art) {
        float d = c.getResources().getDisplayMetrics().density;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(d);
        line.setColor(0x59EDEBF7);
        Path pane = new Path();
        return new Plain() {
            @Override protected void onBoundsChange(android.graphics.Rect b) {
                float w = b.width(), h = b.height(), in = 8 * d, e = d;
                pane.rewind();
                pane.moveTo(b.left + in, b.top + e);
                pane.lineTo(b.right - e, b.top + e);
                pane.lineTo(b.right - in, b.bottom - e);
                pane.lineTo(b.left + e, b.bottom - e);
                pane.close();
                float s = Math.max(w / art.getWidth(), h / art.getHeight());
                Matrix m = new Matrix();
                m.setScale(s, s);
                m.postTranslate(b.left + (w - art.getWidth() * s) / 2, b.top + (h - art.getHeight() * s) / 2);
                BitmapShader sh = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                sh.setLocalMatrix(m);
                p.setShader(sh);
            }

            @Override public void draw(@NonNull Canvas k) {
                k.drawPath(pane, p);
                k.drawPath(pane, line);
            }
        };
    }

    static void press(@NonNull View v, @NonNull CharSequence label) {
        v.setClickable(true);
        v.setFocusable(true);
        com.fadcam.ui.faditor.SheetKit.press(v);
        com.fadcam.ui.faditor.SheetKit.label(v, label);
    }

    static int dp(@NonNull Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    abstract static class Plain extends Drawable {
        @Override public void setAlpha(int a) { }

        @Override public void setColorFilter(@Nullable ColorFilter f) { }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
