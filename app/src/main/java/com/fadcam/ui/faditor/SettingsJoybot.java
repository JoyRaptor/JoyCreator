package com.fadcam.ui.faditor;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.DialogKind;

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
            final int size = SheetKit.dp(c, 44);
            int left = h[0] + home.getWidth() / 2 - size / 2 - d[0], top = h[1] + home.getHeight() / 2 - size / 2 - d[1];
            FrameLayout there = new FrameLayout(c);
            there.setClipChildren(false);
            DialogJoybot bot = new DialogJoybot(c);
            bot.play("idle");
            there.addView(bot, new FrameLayout.LayoutParams(size, size));
            SheetKit.label(there, c.getString(R.string.settings_ask_joybot));
            there.setOnClickListener(v -> ask.run());
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
            lp.leftMargin = left;
            lp.topMargin = top;
            decor.addView(there, lp);
            p.edit().putInt(FLIGHTS, flown + 1).apply();
            there.post(() -> {
                Rect from = new Rect(s[0] - d[0], s[1] - d[1], s[0] - d[0] + seat.getWidth(), s[1] - d[1] + seat.getHeight());
                Rect to = new Rect(left, top, left + size, top + size);
                seat.getChildAt(0).setVisibility(View.INVISIBLE);
                bot.arrive(DialogKind.Arrival.FLY, from, to, null);
            });
        }, 600L);
    }

    /** The activity's Joybot button, or null where this screen has none. */
    @Nullable
    static View homeButton(@Nullable Activity a) {
        return a == null ? null : a.findViewById(R.id.btn_ai_assistant);
    }
}
