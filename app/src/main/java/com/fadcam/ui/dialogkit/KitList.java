package com.fadcam.ui.dialogkit;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

import java.util.Locale;

/**
 * The kit's list and menu rows (UI-DIALOGS §K "List and menu rows"): the round-1 grey tiles, each a FULL pill
 * (radius half the row height), 4 dp apart; the picked row solid cyan with black words; rows that lose something
 * ("Delete", "Remove") in red. A real {@link ListView}, so a caller's {@code getListView()} and its checked rows
 * keep working.
 *
 * <p>The row Joybot sits beside moves its words in until his body clears them ({@link DialogGeometry#menuRowIn}).
 * Which rows that is depends on where they are on screen (a long list scrolls), so it is decided after layout and
 * again on every scroll, never by position in the list.</p>
 */
final class KitList extends ListView {

    /** No choice (a menu: a tap picks and closes), one choice, or several. */
    static final int NONE = 0, SINGLE = 1, MULTI = 2;

    private final CharSequence[] items;
    @Nullable private final Boolean[] ticks;
    private final float d;
    /** His body's top, measured up from the card's bottom, in px; 0 = no Joybot beside the rows. */
    private float reachUp;
    /** Where a beside-row's words start, in px from the row's start. */
    private int besideStart;
    @Nullable private View card;
    /** Set before the rows are first drawn: a picture before each row's words. */
    @Nullable com.fadcam.ui.faditor.PartThumbs.Source pictures;

    KitList(@NonNull Context c, @NonNull CharSequence[] items, int mode) { this(c, items, mode, null); }

    /** {@code ticks}: per row, null for a plain row, else the state of its tick box (a menu's on/off). */
    KitList(@NonNull Context c, @NonNull CharSequence[] items, int mode, @Nullable Boolean[] ticks) {
        super(c);
        this.items = items;
        this.ticks = ticks;
        d = c.getResources().getDisplayMetrics().density;
        setDivider(null);
        setDividerHeight(Math.round(DialogGeometry.ROW_GAP * d));
        setSelector(android.R.color.transparent);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipToPadding(false);
        setChoiceMode(mode == SINGLE ? CHOICE_MODE_SINGLE : mode == MULTI ? CHOICE_MODE_MULTIPLE : CHOICE_MODE_NONE);
        setAdapter(new Rows());
        setOnScrollListener(new OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { }
            @Override public void onScroll(AbsListView v, int first, int count, int total) { post(KitList.this::markBeside); }
        });
        addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> post(this::markBeside));
    }

    /** Joybot sits in the card's corner at {@code botDp}: rows inside his reach move their words in. */
    void besideJoybot(@NonNull View card, float botDp) {
        this.card = card;
        reachUp = DialogGeometry.menuReachUp(botDp) * d;
        besideStart = Math.round(DialogGeometry.menuWordsStart(botDp) * d);
    }

    /** Tell the rows the picked state changed (after a tap, or a caller's setItemChecked). */
    void refresh() { ((BaseAdapter) getAdapter()).notifyDataSetChanged(); }

    /** A row is beside him when any of it is lower than his head, measured from the card's bottom. */
    private void markBeside() {
        if (card == null || reachUp <= 0f) return;
        int[] cardAt = new int[2], rowAt = new int[2];
        card.getLocationInWindow(cardAt);
        float cardBottom = cardAt[1] + card.getHeight();
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            row.getLocationInWindow(rowAt);
            boolean beside = cardBottom - (rowAt[1] + row.getHeight()) < reachUp;
            int start = beside ? besideStart : Math.round(DialogGeometry.ROW_START * d);
            if (row.getPaddingStart() != start) row.setPaddingRelative(start, row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
        }
    }

    /** Row {@code i}'s tick box state, or null for a plain row. */
    @Nullable
    Boolean tickAt(int i) { return ticks == null || i < 0 || i >= ticks.length ? null : ticks[i]; }

    /** True for words that lose something: the row is drawn red. */
    static boolean losesSomething(@Nullable CharSequence words) {
        if (words == null) return false;
        String w = words.toString().toLowerCase(Locale.ROOT);
        return w.startsWith("delete") || w.startsWith("remove") || w.startsWith("move to trash") || w.startsWith("discard")
                || w.startsWith("empty trash") || w.startsWith("erase");
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return items.length; }
        @Override public Object getItem(int i) { return items[i]; }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, @Nullable View old, @NonNull ViewGroup parent) {
            Context c = parent.getContext();
            TextView t = old instanceof TextView ? (TextView) old : row(c);
            CharSequence words = items[i];
            boolean on = getChoiceMode() != CHOICE_MODE_NONE && isItemChecked(i)
                    || pictures != null && pictures.chosen(i);
            t.setText(words);
            // A menu's on/off row ends in the house tick box; its hover label and spoken name say which it is.
            Boolean tick = tickAt(i);
            CharSequence hover = tick == null ? words
                    : c.getString(tick ? R.string.dialogkit_row_ticked : R.string.dialogkit_row_unticked, words);
            t.setCompoundDrawablesRelative(null, null, tick == null ? null : tickBox(c, tick), null);
            if (pictures != null) {
                // a picture row stays the height of any other row
                t.setPaddingRelative(t.getPaddingStart(), Math.round(3 * d), t.getPaddingEnd(), Math.round(3 * d));
                com.fadcam.ui.faditor.PartThumbs.onText(t, pictures, i);
            }
            t.setContentDescription(tick == null ? null : hover);
            // The hover label makes the row take its own touches (Android 8+), so the list never heard a tap and no row
            // could be picked (Send to which project?, 12-05). The row hands its tap to the list, as the list's own tap would.
            TooltipCompat.setTooltipText(t, hover);
            t.setOnClickListener(v -> {
                int p = getPositionForView(v);
                if (p != INVALID_POSITION) performItemClick(v, p, getItemIdAtPosition(p));
            });
            GradientDrawable bg = (GradientDrawable) t.getBackground();
            bg.setColor(on ? ContextCompat.getColor(c, R.color.s_armed) : ContextCompat.getColor(c, R.color.s_zinc_60));
            t.setTextColor(on ? 0xFF000000 : losesSomething(words) || pictures != null && pictures.warns(i)
                    ? ContextCompat.getColor(c, R.color.s_danger) : ContextCompat.getColor(c, R.color.s_ink));
            t.setTypeface(KitButtons.body(c, on ? 600 : 400));
            return t;
        }

        /**
         * The house tick box (owner rule 11-21, as {@code SheetKit.tickBox}): on is a solid cyan box with the tick
         * knocked out in the ground ink, off a faint outline. Colours from the shared palette.
         */
        private TickBox tickBox(Context c, boolean on) {
            TickBox b = new TickBox(on, ContextCompat.getColor(c, R.color.s_armed), ContextCompat.getColor(c, R.color.s_on_go),
                    ContextCompat.getColor(c, R.color.s_ink_faint), d);
            int s = Math.round(TickBox.SIZE_DP * d);
            b.setBounds(0, 0, s, s);
            return b;
        }

        private TextView row(Context c) {
            TextView t = new TextView(c);
            int h = Math.round(DialogGeometry.ROW_H * d);
            t.setMinHeight(h);
            t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            int pad = Math.round(DialogGeometry.ROW_START * d);
            t.setPaddingRelative(pad, Math.round(6 * d), pad, Math.round(6 * d));
            t.setCompoundDrawablePadding(Math.round(12 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(DialogGeometry.PILL * d);   // a full pill at any height (a two-line row too)
            t.setBackground(bg);
            t.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return t;
        }
    }
}
