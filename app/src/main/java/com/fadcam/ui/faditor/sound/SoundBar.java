package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.Locale;

/** What can be done with the picked stretch, over the tool row: how long it is, Cut, and what a card can do to it. */
@SuppressLint("ViewConstructor")
final class SoundBar extends LinearLayout {

    interface Actions {
        void cut();
        void card(@NonNull String kind);
        void fixWord();
        /** Say who talks in the picked words. */
        void who();
        void done();
    }

    private final TextView length;
    private final LinearLayout clean, quiet, bleep;
    private final View fix, who;

    SoundBar(@NonNull Context c, @NonNull Actions a) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(SheetKit.dp(c, 12), 0, SheetKit.dp(c, 4), 0);
        length = new TextView(c);
        length.setTextColor(Studio.INK);
        length.setTextSize(14);
        length.setSingleLine(true);
        length.setFontFeatureSettings("tnum");
        Type.body(length, Type.SEMIBOLD);
        addView(length, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        button("content_cut", Studio.INK, R.string.sound_cut, a::cut);
        clean = button("auto_fix_high", Studio.INK, R.string.sound_clean, () -> a.card(StretchCards.CLEAN));
        quiet = button("volume_off", Studio.INK, R.string.sound_quiet, () -> a.card(StretchCards.QUIET));
        bleep = button("graphic_eq", Studio.INK, R.string.sound_bleep, () -> a.card(StretchCards.BLEEP));
        fix = button("edit", Studio.INK, R.string.sound_fix_word, a::fixWord);
        who = button("record_voice_over", Studio.INK, R.string.sound_who, a::who);
        button("check", Studio.ARMED, R.string.sound_done, a::done);
    }

    @NonNull
    private LinearLayout button(@NonNull String glyph, int colour, int what, @NonNull Runnable go) {
        Context c = getContext();
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(VERTICAL);
        b.setGravity(Gravity.CENTER);
        TextView i = new TextView(c);
        i.setTypeface(SheetKit.icons(c));
        i.setText(glyph);
        i.setTextColor(colour);
        i.setTextSize(22);
        i.setGravity(Gravity.CENTER);
        TextView t = new TextView(c);
        t.setText(what);
        t.setTextColor(colour == Studio.INK ? Studio.INK_DIM : colour);
        t.setTextSize(11);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        b.addView(i);
        b.addView(t);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> go.run());
        SheetKit.label(b, c.getString(what));
        SheetKit.press(b);
        b.setMinimumWidth(SheetKit.dp(c, 52));
        addView(b, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, SheetKit.dp(c, 54)));
        return b;
    }

    void show(@NonNull SoundFocus f, @NonNull java.util.function.Predicate<String> can,
              @NonNull java.util.function.Predicate<String> lit, float cleaning, boolean word, boolean talk) {
        length.setText(getContext().getString(R.string.sound_seconds, String.format(Locale.getDefault(), "%.1f", (f.to() - f.from()) / 1000f)));
        clean.setVisibility(can.test(StretchCards.CLEAN) ? VISIBLE : GONE);
        quiet.setVisibility(can.test(StretchCards.QUIET) ? VISIBLE : GONE);
        bleep.setVisibility(can.test(StretchCards.BLEEP) ? VISIBLE : GONE);
        light(clean, lit.test(StretchCards.CLEAN));
        light(quiet, lit.test(StretchCards.QUIET));
        light(bleep, lit.test(StretchCards.BLEEP));
        ((TextView) clean.getChildAt(1)).setText(cleaning < 0 ? getContext().getString(R.string.sound_clean)
                : getContext().getString(R.string.aud1_value_pct, Math.round(cleaning * 100)));
        fix.setVisibility(word ? VISIBLE : GONE);
        who.setVisibility(talk && !word ? VISIBLE : GONE);
    }

    /** A card that is on: its button is filled, and takes it off. */
    private static void light(@NonNull LinearLayout b, boolean on) {
        if (on == b.isSelected() && b.getTag() != null) return;
        b.setTag(on);
        b.setSelected(on);
        ((TextView) b.getChildAt(0)).setTextColor(on ? Studio.ON_GO : Studio.INK);
        ((TextView) b.getChildAt(1)).setTextColor(on ? Studio.ON_GO : Studio.INK_DIM);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(SheetKit.dp(b.getContext(), 14));
        g.setColor(Studio.ARMED);
        b.setBackground(on ? g : null);
    }

    /** A touch between the buttons is the bar's, never the tool's behind it. */
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
