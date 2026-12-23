package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.fx.VoiceTurns;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.faditor.transcript.TranscriptPanelView;
import com.fadcam.ui.type.Type;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Two voices (W1-P014, pick F3): even out by itself, and under it a volume for each person with a name. */
@SuppressLint("ViewConstructor")
final class VoicesPanel extends LinearLayout {

    interface Actions {
        void even(boolean on);
        /** A slider is taken hold of; false = nothing may be changed here. */
        boolean take();
        void volume(@NonNull String who, float db);
        void letGo(@NonNull String who);
        /** Put the first name on the words, or write the words out first. */
        void words();
        void close();
    }

    private static final int MOST_DB = 12;

    private final Actions actions;
    private final MaterialCheckBox tick;
    private final LinearLayout even, people;
    private final TextView sub, noNames, name;
    /** The people there are rows for, and each one's slider. */
    private final List<String> who = new ArrayList<>();
    private final List<SeekBar> bars = new ArrayList<>();

    VoicesPanel(@NonNull Context c, @NonNull Actions a) {
        super(c);
        actions = a;
        setOrientation(VERTICAL);
        int side = SheetKit.dp(c, 12);
        setPadding(side, SheetKit.dp(c, 4), side, SheetKit.dp(c, 10));

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(c.getString(R.string.sound_voices), 15, Studio.INK);
        Type.display(title, Type.BOLD);
        top.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(SheetKit.closeButton(c, a::close));
        addView(top);

        LinearLayout all = new LinearLayout(c);
        all.setOrientation(VERTICAL);
        even = new LinearLayout(c);
        even.setGravity(Gravity.CENTER_VERTICAL);
        even.setMinimumHeight(SheetKit.dp(c, 50));
        tick = SheetKit.tickBox(c);
        tick.setClickable(false);   // the row is pressed
        tick.setFocusable(false);
        even.addView(tick);
        LinearLayout two = new LinearLayout(c);
        two.setOrientation(VERTICAL);
        TextView n = text(c.getString(R.string.sound_voices_even), 14, Studio.INK);
        Type.body(n, Type.MEDIUM);
        sub = text("", 12, Studio.INK_DIM);
        two.addView(n);
        two.addView(sub);
        even.addView(two, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        even.setOnClickListener(v -> a.even(!tick.isChecked()));
        SheetKit.label(even, n.getText());
        all.addView(even);

        people = new LinearLayout(c);
        people.setOrientation(VERTICAL);
        all.addView(people);
        noNames = text("", 12, Studio.INK_DIM);
        noNames.setPadding(SheetKit.dp(c, 4), SheetKit.dp(c, 8), SheetKit.dp(c, 4), SheetKit.dp(c, 8));
        all.addView(noNames);
        name = SheetKit.pillButton(c, "", false, v -> a.words());
        all.addView(name, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 42)));

        NestedScrollView s = new NestedScrollView(c) {   // a phone on its side, or a table full of people
            @Override protected void onMeasure(int w, int h) {
                int most = Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST));
            }
        };
        s.addView(all);
        addView(s, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @NonNull
    private TextView text(@NonNull CharSequence what, float size, int colour) {
        TextView t = new TextView(getContext());
        t.setText(what);
        t.setTextSize(size);
        t.setTextColor(colour);
        return t;
    }

    /** @param turns who talks when; null = still listening, or it cannot be read */
    void show(@Nullable List<VoiceTurns.Turn> turns, boolean unreadable, boolean on, @NonNull List<String> names,
              @NonNull Map<String, Float> own, boolean words) {
        Context c = getContext();
        boolean ready = turns != null && !turns.isEmpty();
        tick.setChecked(on);
        even.setSelected(on);
        even.setEnabled(ready);
        even.setAlpha(ready ? 1f : 0.45f);
        if (ready) {
            VoiceTurns.Quieter q = VoiceTurns.quieter(turns);
            int by = Math.round(q.byDb);
            sub.setText(by < 2 ? c.getString(R.string.sound_voices_is_even)
                    : q.who == null ? c.getString(R.string.sound_voices_quiet_parts, by) : c.getString(R.string.sound_voices_quieter, q.who, by));
        } else sub.setText(turns == null && !unreadable ? R.string.sound_find_listening : R.string.sound_voices_nobody);
        if (!names.equals(who)) {
            who.clear();
            who.addAll(names);
            bars.clear();
            people.removeAllViews();
            for (String p : names) person(p);
        }
        for (int i = 0; i < who.size(); i++) {
            Float db = own.get(who.get(i));
            SeekBar b = bars.get(i);
            if (!b.isPressed()) b.setProgress(Math.round(((db == null ? 0 : db) + MOST_DB) * 2));
            say(b, who.get(i));
            b.setEnabled(ready);
        }
        people.setAlpha(ready ? 1f : 0.45f);
        noNames.setText(names.isEmpty() ? R.string.sound_voices_no_names : R.string.sound_voices_more_names);
        name.setText(words ? R.string.sound_voices_name : R.string.sound_write_words);
        SheetKit.label(name, name.getText());
        name.setVisibility(names.isEmpty() ? VISIBLE : GONE);
    }

    /** One person: their colour as in the words, their name, their volume. */
    private void person(@NonNull String p) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(SheetKit.dp(c, 46));
        int colour = TranscriptPanelView.getSpeakerColor(p);
        View dot = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(colour);
        dot.setBackground(g);
        LayoutParams dlp = new LayoutParams(SheetKit.dp(c, 10), SheetKit.dp(c, 10));
        dlp.setMargins(SheetKit.dp(c, 11), 0, SheetKit.dp(c, 11), 0);
        r.addView(dot, dlp);
        TextView n = text(p, 14, Studio.INK);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        Type.body(n, Type.MEDIUM);
        r.addView(n, new LayoutParams(SheetKit.dp(c, 92), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView value = text("", 13, Studio.INK_DIM);
        value.setGravity(Gravity.END);
        value.setFontFeatureSettings("tnum");
        SeekBar b = new SeekBar(c);
        ObjectDrawer.Kit.styleSlider(b, colour);
        b.setMax(MOST_DB * 4);   // half a dB each
        b.setTag(value);
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean may;
            @Override public void onStartTrackingTouch(SeekBar s) { may = actions.take(); }
            @Override public void onProgressChanged(SeekBar s, int v, boolean byHand) {
                if (!byHand) return;
                boolean step = !s.isPressed();   // a key or TalkBack: a step of its own
                if (step && !(may = actions.take()) || !may) return;
                if (v != MOST_DB * 2 && Math.abs(v - MOST_DB * 2) == 1 && !step) s.setProgress(v = MOST_DB * 2);   // it rests at 0
                say(s, p);
                actions.volume(p, db(s));
                if (step) actions.letGo(p);
            }
            @Override public void onStopTrackingTouch(SeekBar s) {
                if (may) actions.letGo(p);
                may = false;
            }
        });
        r.addView(b, new LayoutParams(0, SheetKit.dp(c, 42), 1f));
        r.addView(value, new LayoutParams(SheetKit.dp(c, 56), ViewGroup.LayoutParams.WRAP_CONTENT));
        bars.add(b);
        people.addView(r);
    }

    private static float db(@NonNull SeekBar b) { return b.getProgress() / 2f - MOST_DB; }

    private void say(@NonNull SeekBar b, @NonNull String p) {
        float v = db(b);
        String t = getContext().getString(R.string.sound_voices_db, v == 0 ? "0" : String.format(Locale.getDefault(), v == Math.round(v) ? "%+.0f" : "%+.1f", v).replace('-', '\u2212'));
        ((TextView) b.getTag()).setText(t);
        b.setContentDescription(p + " " + t);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
