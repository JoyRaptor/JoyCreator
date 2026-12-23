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
        void run(@NonNull String tool, @NonNull Map<String, Double> values, @NonNull Map<String, String> texts);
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
        JoybotChatViews.Card card = JoybotChatViews.resultCard(c, e.say, c.getString(e.values.isEmpty() || !e.texts.isEmpty() ? R.string.ptk_pick_hint : R.string.ptk_slider_hint));
        SoloView solo = new SoloView();
        Map<String, Double> values = new LinkedHashMap<>();
        int at = card.root.indexOfChild(card.buttons);
        Map<String, String> texts = new LinkedHashMap<>();
        for (QuickEdit.Text t : e.texts) {
            View ask = t.kind == QuickEdit.Text.Kind.WORDS ? words(c, t, texts) : t.isFile() ? file(c, t, texts) : looks(c, t, texts);
            card.root.addView(ask, at < 0 ? card.root.getChildCount() : at++);
        }
        for (QuickEdit.Value v : e.values) {
            double start = e.start(v, atS, lengthS);
            values.put(v.arg, start);
            View row = row(c, v, start, lengthS, values, solo, host);
            card.root.addView(row, at < 0 ? card.root.getChildCount() : at++);
        }
        final boolean[] done = {false};
        card.buttons.addView(JoybotChatViews.cardButton(c, c.getString(R.string.ptk_slider_do_it),
                c.getString(R.string.ptk_slider_do_it_hint), b -> {
                    if (done[0]) return;
                    if (!e.texts.isEmpty() && texts.isEmpty()) {      // nothing picked or typed yet: say so, keep the card
                        android.widget.Toast.makeText(c, R.string.ptk_pick_first, android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    done[0] = true;
                    if (video != null) video.previewEnd();
                    card.buttons.setAlpha(0.4f);
                    com.fadcam.FLog.i("ChatSlider", "do it: " + e.action() + " " + values);
                    host.run(e.action(), new LinkedHashMap<>(values), new LinkedHashMap<>(texts));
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

    /** A box to type in. */
    private static View words(@NonNull Context c, @NonNull QuickEdit.Text t, @NonNull Map<String, String> texts) {
        float dp = c.getResources().getDisplayMetrics().density;
        android.widget.EditText box = new android.widget.EditText(c);
        box.setHint(t.label);
        box.setContentDescription(t.label);
        box.setTextColor(c.getResources().getColor(R.color.s_ink, c.getTheme()));
        box.setHintTextColor(c.getResources().getColor(R.color.s_ink_faint, c.getTheme()));
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.setMaxLines(3);
        box.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});
        box.setBackground(plate(dp));
        int pad = Math.round(10 * dp);
        box.setPadding(pad, pad, pad, pad);
        box.setLayoutParams(under(dp));
        box.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (s.toString().trim().isEmpty()) texts.remove(t.arg); else texts.put(t.arg, s.toString().trim());
            }
        });
        return box;
    }

    /** A button that opens Android's file picker and then shows what was picked. */
    private static View file(@NonNull Context c, @NonNull QuickEdit.Text t, @NonNull Map<String, String> texts) {
        TextView b = JoybotChatViews.cardButton(c, t.label, t.label, v -> {
            PlayerHands.Video video = PlayerHands.open();
            if (video == null) return;
            video.pickFile(t.kind == QuickEdit.Text.Kind.SOUND, (uri, name) -> {
                texts.put(t.arg, uri);
                texts.put(t.arg + "_name", name);
                ((TextView) v).setText(name);
                v.setContentDescription(t.label + ": " + name);
            });
        });
        b.setGravity(android.view.Gravity.CENTER);
        b.setSingleLine(true);
        // after setSingleLine: it counts the height in lines and would drop this
        b.setMinHeight(Math.round(40 * c.getResources().getDisplayMetrics().density));
        b.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        b.setLayoutParams(under(c.getResources().getDisplayMetrics().density));
        return b;
    }

    /** Every look by its picture (the document's look rows): MusicScape looks, or TitleScreen looks with Plain first. */
    private static View looks(@NonNull Context c, @NonNull QuickEdit.Text t, @NonNull Map<String, String> texts) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(plate(dp));
        box.setLayoutParams(under(dp));
        if (t.kind == QuickEdit.Text.Kind.SOUND_LOOK) {
            Runnable[] lit = {null};
            lit[0] = com.fadcam.ui.faditor.doc.DocVisLookRow.build(c, box, c.getString(R.string.ptk_no_look), () -> texts.get(t.arg), id -> {
                if (id == null) texts.remove(t.arg); else texts.put(t.arg, id);
                if (lit[0] != null) lit[0].run();
            });
        } else {
            cc.joycreator.textlab.LookChipRow chips = new cc.joycreator.textlab.LookChipRow(c);
            box.addView(chips, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            final cc.joycreator.textlab.TitleLook[] now = {null};
            Runnable[] lit = {null};
            lit[0] = cc.joycreator.textlab.DocHeadingLookRow.build(c, chips, () -> now[0], look -> {
                now[0] = look;
                if (look == null) texts.remove(t.arg); else texts.put(t.arg, look.key);
                if (lit[0] != null) lit[0].run();
            });
        }
        return box;
    }

    private static GradientDrawable plate(float dp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC0B0B0D);
        bg.setCornerRadius(12 * dp);
        return bg;
    }

    private static LinearLayout.LayoutParams under(float dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(6 * dp);
        return lp;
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
        if (!v.time) { row.addView(bar); return row; }
        // a long clip puts seconds under every hair of the slider: a tenth either way to land on the spot
        LinearLayout line = new LinearLayout(c);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.addView(nudge(c, "remove", c.getString(R.string.ptk_a_bit_earlier, v.label), -1, bar, v, solo, row, host));
        line.addView(bar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(nudge(c, "add", c.getString(R.string.ptk_a_bit_later, v.label), 1, bar, v, solo, row, host));
        row.addView(line);
        return row;
    }

    /** One step of a time slider; held, it keeps going. The chat steps aside while it is pressed, as for a drag. */
    private static View nudge(@NonNull Context c, @NonNull String icon, @NonNull String says, int by, @NonNull SeekBar bar,
                              @NonNull QuickEdit.Value v, @NonNull SoloView solo, @NonNull View row, @NonNull Host host) {
        float dp = c.getResources().getDisplayMetrics().density;
        TextView b = new TextView(c);
        b.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(c, R.font.materialicons));
        b.setText(icon);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTextColor(c.getResources().getColor(R.color.s_ink, c.getTheme()));
        b.setLayoutParams(new LinearLayout.LayoutParams(Math.round(40 * dp), Math.round(40 * dp)));
        b.setContentDescription(says);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(b, says);
        Runnable step = () -> {
            int to = Math.max(0, Math.min(bar.getMax(), bar.getProgress() + by));
            if (to == bar.getProgress()) return;
            bar.setProgress(to);
            PlayerHands.Video video = PlayerHands.open();
            if (video != null) video.preview(v.preview, v.min + to * v.step);
        };
        Runnable back = solo::restore;
        Runnable[] again = {null};
        again[0] = () -> { step.run(); b.postDelayed(again[0], 90); };
        b.setOnClickListener(x -> step.run());                 // a screen reader's or a keyboard's press
        b.setOnTouchListener((x, ev) -> {
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x.getParent().requestDisallowInterceptTouchEvent(true);
                    b.removeCallbacks(back);
                    solo.solo(row, host.root());
                    step.run();
                    b.postDelayed(again[0], 450);
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    b.removeCallbacks(again[0]);
                    b.postDelayed(back, 700);                  // still aside for the next tap
                    return true;
                default:
                    return true;
            }
        });
        return b;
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
