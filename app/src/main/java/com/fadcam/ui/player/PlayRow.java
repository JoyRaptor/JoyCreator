package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.dialogkit.SlantButtonDrawable;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * The player's bottom row (PLAY-g4): two quiet icons at each side and back, play, on in the middle, as the house's
 * slanted set (square, leaning, square) or as a round play between two bare icons. Its seven children in that order;
 * one that is gone leaves its place empty. On a narrow phone the middle gives way first; sideways the row keeps
 * together under the middle of the film.
 */
public final class PlayRow extends ViewGroup {

    private static final float SIDE = 44f, STEP = 48f, HEIGHT = 48f, LEAN = 13f, SEAM = 9f, WIDEST = 460f, ROUND = 62f;

    private final float d;
    private boolean slanted = true;

    public PlayRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
    }

    public void setSlanted(boolean on) {
        slanted = on;
        dress();
        requestLayout();
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        for (int i = 0; i < getChildCount(); i++) SheetKit.press(getChildAt(i));
        dress();
    }

    private void dress() {
        for (int i = 2; i <= 4; i++) {
            TextView t = (TextView) getChildAt(i);
            boolean play = i == 3;
            if (slanted) {
                SlantButtonDrawable b = new SlantButtonDrawable(Studio.alpha(Studio.RAISED, 0xD6), 0, false, LEAN * d, 7 * d, d);
                b.setShape(i == 2, i == 4, false);
                t.setBackground(b);
                look(t, Studio.INK, play ? 34 : 26);
            } else if (play) {
                GradientDrawable o = new GradientDrawable();
                o.setShape(GradientDrawable.OVAL);
                o.setColor(Studio.INK);
                t.setBackground(o);
                look(t, Studio.GROUND, 42);
            } else {
                t.setBackground(null);
                look(t, Studio.INK, 28);
            }
        }
    }

    /** Icons keep their size with large letters: the buttons do not grow. */
    private static void look(TextView t, int colour, int dp) {
        t.setTextColor(colour);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        int side = MeasureSpec.makeMeasureSpec(px(SIDE), MeasureSpec.EXACTLY), tall = MeasureSpec.makeMeasureSpec(px(HEIGHT), MeasureSpec.EXACTLY);
        for (int i : new int[]{0, 1, 5, 6}) getChildAt(i).measure(side, side);
        float room = Math.min(width, WIDEST * d) - 2 * (SIDE + STEP) * d;
        if (slanted) {
            float k = Math.min(1f, (room + 2 * SEAM * d) / (226f * d));
            for (int i = 2; i <= 4; i++)
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.round((i == 3 ? 86 : 70) * d * k), MeasureSpec.EXACTLY), tall);
        } else {
            int skip = MeasureSpec.makeMeasureSpec(Math.round(Math.min(56 * d, (room - ROUND * d) / 2f)), MeasureSpec.EXACTLY);
            int big = MeasureSpec.makeMeasureSpec(px(ROUND), MeasureSpec.EXACTLY);
            getChildAt(2).measure(skip, tall);
            getChildAt(3).measure(big, big);
            getChildAt(4).measure(skip, tall);
        }
        setMeasuredDimension(width, px(slanted ? HEIGHT : ROUND));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = r - l, half = Math.min(w, WIDEST * d) / 2f, mid = w / 2f, y = (b - t) / 2f;
        place(getChildAt(0), mid - half, y);
        place(getChildAt(1), mid - half + STEP * d, y);
        place(getChildAt(5), mid + half - (SIDE + STEP) * d, y);
        place(getChildAt(6), mid + half - SIDE * d, y);
        float seam = slanted ? SEAM * d : 0f, wide = -2 * seam;
        for (int i = 2; i <= 4; i++) wide += getChildAt(i).getMeasuredWidth();
        float x = mid - wide / 2f;
        for (int i = 2; i <= 4; i++) {
            place(getChildAt(i), x, y);
            x += getChildAt(i).getMeasuredWidth() - seam;
        }
    }

    private static void place(View v, float x, float middle) {
        int left = Math.round(x), top = Math.round(middle - v.getMeasuredHeight() / 2f);
        v.layout(left, top, left + v.getMeasuredWidth(), top + v.getMeasuredHeight());
    }

    private int px(float dp) { return Math.round(dp * d); }
}
