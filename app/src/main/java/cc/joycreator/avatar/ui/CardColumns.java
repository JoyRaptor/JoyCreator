package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import com.fadcam.R;

/**
 * The card's column under the stage (or beside it). On a phone it is one column, as before. On a wide panel (a tablet held
 * upright gives the card about 600 dp) one column left the right half blank (the owner, 11-28: "random blank spots"), so the
 * sections stand in two columns there: what comes before the first section label (the part's name, its chips, the body map)
 * keeps the full width, and so does a view marked {@link #fullWidth} (the performer's two pads); between them the sections run
 * down the left column and on down the right, split at a section label so a section is never cut in two, at the label that
 * evens the two columns most. Reading order stays: left top to bottom, then right. A section starts at a view marked by
 * {@link #sectionStart} (every section label made with {@link RoomType#label} is). Sizes stay as drawn: the columns get
 * narrower, never the controls bigger; a fixed width wider than its column (a tablet's 320 dp slider) is held to the column.
 */
public final class CardColumns extends LinearLayout {

    /** The narrowest a column may get before the card goes back to one column (a slider row with its value reads at this). */
    public static final int COLUMN_MIN_DP = 260;
    /** The gap between the two columns. */
    public static final int GAP_DP = 16;

    private final float dp;
    /** Per child: 0 full width, 1 left column, 2 right column; null when the whole card is one column. */
    private int[] where;

    public CardColumns(Context c) {
        super(c);
        setOrientation(VERTICAL);
        dp = c.getResources().getDisplayMetrics().density;
    }

    /**
     * One label column per card (audit item 25): every slider row (the pilot's .sl: label, track, value) under {@code card}
     * gets the widest label width any of them asked for, so the tracks start in one line down the card. Returns that width
     * (0 when the card has no sliders).
     */
    public static int evenLabels(android.view.ViewGroup card) {
        java.util.List<View> labels = new java.util.ArrayList<>();
        sliderLabels(card, labels);
        int w = 0;
        for (View l : labels) w = Math.max(w, l.getLayoutParams().width);
        for (View l : labels) {
            android.view.ViewGroup.LayoutParams lp = l.getLayoutParams();
            if (lp.width != w) {
                lp.width = w;
                l.setLayoutParams(lp);
            }
        }
        return w;
    }

    private static void sliderLabels(android.view.ViewGroup g, java.util.List<View> out) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (!(v instanceof android.view.ViewGroup)) continue;
            android.view.ViewGroup k = (android.view.ViewGroup) v;
            if (k instanceof LinearLayout && k.getChildCount() == 3 && (k.getChildAt(1) instanceof android.widget.SeekBar || k.getChildAt(1).getTag() == RoomSeg.TRACK)
                    && k.getChildAt(0) instanceof android.widget.TextView && k.getChildAt(0).getLayoutParams().width > 0) out.add(k.getChildAt(0));
            else sliderLabels(k, out);
        }
    }

    /** Marks {@code v} as the start of a section (where the card may break into its second column). */
    public static <T extends View> T sectionStart(T v) {
        v.setTag(R.id.avatar_section_start, Boolean.TRUE);
        return v;
    }

    /** Marks {@code v} to span both columns of a wide card. */
    public static <T extends View> T fullWidth(T v) {
        v.setTag(R.id.avatar_full_width, Boolean.TRUE);
        return v;
    }

    static boolean starts(View v) {
        return Boolean.TRUE.equals(v.getTag(R.id.avatar_section_start));
    }

    static boolean full(View v) {
        return Boolean.TRUE.equals(v.getTag(R.id.avatar_full_width));
    }

    /** True when the card is in two columns now (read by the emulator's look check). */
    public boolean twoColumns() {
        return where != null;
    }

    /** Two columns fit in {@code inner} pixels of width. */
    static boolean fits(int inner, float dp) {
        return inner >= Math.round((2 * COLUMN_MIN_DP + GAP_DP) * dp);
    }

    /**
     * Where the right column starts within {@code from..to}: of the section starts after the first, the one that makes the taller
     * column shortest; {@code to} when there is only one section (then one column). Pure.
     */
    static int bestSplit(int[] heights, boolean[] starts, int from, int to) {
        int total = 0;
        for (int i = from; i < to; i++) total += heights[i];
        int best = to, bestMax = Integer.MAX_VALUE, run = 0;
        for (int i = from; i < to; i++) {
            if (i > from && starts[i] && !starts[i - 1]) {                // (not right under a heading: "EYELIDS" ended the left column
                                                                          // with "THE LIDS ARE" and all its rows in the right: look part 3)
                int m = Math.max(run, total - run);
                if (m < bestMax) {
                    bestMax = m;
                    best = i;
                }
            }
            run += heights[i];
        }
        return best;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int inner = width - getPaddingLeft() - getPaddingRight();
        int n = getChildCount();
        int lead = n;
        for (int i = 0; i < n; i++)
            if (starts(getChildAt(i))) {
                lead = i;
                break;
            }
        where = null;
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED || !fits(inner, dp) || lead >= n) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int colW = (inner - Math.round(GAP_DP * dp)) / 2;
        int[] at = new int[n], hs = new int[n];
        boolean[] st = new boolean[n];
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            st[i] = starts(v);
            at[i] = i < lead || full(v) ? 0 : 1;
            if (v.getVisibility() != GONE) hs[i] = measureIn(v, at[i] == 0 ? inner : colW);
        }
        boolean any = false;
        for (int i = 0; i < n; ) {                                        // each run of column children between full-width ones
            if (at[i] == 0) {
                i++;
                continue;
            }
            int end = i;
            while (end < n && at[end] != 0) end++;
            int b = bestSplit(hs, st, i, end);
            if (b < end) {
                any = true;
                for (int k = b; k < end; k++) at[k] = 2;
            } else for (int k = i; k < end; k++) {                       // one section: one column, the whole width
                at[k] = 0;
                if (getChildAt(k).getVisibility() != GONE) hs[k] = measureIn(getChildAt(k), inner);
            }
            i = end;
        }
        if (!any) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        where = at;
        int y = getPaddingTop(), left = 0, right = 0;
        for (int i = 0; i < n; i++) {
            if (at[i] == 0) {
                y += Math.max(left, right) + hs[i];
                left = right = 0;
            } else if (at[i] == 1) left += hs[i];
            else right += hs[i];
        }
        y += Math.max(left, right) + getPaddingBottom();
        setMeasuredDimension(width, resolveSize(Math.max(y, getSuggestedMinimumHeight()), heightSpec));
    }

    /** Measures one child {@code w} wide (its margins inside that); its height with margins. */
    private int measureIn(View v, int w) {
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        int unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int spec = MeasureSpec.makeMeasureSpec(w + getPaddingLeft() + getPaddingRight(), MeasureSpec.EXACTLY);
        measureChildWithMargins(v, spec, 0, unspec, 0);
        int room = w - lp.leftMargin - lp.rightMargin;
        if (v.getMeasuredWidth() > room)                                  // a fixed width wider than the column: held to the column
            v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, room), MeasureSpec.EXACTLY), getChildMeasureSpec(unspec, 0, lp.height));
        return v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int[] at = where;
        if (at == null || at.length != getChildCount()) {
            super.onLayout(changed, l, t, r, b);
            return;
        }
        int inner = (r - l) - getPaddingLeft() - getPaddingRight();
        int gap = Math.round(GAP_DP * dp), colW = (inner - gap) / 2;
        int x0 = getPaddingLeft(), y = getPaddingTop(), yl = y, yr = y;
        for (int i = 0; i < at.length; i++) {
            View v = getChildAt(i);
            if (at[i] == 0) {
                y = Math.max(yl, yr);
                y = place(v, x0, y, inner);
                yl = yr = y;
            } else if (at[i] == 1) yl = place(v, x0, yl, colW);
            else yr = place(v, x0 + colW + gap, yr, colW);
        }
    }

    /** Lays one child in a column {@code w} wide at x, y (its margins and its sideways gravity kept); the y under it. */
    private int place(View v, int x, int y, int w) {
        if (v.getVisibility() == GONE) return y;
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
        int g = Gravity.getAbsoluteGravity(lp.gravity, getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
        int cx = g == Gravity.CENTER_HORIZONTAL ? x + lp.leftMargin + (w - lp.leftMargin - lp.rightMargin - cw) / 2
                : g == Gravity.RIGHT ? x + w - lp.rightMargin - cw : x + lp.leftMargin;
        int cy = y + lp.topMargin;
        v.layout(cx, cy, cx + cw, cy + ch);
        return cy + ch + lp.bottomMargin;
    }
}
