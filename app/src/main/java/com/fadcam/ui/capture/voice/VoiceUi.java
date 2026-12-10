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

/** The voice recorder's small building blocks in the house look: icon buttons and pills. */
final class VoiceUi {
    private VoiceUi() {}

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** A round icon button with its hover label and spoken name. */
    static ImageButton iconButton(Context c, int icon, int label) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(c, 12);
        b.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Studio.RAISED);
        b.setBackground(bg);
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

    /** A flat zinc pill holding words. */
    static TextView pill(Context c, int label) {
        TextView t = new TextView(c);
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setSingleLine(true);
        t.setPadding(dp(c, 14), dp(c, 7), dp(c, 14), dp(c, 7));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 100));
        bg.setColor(Studio.RAISED);
        t.setBackground(bg);
        label(t, c.getString(label));
        return t;
    }
}
