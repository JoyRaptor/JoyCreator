package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;

/**
 * C2, the three facts that matter, in a row: the camera ("Back · FHD 30"), a raised button to its settings; flat cards for the time left (free
 * space folded in) and the elapsed time, which turns magenta and counts while recording (I3).
 */
final class CaptureInfo {

    private final TextView[] icons = new TextView[3];
    private final TextView[] words = new TextView[3];
    private final int ink, dim, live, careful;

    CaptureInfo(@NonNull LinearLayout row, @NonNull Runnable settings) {
        Context c = row.getContext();
        ink = ContextCompat.getColor(c, R.color.s_ink);
        dim = ContextCompat.getColor(c, R.color.s_ink_dim);
        live = ContextCompat.getColor(c, R.color.s_live);
        careful = ContextCompat.getColor(c, R.color.s_careful);
        int[] names = {R.string.capture_ui_settings, R.string.capture_ui_fact_left, R.string.capture_ui_fact_elapsed};
        String[] glyphs = {"tune", "hourglass_top", "timer"};
        Typeface icon = ResourcesCompat.getFont(c, R.font.materialicons);
        Typeface body = ResourcesCompat.getFont(c, R.font.joy_body);
        row.removeAllViews();
        for (int i = 0; i < 3; i++) {
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(c, 10), 0, dp(c, 4), 0);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(i == 0 ? com.fadcam.ui.faditor.Studio.RAISED : ContextCompat.getColor(c, R.color.s_panel));
            bg.setCornerRadius(dp(c, 14));
            card.setBackground(bg);
            card.setContentDescription(c.getString(names[i]));
            card.setFocusable(true);
            if (i == 0) {
                card.setId(R.id.capture_settings);
                com.fadcam.ui.faditor.SheetKit.label(card, c.getString(names[i]));
                com.fadcam.ui.faditor.SheetKit.press(card);
                card.setOnClickListener(v -> settings.run());
            }

            TextView ic = new TextView(c);
            ic.setTypeface(icon);
            ic.setText(glyphs[i]);
            ic.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);   // a picture: the room is the words
            ic.setTextColor(i == 0 ? ink : dim);
            ic.setImportantForAccessibility(TextView.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(ic, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));

            TextView w = new TextView(c);
            if (body != null) w.setTypeface(body, Typeface.BOLD);
            w.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            w.setTextColor(ink);
            // Narrow phones cut "Back · FHD 30" and "1h 34m left" to "Back ·…" (phone sweep 260): the words shrink to
            // 10 dp and may take a second line before anything is cut (10 sp at the biggest text still read "Ba c...").
            w.setMaxLines(2);
            w.setEllipsize(TextUtils.TruncateAt.END);
            w.setGravity(Gravity.CENTER_VERTICAL);
            int most = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, c.getResources().getDisplayMetrics()));
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(w, Math.min(dp(c, 10), most - 1), most, 1,
                    TypedValue.COMPLEX_UNIT_PX);
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            wl.setMarginStart(dp(c, 8));
            card.addView(w, wl);

            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) cl.setMarginStart(dp(c, 8));
            row.addView(card, cl);
            icons[i] = ic;
            words[i] = w;
        }
    }

    /** {@code recording}: the elapsed card counts in magenta with a record dot; {@code paused}: in the paused button's yellow, with the pause sign. */
    void show(@NonNull String camera, @NonNull String left, @NonNull String elapsed, boolean recording, boolean paused) {
        set(0, camera);
        set(1, left);
        set(2, elapsed);
        icons[2].setText(paused ? "pause" : recording ? "fiber_manual_record" : "timer");
        icons[2].setTextColor(paused ? careful : recording ? live : dim);
        words[2].setTextColor(paused ? careful : recording ? live : ink);
    }

    private void set(int i, @NonNull String w) {
        if (!w.contentEquals(words[i].getText())) words[i].setText(w);
        CharSequence label = ((LinearLayout) words[i].getParent()).getContentDescription();
        if (label != null) {
            String base = label.toString();
            int cut = base.indexOf(':');
            if (cut > 0) base = base.substring(0, cut);
            ((LinearLayout) words[i].getParent()).setContentDescription(base + ": " + w);
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
