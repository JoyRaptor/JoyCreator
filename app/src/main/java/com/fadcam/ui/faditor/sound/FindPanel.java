package com.fadcam.ui.faditor.sound;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.Locale;

/** Ums and gaps (W1-P014, pick D2): what was found, by kind, and one button that cuts everything not kept. */
@SuppressLint("ViewConstructor")
final class FindPanel extends LinearLayout {

    interface Actions {
        void cut();
        void close();
        /** Ums need the words of the talk, and there are none yet. */
        void writeWords();
    }

    private final TextView gaps, ums, twice, go;
    private final SoundFocus focus;
    private final Actions a;
    private boolean words, listening, unread;

    FindPanel(@NonNull Context c, @NonNull SoundFocus focus, @NonNull Actions a) {
        super(c);
        this.focus = focus;
        this.a = a;
        setOrientation(VERTICAL);
        int side = SheetKit.dp(c, 12);
        setPadding(side, SheetKit.dp(c, 4), side, SheetKit.dp(c, 10));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(c);
        title.setText(R.string.sound_find_title);
        title.setTextColor(Studio.INK);
        title.setTextSize(15);
        com.fadcam.ui.type.Type.display(title, com.fadcam.ui.type.Type.BOLD);
        top.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(SheetKit.closeButton(c, a::close));
        addView(top);
        LinearLayout chips = new LinearLayout(c);
        gaps = chip(chips, SoundMarks.Kind.GAP);
        ums = chip(chips, SoundMarks.Kind.UM);
        twice = chip(chips, SoundMarks.Kind.TWICE);
        android.widget.HorizontalScrollView s = new android.widget.HorizontalScrollView(c);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(chips);
        addView(s);
        go = SheetKit.pillButton(c, "", true, v -> a.cut());
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(c, 46));
        lp.topMargin = SheetKit.dp(c, 10);
        addView(go, lp);
    }

    @NonNull
    private TextView chip(@NonNull LinearLayout in, @NonNull SoundMarks.Kind k) {
        TextView t = SheetKit.chip(getContext(), "");
        t.setMinHeight(SheetKit.dp(getContext(), 40));
        t.setTextSize(13);
        t.setOnClickListener(v -> {
            if (k != SoundMarks.Kind.GAP && !words) a.writeWords();
            else focus.show(k, !focus.shows(k));
        });
        in.addView(t);
        return t;
    }

    /** @param words whether the talk has been written out; {@code listening} while the gaps are still looked for;
     *  {@code unread}: a sound here could not be read, so its gaps are not known */
    void show(boolean words, boolean listening, boolean unread) {
        this.words = words;
        this.unread = unread;
        this.listening = listening;
        refresh();
    }

    void refresh() {
        Context c = getContext();
        int g = focus.count(SoundMarks.Kind.GAP), u = focus.count(SoundMarks.Kind.UM), t = focus.count(SoundMarks.Kind.TWICE);
        set(gaps, listening ? c.getString(R.string.sound_find_listening) : unread ? c.getString(R.string.sound_find_unread)
                : c.getResources().getQuantityString(R.plurals.sound_find_gaps, g, g), SoundMarks.Kind.GAP);
        set(ums, words ? c.getResources().getQuantityString(R.plurals.sound_find_ums, u, u) : c.getString(R.string.sound_find_no_words), SoundMarks.Kind.UM);
        set(twice, c.getString(R.string.sound_find_twice, t), SoundMarks.Kind.TWICE);
        twice.setVisibility(words ? VISIBLE : GONE);
        if (!words) SheetKit.setChipSelected(ums, false);
        long gone = 0;
        java.util.List<long[]> all = focus.going();
        for (long[] s : all) gone += s[1] - s[0];
        go.setText(all.isEmpty() ? c.getString(listening ? R.string.sound_find_listening : R.string.sound_find_nothing)
                : c.getString(R.string.sound_find_go, all.size(), String.format(Locale.getDefault(), "%.1f", gone / 1000f)));
        go.setEnabled(!all.isEmpty());
        go.setAlpha(all.isEmpty() ? 0.45f : 1f);
        SheetKit.label(go, go.getText());
    }

    private void set(@NonNull TextView v, @NonNull String s, @NonNull SoundMarks.Kind k) {
        v.setText(s);
        SheetKit.label(v, s);
        SheetKit.setChipSelected(v, focus.shows(k));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
