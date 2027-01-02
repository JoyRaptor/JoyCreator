package com.fadcam.ui.capture.prompter;

import android.app.Activity;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.checkbox.MaterialCheckBox;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1d: the teleprompter's look, word size, column width, mirror and (DOC-1g) the countdown, in one sheet that
 * leaves the picture in sight (no dim) so each change shows on the words at once. The five looks are the engine's
 * (owner 12-10: all five ship, Clean dark the default).
 */
final class PrompterTune {

    interface Host {
        void onTune(@NonNull String look, float size, float width, boolean mirror, float backing);
    }

    private PrompterTune() {}

    static void show(@NonNull Activity a, @NonNull PrompterPrefs prefs, @NonNull Host host) {
        final String[] look = {prefs.look()};
        final float[] size = {prefs.size()}, width = {prefs.width()}, backing = {prefs.backing()};
        final boolean[] mirror = {prefs.mirror()};
        BottomSheetDialog d = new BottomSheetDialog(a);
        ScrollView scroll = new ScrollView(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset = SheetKit.dp(a, SheetKit.ROW_INSET_DP);
        body.setPadding(0, 0, 0, SheetKit.dp(a, 14));
        body.addView(SheetKit.header(a, a.getString(R.string.capture_prompter_tune), null).view);
        Runnable apply = () -> host.onTune(look[0], size[0], width[0], mirror[0], backing[0]);

        // the five looks
        body.addView(section(a, R.string.capture_prompter_look_title, inset));
        LinearLayout chips = new LinearLayout(a);
        chips.setPadding(inset, 0, inset, SheetKit.dp(a, 6));
        List<TextView> all = new ArrayList<>();
        for (DocLook l : DocLooks.all()) {
            TextView chip = SheetKit.chip(a, l.name);
            SheetKit.label(chip, a.getString(R.string.capture_prompter_look_pick, l.name));
            com.fadcam.doc.DocLookMark.on(chip, l);
            choose(chip, l.id.equals(look[0]));
            chip.setOnClickListener(v -> {
                look[0] = l.id;
                for (int i = 0; i < all.size(); i++) choose(all.get(i), DocLooks.IDS.get(i).equals(l.id));
                apply.run();
            });
            all.add(chip);
            chips.addView(chip);
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        body.addView(hs);

        // word size and column width: - value +
        body.addView(section(a, R.string.capture_prompter_size_title, inset));
        body.addView(stepper(a, inset, "remove", R.string.capture_prompter_smaller, "add",
                R.string.capture_prompter_bigger, () -> Math.round(size[0] * 100) + "%", dir -> {
                    size[0] = PrompterPlace.stepSize(size[0], dir);
                    apply.run();
                }));
        body.addView(section(a, R.string.capture_prompter_width_title, inset));
        body.addView(stepper(a, inset, "remove", R.string.capture_prompter_narrower, "add",
                R.string.capture_prompter_wider, () -> Math.round(width[0] * 100) + "%", dir -> {
                    width[0] = PrompterPlace.stepWidth(width[0], dir);
                    apply.run();
                }));

        body.addView(section(a, R.string.capture_prompter_backing_title, inset));
        body.addView(stepper(a, inset, "remove", R.string.capture_prompter_clearer, "add",
                R.string.capture_prompter_more_solid, () -> Math.round(backing[0] * 100) + "%", dir -> {
                    backing[0] = PrompterPlace.stepBacking(backing[0], dir);
                    apply.run();
                }));

        // mirror: an on/off setting is a tick box (house rule 11-21)
        MaterialCheckBox tick = SheetKit.tickBox(a);
        tick.setText(R.string.capture_prompter_mirror);
        tick.setChecked(mirror[0]);
        SheetKit.label(tick, a.getString(R.string.capture_prompter_mirror_tip));
        tick.setOnCheckedChangeListener((b, on) -> {
            mirror[0] = on;
            apply.run();
        });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.setMargins(inset, SheetKit.dp(a, 8), inset, 0);
        body.addView(tick, tl);

        // DOC-1g: the 3-2-1 before the words roll on a take; on unless he turns it off
        MaterialCheckBox count = SheetKit.tickBox(a);
        count.setText(R.string.capture_prompter_countdown);
        count.setChecked(prefs.countdown());
        SheetKit.label(count, a.getString(R.string.capture_prompter_countdown_tip));
        count.setOnCheckedChangeListener((b, on) -> prefs.countdown(on));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.setMargins(inset, SheetKit.dp(a, 4), inset, 0);
        body.addView(count, cl);

        scroll.addView(body);
        d.setContentView(SheetKit.fitNavBar(scroll));
        SheetKit.install(d, null);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        if (d.getWindow() != null) d.getWindow().setDimAmount(0f);   // the words stay in sight while you change them
        d.show();
    }

    /** The chosen look is solid cyan with dark words, as every other choice in this room (owner rule: never a tint). */
    private static void choose(TextView chip, boolean on) {
        SheetKit.setChipSelected(chip, on);
        if (!on) return;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(SheetKit.dp(chip.getContext(), 20));
        g.setColor(Studio.ARMED);
        chip.setBackground(g);
        chip.setTextColor(androidx.core.content.ContextCompat.getColor(chip.getContext(), R.color.s_on_go));
    }

    private interface Value { String now(); }

    private interface Step { void by(int dir); }

    private static LinearLayout section(Activity a, int words, int inset) {
        LinearLayout s = SheetKit.sectionLabel(a, a.getString(words), 0);
        s.setPadding(inset, SheetKit.dp(a, 8), inset, SheetKit.dp(a, 4));
        return s;
    }

    private static LinearLayout stepper(Activity a, int inset, String less, int lessWords, String more, int moreWords,
                                        Value value, Step step) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(inset, 0, inset, 0);
        TextView minus = SheetKit.iconButton(a, less, Studio.INK, a.getString(lessWords));
        TextView v = new TextView(a);
        v.setTextColor(Studio.INK);
        v.setTextSize(14f);
        v.setGravity(Gravity.CENTER);
        v.setMinWidth(SheetKit.dp(a, 64));
        v.setText(value.now());
        TextView plus = SheetKit.iconButton(a, more, Studio.INK, a.getString(moreWords));
        minus.setOnClickListener(x -> { step.by(-1); v.setText(value.now()); });
        plus.setOnClickListener(x -> { step.by(1); v.setText(value.now()); });
        row.addView(minus);
        row.addView(v);
        row.addView(plus);
        return row;
    }
}
