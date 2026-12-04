package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;

/**
 * Makes the kit's buttons (UI-DIALOGS §K "Chosen / not"): the one that guides is the full gradient with its words
 * knocked out in near-black; its partner is raised zinc with ink words; switched off is hatched at 62%.
 * Colours come from the shared palette ({@code studio_tokens.xml}).
 */
public final class KitButtons {

    private KitButtons() { }

    /** chosen = the guiding action; NOT_CHOSEN = its partner (No, Cancel, Keep); OFF = switched off for now. */
    public enum Look { CHOSEN, NOT_CHOSEN, OFF }

    /** The two colours of a tone's gradient, from the palette. */
    @NonNull
    public static int[] colours(@NonNull Context c, @NonNull DialogKind.Tone tone) {
        switch (tone) {
            case DANGER:  return pair(c, R.color.s_danger, R.color.s_room_sprite);
            case CAREFUL: return pair(c, R.color.s_careful, R.color.s_room_viz);
            case CYAN:    return pair(c, R.color.s_armed_light, R.color.s_armed);
            case GO:
            default:      return pair(c, R.color.s_go, R.color.s_go_end);
        }
    }

    private static int[] pair(Context c, int a, int b) {
        return new int[] {ContextCompat.getColor(c, a), ContextCompat.getColor(c, b)};
    }

    @NonNull
    public static Button make(@NonNull Context c, @NonNull CharSequence words, @NonNull DialogKind.Tone tone,
                              @NonNull Look look, @NonNull CharSequence hover) {
        float d = c.getResources().getDisplayMetrics().density;
        AppCompatButton b = new AppCompatButton(c);
        b.setText(words);
        b.setAllCaps(false);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(body(c, 600));
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        b.setElevation(0f);
        int pad = Math.round(DialogGeometry.labelPad(DialogGeometry.LEAN) * d);
        b.setPadding(pad, 0, pad, 0);

        int[] col = colours(c, tone);
        boolean chosen = look == Look.CHOSEN || look == Look.OFF;
        int zinc = ContextCompat.getColor(c, R.color.s_raised);
        SlantButtonDrawable bg = new SlantButtonDrawable(chosen ? col[0] : zinc, chosen ? col[1] : zinc, chosen,
                DialogGeometry.LEAN * d, DialogGeometry.ROUND_OVER * d, d);
        bg.setHatched(look == Look.OFF);
        b.setBackground(bg);
        b.setBackgroundTintList(null);
        b.setTextColor(chosen ? ContextCompat.getColor(c, R.color.s_on_go) : ContextCompat.getColor(c, R.color.s_ink));
        if (look == Look.OFF) { b.setAlpha(0.62f); b.setEnabled(false); }
        if (Build.VERSION.SDK_INT >= 23) {
            SlantButtonDrawable mask = new SlantButtonDrawable(0xFFFFFFFF, 0xFFFFFFFF, false,
                    DialogGeometry.LEAN * d, DialogGeometry.ROUND_OVER * d, d);
            b.setForeground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask));
            b.setTag(R.id.dialogkit_mask, mask);
        }
        b.setTag(R.id.dialogkit_shape, bg);
        TooltipCompat.setTooltipText(b, hover);
        return b;
    }

    /** Give a button its place in the row: which ends are square, or a pill when it stands alone. */
    public static void shape(@NonNull Button b, boolean flatLeft, boolean flatRight, boolean pill) {
        Object bg = b.getTag(R.id.dialogkit_shape);
        if (bg instanceof SlantButtonDrawable) ((SlantButtonDrawable) bg).setShape(flatLeft, flatRight, pill);
        Object m = b.getTag(R.id.dialogkit_mask);
        if (m instanceof SlantButtonDrawable) ((SlantButtonDrawable) m).setShape(flatLeft, flatRight, pill);
    }

    /** IBM Plex Sans (joy_body) at a weight; falls back to the system face if the font cannot load. */
    @NonNull
    public static Typeface body(@NonNull Context c, int weight) { return font(c, R.font.joy_body, weight); }

    /** Archivo (joy_display) at a weight. */
    @NonNull
    public static Typeface display(@NonNull Context c, int weight) { return font(c, R.font.joy_display, weight); }

    @NonNull
    private static Typeface font(Context c, int res, int weight) {
        Typeface t = null;
        try { t = ResourcesCompat.getFont(c, res); } catch (Exception ignored) { }
        if (t == null) t = Typeface.DEFAULT;
        if (Build.VERSION.SDK_INT >= 28) return Typeface.create(t, weight, false);
        return Typeface.create(t, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
    }
}
