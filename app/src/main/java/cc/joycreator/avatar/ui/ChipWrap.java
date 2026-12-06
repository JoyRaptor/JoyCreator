package cc.joycreator.avatar.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * A row of chips that wraps onto the next line when it runs out of width, as the pilot's {@code .rowf} / {@code ui.row}
 * (flex-wrap). Each chip keeps its own margins (RoomChip gives 6 dp to its right); {@code rowGap} is the space between lines.
 */
public final class ChipWrap extends ViewGroup {
    private final int rowGap;

    public ChipWrap(Context c, int rowGap) {
        super(c);
        this.rowGap = rowGap;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int max = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(wSpec);
        int room = max - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, lineH = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            measureChildWithMargins(v, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), 0, hSpec, 0);
            MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
            int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin, h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            if (x > 0 && x + w - lp.rightMargin > room) {                   // (a chip's own right margin may hang past the edge)
                y += lineH + rowGap;
                x = 0;
                lineH = 0;
            }
            x += w;
            lineH = Math.max(lineH, h);
            widest = Math.max(widest, x);
        }
        int height = y + lineH + getPaddingTop() + getPaddingBottom();
        int width = MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY ? max : Math.min(max, widest + getPaddingLeft() + getPaddingRight());
        setMeasuredDimension(width, resolveSize(height, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int room = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
            int w = v.getMeasuredWidth() + lp.leftMargin + lp.rightMargin, h = v.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            if (x > 0 && x + w - lp.rightMargin > room) {
                y += lineH + rowGap;
                x = 0;
                lineH = 0;
            }
            int cl = getPaddingLeft() + x + lp.leftMargin, ct = getPaddingTop() + y + lp.topMargin;
            v.layout(cl, ct, cl + v.getMeasuredWidth(), ct + v.getMeasuredHeight());
            x += w;
            lineH = Math.max(lineH, h);
        }
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof MarginLayoutParams;
    }

    @Override
    protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p);
    }

    @Override
    public ViewGroup.LayoutParams generateLayoutParams(android.util.AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }

    @Override
    protected ViewGroup.LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
