package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.edit.QuickEdit;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A quick edit's slider in Joybot's chat (PTK-chat, owner 12-17): one row per value (a trim point, a strength, a
 * speed, a tilt), "Do it" and "Never mind". While a row is dragged the rest of the chat steps aside ({@link SoloView})
 * and the player shows the value live (it jumps to the time, plays at the speed, tilts by the angle).
 */
public final class ChatSlider {

    /** What the chat does with the answer. */
    public interface Host {
        /** Runs the tool with these values (one app action). */
        void run(@NonNull String tool, @NonNull Map<String, Double> values);
        /** The chat's whole view, for stepping aside. */
        @NonNull View root();
        /** Never mind: the chat's usual buttons come back. */
        void dismissed();
    }

    private ChatSlider() {}

    /** The card to add to the conversation. */
    @NonNull
    public static View card(@NonNull Context c, @NonNull QuickEdit e, @NonNull Host host) {
        PlayerHands.Video video = PlayerHands.open();
        double lengthS = video != null ? video.durationMs() / 1000.0 : 0;
        double atS = video != null ? video.positionMs() / 1000.0 : 0;
        JoybotChatViews.Card card = JoybotChatViews.resultCard(c, e.say, c.getString(R.string.ptk_slider_hint));
        SoloView solo = new SoloView();
        Map<String, Double> values = new LinkedHashMap<>();
        int at = card.root.indexOfChild(card.buttons);
        for (QuickEdit.Value v : e.values) {
            double start = v.start(atS, lengthS);
            values.put(v.arg, start);
            View row = row(c, v, start, lengthS, values, solo, host);
            card.root.addView(row, at < 0 ? card.root.getChildCount() : at++);
        }
        final boolean[] done = {false};
        card.buttons.addView(JoybotChatViews.cardButton(c, c.getString(R.string.ptk_slider_do_it),
                c.getString(R.string.ptk_slider_do_it_hint), b -> {
                    if (done[0]) return;
                    done[0] = true;
                    if (video != null) video.previewEnd();
                    card.buttons.setAlpha(0.4f);
                    com.fadcam.FLog.i("ChatSlider", "do it: " + e.action() + " " + values);
                    host.run(e.action(), new LinkedHashMap<>(values));
                }));
        card.buttons.addView(JoybotChatViews.cardButton(c, c.getString(R.string.ptk_slider_never_mind),
                c.getString(R.string.ptk_slider_never_mind_hint), b -> {
                    if (done[0]) return;
                    done[0] = true;
                    PlayerHands.Video v = PlayerHands.open();
                    if (v != null) v.previewEnd();
                    card.buttons.setAlpha(0.4f);
                    host.dismissed();
                }));
        return card.root;
    }

    private static View row(@NonNull Context c, @NonNull QuickEdit.Value v, double start, double lengthS,
                            @NonNull Map<String, Double> values, @NonNull SoloView solo, @NonNull Host host) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(10 * dp);
        row.setPadding(pad, Math.round(6 * dp), pad, Math.round(6 * dp));
        GradientDrawable bg = new GradientDrawable();          // stays when the chat steps aside: readable over video
        bg.setColor(0xCC0B0B0D);
        bg.setCornerRadius(12 * dp);
        row.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(6 * dp);
        row.setLayoutParams(lp);

        TextView words = new TextView(c);
        words.setTextColor(c.getResources().getColor(R.color.s_ink, c.getTheme()));
        words.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        words.setText(v.label + ": " + say(v, start));
        row.addView(words);

        SeekBar bar = new SeekBar(c);
        double top = v.top(lengthS);
        final int steps = (int) Math.max(1, Math.round((top - v.min) / v.step));
        bar.setMax(steps);
        bar.setProgress((int) Math.round((start - v.min) / v.step));
        bar.setContentDescription(v.label);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(bar, v.label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                double val = Math.min(top, v.min + p * v.step);
                values.put(v.arg, val);
                words.setText(v.label + ": " + say(v, val));
                if (fromUser) {
                    PlayerHands.Video video = PlayerHands.open();
                    if (video != null && v.preview != QuickEdit.Preview.NONE) video.preview(v.preview, val);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar s) { solo.solo(row, host.root()); }

            @Override public void onStopTrackingTouch(SeekBar s) {
                solo.restore();
                PlayerHands.Video video = PlayerHands.open();
                if (video != null && v.preview != QuickEdit.Preview.SEEK) video.previewEnd();
            }
        });
        row.addView(bar);
        return row;
    }

    /** "1:05.2", "25 MB", "1.5×", "-2.5°", "80%". */
    @NonNull
    static String say(@NonNull QuickEdit.Value v, double val) {
        if (v.time) {
            int m = (int) (val / 60);
            double s = val - m * 60;
            return String.format(Locale.ROOT, "%d:%04.1f", m, s);
        }
        String n = Math.abs(val - Math.round(val)) < 1e-6 ? String.valueOf(Math.round(val))
                : String.format(Locale.ROOT, v.step < 0.1 ? "%.2f" : "%.1f", val);
        return "%".equals(v.unit) || "°".equals(v.unit) || "×".equals(v.unit) ? n + v.unit : n + " " + v.unit;
    }
}
