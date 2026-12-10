package com.fadcam.ui.capture.prompter;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.Locale;

/**
 * DOC-1e: the teleprompter's few controls, in the room under the picture: the script (tap to choose another) and the
 * look sheet; then back to the top, slower, start/stop, faster and the speed.
 */
final class PrompterControls {

    interface Host {
        void pickScript();

        void tune();

        void playPause();

        void step(int dir);

        void toTop();
    }

    @NonNull final LinearLayout view;
    private final Context c;
    private final TextView script, play, speed;

    PrompterControls(@NonNull Context c, @NonNull Host host) {
        this.c = c;
        view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        script = new TextView(c);
        script.setTextColor(Studio.INK);
        script.setTextSize(13f);
        script.setSingleLine(true);
        script.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        script.setGravity(Gravity.CENTER_VERTICAL);
        script.setPadding(dp(14), 0, dp(14), 0);
        script.setBackground(pill(Studio.RAISED));
        script.setClickable(true);
        script.setFocusable(true);
        script.setCompoundDrawablePadding(dp(6));
        SheetKit.press(script);
        SheetKit.label(script, c.getString(R.string.capture_prompter_pick_tip));
        script.setOnClickListener(v -> host.pickScript());
        top.addView(script, new LinearLayout.LayoutParams(0, dp(36), 1f));
        TextView tune = SheetKit.iconButton(c, "tune", Studio.INK, c.getString(R.string.capture_prompter_tune));
        tune.setOnClickListener(v -> host.tune());
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(40), dp(40));
        tl.setMarginStart(dp(6));
        top.addView(tune, tl);
        view.addView(top);

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(4), 0, 0);
        TextView toTop = SheetKit.iconButton(c, "vertical_align_top", Studio.INK, c.getString(R.string.capture_prompter_top));
        toTop.setOnClickListener(v -> host.toTop());
        TextView slower = SheetKit.iconButton(c, "fast_rewind", Studio.INK, c.getString(R.string.capture_prompter_slower));
        slower.setOnClickListener(v -> host.step(-1));
        play = SheetKit.iconButton(c, "play_arrow", Studio.INK, c.getString(R.string.capture_prompter_play));
        play.setOnClickListener(v -> host.playPause());
        TextView faster = SheetKit.iconButton(c, "fast_forward", Studio.INK, c.getString(R.string.capture_prompter_faster));
        faster.setOnClickListener(v -> host.step(1));
        speed = new TextView(c);
        speed.setTextColor(Studio.INK_DIM);
        speed.setTextSize(12f);
        speed.setGravity(Gravity.CENTER);
        speed.setMinWidth(dp(84));
        speed.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (TextView b : new TextView[]{toTop, slower, play, faster}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(40));
            lp.setMarginEnd(dp(6));
            row.addView(b, lp);
        }
        row.addView(speed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        view.addView(row);
        setScript(null);
    }

    void setScript(@Nullable String rel) {
        script.setText(rel == null ? c.getString(R.string.capture_prompter_no_script) : Placement.nameOf(rel));
    }

    void setSpeed(float lps, boolean running) {
        play.setText(running ? "pause" : "play_arrow");
        SheetKit.label(play, c.getString(running ? R.string.capture_prompter_pause : R.string.capture_prompter_play));
        play.setBackground(running ? pill(Studio.ARMED) : null);           // ON: solid cyan, the icon cut out
        play.setTextColor(running ? androidx.core.content.ContextCompat.getColor(c, R.color.s_on_go) : Studio.INK);
        String v = String.format(Locale.US, "%.2f", lps);
        speed.setText(c.getString(R.string.capture_prompter_speed, v));
        speed.setContentDescription(c.getString(R.string.capture_prompter_speed_tip, v));
    }

    private GradientDrawable pill(int colour) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(colour);
        g.setCornerRadius(dp(99));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
