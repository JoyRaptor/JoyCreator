package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/** The voice recorder's small building blocks in the house look: icon buttons and pills. */
final class VoiceUi {
    private VoiceUi() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** A round icon button with its hover label and spoken name. */
    /** Clear glass with a thin outline, as the reels: brighter and pink where something is on. */
    static GradientDrawable glass(Context c, boolean round, boolean on) {
        GradientDrawable g = new GradientDrawable();
        if (round) g.setShape(GradientDrawable.OVAL);
        else g.setCornerRadius(dp(c, 100));
        light(c, g, on);
        return g;
    }

    static void light(Context c, GradientDrawable g, boolean on) {
        g.setColor(on ? 0x40FF4F9A : 0x1FB14DFF);
        g.setStroke(Math.max(1, Math.round(1.3f * c.getResources().getDisplayMetrics().density)), on ? VoiceReelView.PINK : 0x73B18CFF);
    }

    static ImageButton iconButton(Context c, int icon, int label) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(c, 12);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(glass(c, true, false));
        tint(b, Studio.INK);
        label(b, c.getString(label));
        return b;
    }

    static void tint(ImageView v, int colour) {
        v.setImageTintList(ColorStateList.valueOf(colour));
    }

    static void label(android.view.View v, CharSequence words) {
        v.setContentDescription(words);
        TooltipCompat.setTooltipText(v, words);
    }

    /** A sign standing on the wall itself: no disc under it, a soft light when it is pressed. */
    static ImageButton sign(Context c, int icon, int label) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        TypedValue v = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, v, true);
        b.setBackgroundResource(v.resourceId);
        label(b, c.getString(label));
        return b;
    }

    /** A word standing on the wall itself, a thumb high. */
    static TextView word(Context c, int label) {
        TextView t = new TextView(c);
        t.setTextColor(0xFFCFCBE2);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTypeface(Type.display(c, Type.SEMIBOLD));
        t.setSingleLine(true);
        t.setMinHeight(dp(c, 48));
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        label(t, c.getString(label));
        return t;
    }

    static GradientDrawable disc(int colour) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(colour);
        return d;
    }

    /** The last recording's place: a leaning pane of clear glass, as the lobby's panels lean. */
    static android.graphics.drawable.Drawable lastTake(Context c) {
        float s = c.getResources().getDisplayMetrics().density;
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(10 * s, 1.5f * s);
        p.lineTo(56.5f * s, 1.5f * s);
        p.lineTo(49 * s, 44.5f * s);
        p.lineTo(1.5f * s, 44.5f * s);
        p.close();
        android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG), line = new android.graphics.Paint(fill);
        fill.setColor(0x29B14DFF);
        line.setStyle(android.graphics.Paint.Style.STROKE);
        line.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        line.setStrokeWidth(1.3f * s);
        line.setShader(new android.graphics.LinearGradient(0, 0, 58 * s, 46 * s, VoiceReelView.PINK, VoiceReelView.VIOLET, android.graphics.Shader.TileMode.CLAMP));
        return new android.graphics.drawable.Drawable() {
            @Override public void draw(@androidx.annotation.NonNull android.graphics.Canvas k) { k.drawPath(p, fill); k.drawPath(p, line); }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** A pill of glass holding words. */
    static TextView pill(Context c, int label) {
        TextView t = new TextView(c);
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setSingleLine(true);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        t.setBackground(glass(c, false, false));
        label(t, c.getString(label));
        return t;
    }
}
