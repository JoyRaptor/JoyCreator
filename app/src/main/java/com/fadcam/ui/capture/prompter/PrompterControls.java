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
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.Locale;

/**
 * DOC-1e: the teleprompter's few controls, in the room under the picture: the script (tap to choose another), the
 * column / ticker switch (DOC-1f, owner pick B3: two equal choices) and the look sheet; then back to the top, slower,
 * start/stop, faster, the speed and Rehearse (DOC-1g: the words roll, nothing records).
 */
final class PrompterControls {

    interface Host {
        void pickScript();

        void tune();

        void playPause();

        void step(int dir);

        void toTop();

        void showTicker(boolean ticker);

        void rehearse();
    }

    @NonNull final LinearLayout view;
    private final Context c;
    private final TextView script, play, speed, column, ticker, rehearse;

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

        // the shape switch: two halves of one pill, the chosen half solid cyan with its icon cut out
        LinearLayout shape = new LinearLayout(c);
        shape.setBackground(pill(Studio.RAISED));
        column = SheetKit.iconButton(c, "view_headline", Studio.INK, c.getString(R.string.capture_prompter_shape_column));
        column.setOnClickListener(v -> host.showTicker(false));
        ticker = SheetKit.iconButton(c, "short_text", Studio.INK, c.getString(R.string.capture_prompter_shape_ticker));
        ticker.setOnClickListener(v -> host.showTicker(true));
        shape.addView(column, new LinearLayout.LayoutParams(dp(40), dp(36)));
        shape.addView(ticker, new LinearLayout.LayoutParams(dp(40), dp(36)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        sl.setMarginStart(dp(6));
        top.addView(shape, sl);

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
        rehearse = SheetKit.iconButton(c, "record_voice_over", Studio.INK, c.getString(R.string.capture_prompter_rehearse));
        rehearse.setOnClickListener(v -> host.rehearse());
        speed = new TextView(c);
        speed.setTextColor(Studio.INK_DIM);
        speed.setTextSize(12f);
        speed.setGravity(Gravity.CENTER);
        speed.setMinWidth(dp(68));
        speed.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (TextView b : new TextView[]{toTop, slower, play, faster}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(40));
            lp.setMarginEnd(dp(4));
            row.addView(b, lp);
        }
        row.addView(speed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(44), dp(40));
        rl.setMarginStart(dp(4));
        row.addView(rehearse, rl);
        view.addView(row);
        setScript(null);
        setShape(false);
        setRehearsing(false);
    }

    void setScript(@Nullable String rel) {
        script.setText(rel == null ? c.getString(R.string.capture_prompter_no_script) : Placement.nameOf(rel));
    }

    void setSpeed(float lps, boolean running) {
        play.setText(running ? "pause" : "play_arrow");
        SheetKit.label(play, c.getString(running ? R.string.capture_prompter_pause : R.string.capture_prompter_play));
        on(play, running);
        String v = String.format(Locale.US, "%.2f", lps);
        speed.setText(c.getString(R.string.capture_prompter_speed, v));
        speed.setContentDescription(c.getString(R.string.capture_prompter_speed_tip, v));
    }

    /** DOC-1f: which half of the switch is chosen. */
    void setShape(boolean isTicker) {
        on(column, !isTicker);
        on(ticker, isTicker);
        column.setSelected(!isTicker);
        ticker.setSelected(isTicker);
    }

    /** DOC-1g: Rehearse lit while the words roll without a take. */
    void setRehearsing(boolean on) {
        on(rehearse, on);
        rehearse.setSelected(on);
        SheetKit.label(rehearse, c.getString(on ? R.string.capture_prompter_rehearse_stop : R.string.capture_prompter_rehearse));
    }

    /** ON: solid cyan, the icon cut out. */
    private void on(@NonNull TextView b, boolean lit) {
        b.setBackground(lit ? pill(Studio.ARMED) : null);
        b.setTextColor(lit ? ContextCompat.getColor(c, R.color.s_on_go) : Studio.INK);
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
