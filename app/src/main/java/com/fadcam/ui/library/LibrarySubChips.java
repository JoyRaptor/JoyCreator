package com.fadcam.ui.library;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.lobby.SlantDrawable;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;

/**
 * A second chip row under the kind chips, for a chosen kind's own sub-filter: the Projects chip's tags
 * (W1-P082) and the Supplies chip's shelves (W1-P085). The same sheared chips as {@link LibrarySourceChips},
 * a little shorter than the kind row so the two read as parent and child. The chips are given each time
 * (tags come and go); the first is always "All" (key null).
 *
 * <p>On is the owner's ON: solid cyan with the icon, words and count punched out in black. Off is zinc with
 * a grey icon; a chip whose count is 0 fades to the off grey.</p>
 */
@SuppressLint("ViewConstructor")
final class LibrarySubChips extends HorizontalScrollView {

    interface Listener {
        /** {@code key} null = All. */
        void onChip(@Nullable String key);
    }

    /** One chip: its key (null for All), icon, words, count and the hover label. */
    static final class Spec {
        final String key, glyph, label, hover;
        final int count;

        Spec(@Nullable String key, @NonNull String glyph, @NonNull String label, int count, @NonNull String hover) {
            this.key = key;
            this.glyph = glyph;
            this.label = label;
            this.count = count;
            this.hover = hover;
        }
    }

    private static final float SLANT_DP = com.fadcam.ui.dialogkit.DialogGeometry.LEAN;
    private static final float CORNER_DP = com.fadcam.ui.dialogkit.DialogGeometry.ROUND_OVER;
    private static final int HEIGHT_DP = 30;

    private final Listener listener;
    private final LinearLayout row;
    private final List<Spec> shown = new ArrayList<>();
    private String selected;

    LibrarySubChips(@NonNull Context c, @NonNull Listener listener) {
        super(c);
        this.listener = listener;
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipToPadding(false);
        setVisibility(GONE);
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(LibraryViews.dp(c, 12), LibraryViews.dp(c, 6), LibraryViews.dp(c, 12), 0);
        addView(row);
    }

    /** Height the row adds to the dock while it shows, in pixels. */
    int height() {
        return getVisibility() == VISIBLE ? LibraryViews.dp(getContext(), HEIGHT_DP + 6) : 0;
    }

    /** Show these chips (or hide the row when {@code specs} is null or holds All alone). */
    void show(@Nullable List<Spec> specs, @Nullable String chosen) {
        selected = chosen;
        boolean any = specs != null && specs.size() > 1;
        setVisibility(any ? VISIBLE : GONE);
        if (!any) return;
        if (!sameKeys(specs)) {
            row.removeAllViews();
            for (Spec s : specs) row.addView(chip(getContext(), s.glyph, s.label, s.key == null, v -> listener.onChip(s.key)));
        }
        shown.clear();
        shown.addAll(specs);
        for (int i = 0; i < specs.size(); i++) {
            Spec s = specs.get(i);
            View v = row.getChildAt(i);
            paint(v, s.key == null ? chosen == null : s.key.equals(chosen), s.count == 0 && s.key != null, s.key == null,
                    String.valueOf(s.count));
            SheetKit.label(v, s.hover);
        }
    }

    private boolean sameKeys(@NonNull List<Spec> specs) {
        if (specs.size() != shown.size() || row.getChildCount() != specs.size()) return false;
        for (int i = 0; i < specs.size(); i++) {
            Spec a = specs.get(i), b = shown.get(i);
            if (!eq(a.key, b.key) || !a.label.equals(b.label) || !a.glyph.equals(b.glyph)) return false;
        }
        return true;
    }

    private static boolean eq(@Nullable String a, @Nullable String b) {
        return a == null ? b == null : a.equals(b);
    }

    // ── one chip, also used by the tag editor in the item sheet ─────────────────

    /** A sheared chip: icon, words, and room for a count. Paint it with {@link #paint}. */
    @NonNull
    static LinearLayout chip(@NonNull Context c, @NonNull String glyph, @NonNull String label, boolean first,
                             @NonNull View.OnClickListener onTap) {
        LinearLayout view = new LinearLayout(c);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        int slant = LibraryViews.dp(c, SLANT_DP);
        view.setPadding(slant / 2 + LibraryViews.dp(c, 8), 0, slant / 2 + LibraryViews.dp(c, 9), 0);
        view.setClickable(true);
        view.setFocusable(true);
        SheetKit.press(view);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LibraryViews.dp(c, HEIGHT_DP));
        lp.setMarginEnd(Math.round(3.5f * 0.85f * c.getResources().getDisplayMetrics().density));
        view.setLayoutParams(lp);
        view.setTag(first);

        TextView icon = LibraryViews.glyph(c, 14f, Studio.INK_DIM);
        icon.setText(glyph);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(LibraryViews.dp(c, 16), LibraryViews.dp(c, 16));
        iLp.setMarginEnd(LibraryViews.dp(c, 5));
        view.addView(icon, iLp);

        TextView words = LibraryViews.line(c, 12f, Studio.INK_DIM, false, Type.MEDIUM);
        words.setText(label);
        view.addView(words);
        TextView count = LibraryViews.line(c, 10f, Studio.INK_FAINT, true, Type.MEDIUM);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cLp.setMarginStart(LibraryViews.dp(c, 6));
        view.addView(count, cLp);
        view.setOnClickListener(onTap);
        return view;
    }

    /** On: solid cyan, everything punched out in black. Off: zinc; faded when empty. {@code count} null hides it. */
    static void paint(@NonNull View chip, boolean on, boolean empty, boolean first, @Nullable String count) {
        Context c = chip.getContext();
        LinearLayout v = (LinearLayout) chip;
        TextView icon = (TextView) v.getChildAt(0), words = (TextView) v.getChildAt(1), n = (TextView) v.getChildAt(2);
        int slant = LibraryViews.dp(c, SLANT_DP);
        v.setBackground(on
                ? new SlantDrawable(Studio.ARMED, Studio.ARMED, slant, LibraryViews.dp(c, CORNER_DP), first, false)
                : new SlantDrawable(Studio.RAISED, Studio.RAISED, slant, LibraryViews.dp(c, CORNER_DP), first, false));
        icon.setTextColor(on ? Studio.GROUND : empty ? Studio.INK_OFF : Studio.INK_DIM);
        words.setTextColor(on ? Studio.GROUND : empty ? Studio.INK_OFF : Studio.INK_DIM);
        Type.body(words, on ? Type.SEMIBOLD : Type.MEDIUM);
        n.setVisibility(count == null ? GONE : VISIBLE);
        if (count != null) n.setText(count);
        n.setTextColor(on ? Studio.alpha(Studio.GROUND, 0xB3) : empty ? Studio.INK_OFF : Studio.INK_FAINT);
        v.setSelected(on);
    }
}
