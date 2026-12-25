package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.checkbox.MaterialCheckBox;

/** Tidy (W1-P014, pick I1): what a voice note needs, ticked, and one button. The ums start off, because they are a guess. */
@SuppressLint("ViewConstructor")
final class TidyPanel extends LinearLayout {

    static final int CLEAN = 0, ENDS = 1, GAPS = 2, UMS = 3;

    interface Actions {
        void go(@NonNull boolean[] want);
        void close();
    }

    private final MaterialCheckBox[] ticks = new MaterialCheckBox[4];
    private final TextView[] names = new TextView[4];
    private final LinearLayout[] rows = new LinearLayout[4];
    private final TextView go;

    TidyPanel(@NonNull Context c, @NonNull Actions a) {
        super(c);
        setOrientation(VERTICAL);
        int side = SheetKit.dp(c, 12);
        setPadding(side, SheetKit.dp(c, 4), side, SheetKit.dp(c, 10));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(c);
        title.setText(R.string.sound_tidy_title);
        title.setTextColor(Studio.INK);
        title.setTextSize(15);
        Type.display(title, Type.BOLD);
        top.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(SheetKit.closeButton(c, a::close));
        addView(top);
        row(CLEAN, R.string.sound_tidy_clean, R.string.sound_tidy_clean_sub, true);
        row(ENDS, R.string.sound_tidy_ends, 0, true);
        row(GAPS, R.string.sound_find_listening, 0, true);
        row(UMS, R.string.sound_find_no_words, R.string.sound_tidy_guess, false);
        go = SheetKit.pillButton(c, c.getString(R.string.sound_tidy_go), true, v -> {
            boolean[] want = new boolean[4];
            for (int i = 0; i < 4; i++) want[i] = ticks[i].isChecked() && rows[i].getVisibility() == VISIBLE && rows[i].isEnabled();
            a.go(want);
        });
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 46));
        lp.topMargin = SheetKit.dp(c, 8);
        addView(go, lp);
    }

    private void row(int i, int name, int sub, boolean on) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(SheetKit.dp(c, 46));
        MaterialCheckBox t = SheetKit.tickBox(c);
        t.setChecked(on);
        r.addView(t);
        LinearLayout two = new LinearLayout(c);
        two.setOrientation(VERTICAL);
        names[i] = new TextView(c);
        names[i].setText(name);
        names[i].setTextColor(Studio.INK);
        names[i].setTextSize(14);
        Type.body(names[i], Type.MEDIUM);
        two.addView(names[i]);
        if (sub != 0) {
            TextView s = new TextView(c);
            s.setText(sub);
            s.setTextColor(Studio.INK_DIM);
            s.setTextSize(12);
            two.addView(s);
        }
        r.addView(two, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setOnClickListener(v -> t.toggle());
        SheetKit.label(r, names[i].getText());
        ticks[i] = t;
        rows[i] = r;
        addView(r);
    }

    /** Starts over: everything ticked but the ums. */
    void reset() {
        for (int i = 0; i < 4; i++) ticks[i].setChecked(i != UMS);
    }

    /** @param found the counts once the sound was listened to; null = still listening
     *  @param unread a sound here could not be read, so its gaps are not known */
    void show(boolean clean, @Nullable int[] found, boolean words, boolean unread) {
        rows[CLEAN].setVisibility(clean ? VISIBLE : GONE);
        set(ENDS, getContext().getString(R.string.sound_tidy_ends), found != null && found[ENDS] > 0);
        set(GAPS, found == null ? getContext().getString(R.string.sound_find_listening)
                : unread ? getContext().getString(R.string.sound_find_unread)
                : getContext().getResources().getQuantityString(R.plurals.sound_tidy_gaps, found[GAPS], found[GAPS]), found != null && found[GAPS] > 0);
        rows[UMS].setVisibility(words ? VISIBLE : GONE);
        set(UMS, found == null ? "" : getContext().getResources().getQuantityString(R.plurals.sound_tidy_ums, found[UMS], found[UMS]),
                found != null && found[UMS] > 0);
        go.setEnabled(found != null);
        go.setAlpha(found == null ? 0.45f : 1f);
    }

    private void set(int i, @NonNull String name, boolean on) {
        names[i].setText(name);
        SheetKit.label(rows[i], name);
        rows[i].setEnabled(on);
        ticks[i].setEnabled(on);
        rows[i].setAlpha(on ? 1f : 0.45f);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
