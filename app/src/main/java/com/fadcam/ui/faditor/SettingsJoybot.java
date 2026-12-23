package com.fadcam.ui.faditor;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogJoybot;

/**
 * Joybot in Editor settings' upper right corner. The first few times the sheet opens he flies from there up to his own
 * button, a big arc toward you, to show that settings live with him too; after that he just sits in the corner. A tap
 * on him, in either place, opens his chat on these settings.
 */
final class SettingsJoybot {

    private static final String PREFS = "settings_joybot", FLIGHTS = "flights";
    private static final int SHOWINGS = 3;

    private SettingsJoybot() {}

    /** The corner seat: put it at the right of the title line, before the ×. */
    @NonNull
    static FrameLayout seat(@NonNull Context c, @NonNull Runnable ask) {
        FrameLayout seat = new FrameLayout(c);
        seat.setClipChildren(false);
        DialogJoybot bot = new DialogJoybot(c);
        bot.play("idle");
        seat.addView(bot, new FrameLayout.LayoutParams(SheetKit.dp(c, 40), SheetKit.dp(c, 40)));
        SheetKit.label(seat, c.getString(R.string.settings_ask_joybot));
        seat.setOnClickListener(v -> ask.run());
        return seat;
    }

    /** Once the sheet has settled: up he goes, if it is one of the first few times and there is a button to go to. */
    static void flyHome(@NonNull Dialog dialog, @NonNull FrameLayout seat, @Nullable View home, @NonNull Runnable ask) {
        seat.postDelayed(() -> {
            Context c = seat.getContext();
            SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            int flown = p.getInt(FLIGHTS, 0);
            if (flown >= SHOWINGS || !dialog.isShowing() || !seat.isAttachedToWindow() || dialog.getWindow() == null
                    || home == null || !home.isShown() || home.getWidth() == 0) return;
            ViewGroup decor = (ViewGroup) dialog.getWindow().getDecorView();
            int[] d = new int[2], h = new int[2], s = new int[2];
            decor.getLocationOnScreen(d);
            home.getLocationOnScreen(h);
            seat.getLocationOnScreen(s);
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            int[] top0 = new int[2];
            if (sheet != null) sheet.getLocationOnScreen(top0);
            if (sheet != null && h[1] + home.getHeight() > top0[1]) return;   // his button is behind the sheet: stay put, never over text
            // Drawn three times his size and shrunk at both ends, so he stays sharp when he swings up close.
            final int size = SheetKit.dp(c, 132);
            final float x0 = s[0] - d[0] + seat.getWidth() / 2f, y0 = s[1] - d[1] + seat.getHeight() / 2f;
            final float x3 = h[0] - d[0] + home.getWidth() / 2f, y3 = h[1] - d[1] + home.getHeight() / 2f;
            final float wide = decor.getWidth();
            // The arc bulges out to the left over the picture: up and away from the title below and the bar above.
            final float x1 = x0 - wide * .12f, y1 = y0 - (y0 - y3) * .55f, x2 = wide * .2f, y2 = y3 + (y0 - y3) * .55f;
            final float from = SheetKit.dp(c, 40) / (float) size, to = SheetKit.dp(c, 44) / (float) size;
            DialogJoybot bot = new DialogJoybot(c);
            bot.play("idle");
            decor.addView(bot, new FrameLayout.LayoutParams(size, size));
            ValueAnimator fly = ValueAnimator.ofFloat(0f, 1f);
            fly.setDuration(1600L);
            fly.setInterpolator(new android.view.animation.PathInterpolator(.45f, .05f, .35f, 1f));
            fly.addUpdateListener(an -> {
                float u = (float) an.getAnimatedValue(), v = 1f - u;
                float x = v * v * v * x0 + 3 * v * v * u * x1 + 3 * v * u * u * x2 + u * u * u * x3;
                float y = v * v * v * y0 + 3 * v * v * u * y1 + 3 * v * u * u * y2 + u * u * u * y3;
                float swell = (float) Math.sin(Math.PI * u);
                float base = from + (to - from) * u, scale = base + (1f - base) * swell * .9f;
                bot.setTranslationX(x - size / 2f);
                bot.setTranslationY(y - size / 2f);
                bot.setScaleX(scale);
                bot.setScaleY(scale);
                bot.setRotation(-18f * swell);
            });
            fly.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator x) {
                    SheetKit.label(bot, c.getString(R.string.settings_ask_joybot));
                    bot.setOnClickListener(v -> ask.run());   // only once he has landed: in the air he blocks no tap
                }
            });
            seat.getChildAt(0).setVisibility(View.INVISIBLE);
            fly.setCurrentFraction(0f);
            fly.start();
            p.edit().putInt(FLIGHTS, flown + 1).apply();
        }, 900L);
    }

    /** The activity's Joybot button, or null where this screen has none. */
    @Nullable
    static View homeButton(@Nullable Activity a) {
        return a == null ? null : a.findViewById(R.id.btn_ai_assistant);
    }
}
