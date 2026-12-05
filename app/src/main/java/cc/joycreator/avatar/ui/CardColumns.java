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
 * keeps the full width, then the sections run down the left column and on down the right, split at a section label so a
 * section is never cut in two, at the label that evens the two columns most. Reading order stays: left top to bottom, then right.
 * A section starts at a view marked by {@link #sectionStart} (every section label made with {@link RoomType#label} is).
 * Sizes stay as drawn: the columns get narrower, never the controls bigger.
 */
public final class CardColumns extends LinearLayout {

    /** The narrowest a column may get before the card goes back to one column (a slider row with its value reads at this). */
    public static final int COLUMN_MIN_DP = 260;
    /** The gap between the two columns. */
    public static final int GAP_DP = 16;

    private final float dp;
    /** The first child of the right column, or -1 (one column). */
    private int split = -1;
    /** Children before the first section label (full width). */
    private int lead;

    public CardColumns(Context c) {
        super(c);
        setOrientation(VERTICAL);
        dp = c.getResources().getDisplayMetrics().density;
    }

    /** Marks {@code v} as the start of a section (where the card may break into its second column). */
    public static <T extends View> T sectionStart(T v) {
        v.setTag(R.id.avatar_section_start, Boolean.TRUE);
        return v;
    }

    static boolean starts(View v) {
        return Boolean.TRUE.equals(v.getTag(R.id.avatar_section_start));
    }

    /** True when the card is in two columns now (read by the emulator's look check). */
    public boolean twoColumns() {
        return split >= 0;
    }

    /** Two columns fit in {@code inner} pixels of width. */
    static boolean fits(int inner, float dp) {
        return inner >= Math.round((2 * COLUMN_MIN_DP + GAP_DP) * dp);
    }

    /**
     * Where the right column starts: of the section starts after the first, the one that makes the taller column shortest;
     * {@code n} when there is only one section (then one column). Pure, for the JVM check.
     */
    static int bestSplit(int[] heights, boolean[] starts, int lead) {
        int n = heights.length, total = 0;
        for (int i = lead; i < n; i++) total += heights[i];
        int best = n, bestMax = Integer.MAX_VALUE, run = 0;
        for (int i = lead; i < n; i++) {
            if (i > lead && starts[i]) {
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
        lead = n;
        for (int i = 0; i < n; i++)
            if (starts(getChildAt(i))) {
                lead = i;
                break;
            }
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED || !fits(inner, dp) || lead >= n) {
            split = -1;
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int gap = Math.round(GAP_DP * dp), colW = (inner - gap) / 2;
        int fullSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        int colSpec = MeasureSpec.makeMeasureSpec(colW + getPaddingLeft() + getPaddingRight(), MeasureSpec.EXACTLY);
        int[] hs = new int[n];
        boolean[] st = new boolean[n];
        int leadH = 0;
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            st[i] = starts(v);
            if (v.getVisibility() == GONE) continue;
            int unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            measureChildWithMargins(v, i < lead ? fullSpec : colSpec, 0, unspec, 0);
            LayoutParams lp = (LayoutParams) v.getLayoutParams();
            int room = (i < lead ? inner : colW) - lp.leftMargin - lp.rightMargin;
            if (v.getMeasuredWidth() > room)                              // a fixed width wider than the column (a tablet's 320 dp slider): held to the column
                v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, room), MeasureSpec.EXACTLY), getChildMeasureSpec(unspec, 0, lp.height));
            int h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            if (i < lead) leadH += h;
            else hs[i] = h;
        }
        int b = bestSplit(hs, st, lead);
        if (b >= n) {                                                     // one section: one column, full width
            split = -1;
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        split = b;
        int left = 0, right = 0;
        for (int i = lead; i < n; i++) {
            if (i < b) left += hs[i];
            else right += hs[i];
        }
        int h = getPaddingTop() + leadH + Math.max(left, right) + getPaddingBottom();
        setMeasuredDimension(width, resolveSize(Math.max(h, getSuggestedMinimumHeight()), heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (split < 0) {
            super.onLayout(changed, l, t, r, b);
            return;
        }
        int inner = (r - l) - getPaddingLeft() - getPaddingRight();
        int gap = Math.round(GAP_DP * dp), colW = (inner - gap) / 2;
        int x0 = getPaddingLeft(), y = getPaddingTop();
        int n = getChildCount();
        for (int i = 0; i < lead; i++) y = place(getChildAt(i), x0, y, inner);
        int yl = y, yr = y;
        for (int i = lead; i < n; i++) {
            if (i < split) yl = place(getChildAt(i), x0, yl, colW);
            else yr = place(getChildAt(i), x0 + colW + gap, yr, colW);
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
