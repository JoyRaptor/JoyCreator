package com.fadcam.ui.livepage;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

import java.util.function.Consumer;

/** Fill or Fit, two equals, each with a small picture of this very screen in this very film and a line of help. */
final class FillFitCards extends LinearLayout {

    FillFitCards(@NonNull Context c, boolean fill, @NonNull Consumer<ScreenLookView> dress, @NonNull Consumer<Boolean> pick) {
        super(c);
        card(true, fill, dress, pick);
        card(false, !fill, dress, pick);
    }

    private void card(boolean fill, boolean on, Consumer<ScreenLookView> dress, Consumer<Boolean> pick) {
        Context c = getContext();
        LinearLayout card = new LinearLayout(c);
        card.setId(fill ? R.id.screen_page_fill : R.id.screen_page_fit);
        card.setOrientation(VERTICAL);
        card.setPadding(dp(6), dp(6), dp(6), dp(10));
        card.setBackground(plate(on ? Studio.ARMED : Studio.RAISED, 16));
        card.setSelected(on);

        ScreenLookView small = new ScreenLookView(c, 6);
        dress.accept(small);
        small.fill(fill);
        small.setBackground(plate(0xFF34343C, 11));       // light enough to tell the film's own black from it
        card.addView(small, new LayoutParams(-1, dp(96)));

        words(card, c.getString(fill ? R.string.screen_page_fill : R.string.screen_page_fit), 14f, on ? Studio.ON_GO : Studio.INK, Type.BOLD, 8);
        words(card, c.getString(fill ? R.string.screen_page_fill_hint : R.string.screen_page_fit_hint), 11.5f,
                on ? Studio.ON_GO : Studio.INK_DIM, Type.REGULAR, 3);
        SheetKit.label(card, c.getString(fill ? R.string.screen_page_fill_about : R.string.screen_page_fit_about));
        SheetKit.press(card);
        card.setOnClickListener(v -> pick.accept(fill));
        LayoutParams lp = new LayoutParams(0, -1, 1f);
        if (!fill) lp.setMarginStart(dp(8));
        addView(card, lp);
    }

    private void words(LinearLayout card, @Nullable CharSequence s, float sp, int colour, int weight, float above) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        Type.body(t, weight);
        LayoutParams lp = new LayoutParams(-1, -2);
        lp.setMargins(dp(4), dp(above), dp(4), 0);
        card.addView(t, lp);
    }

    private GradientDrawable plate(int colour, float corner) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(corner));
        return g;
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }
}
