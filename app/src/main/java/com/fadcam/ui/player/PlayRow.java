package com.fadcam.ui.player;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.SlantButtonDrawable;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * The player's bottom row (PLAY-g4): two quiet icons at each side and back, play, on in the middle, as the house's
 * slanted set (square, leaning, square) or as a round play between two bare icons. Its seven children in that order;
 * one that is gone leaves its place empty. On a narrow phone the middle gives way first; sideways the row keeps
 * together under the middle of the film. Back, play and on can stand over the film instead, as they did before 12-29
 * ({@link #setMiddle}); the four others stay.
 */
public final class PlayRow extends ViewGroup {

    private static final float SIDE = 44f, STEP = 48f, HEIGHT = 48f, LEAN = 13f, SEAM = 9f, WIDEST = 460f, ROUND = 62f;

    private final float d;
    private boolean slanted = true;
    /** Its seven, wherever they stand. */
    private View[] seven;
    @Nullable private LinearLayout middle;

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

    /** Back, play and on over the film, in {@code over}; null: in the row. {@code size} 1 = as large as they were. */
    public void setMiddle(@Nullable LinearLayout over, float size) {
        if (over == middle) return;
        LinearLayout was = middle;
        middle = over;
        for (int i = 2; i <= 4; i++) {
            View v = key(i);
            ((ViewGroup) v.getParent()).removeView(v);
            if (over == null) { addView(v, i, new LayoutParams(px(SIDE), px(SIDE))); continue; }
            int s = Math.round((i == 3 ? 88 : 56) * d * size);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(s, s);
            if (i == 3) at.setMargins(Math.round(36 * d * size), 0, Math.round(36 * d * size), 0);
            over.addView(v, at);
        }
        if (was != null) was.setVisibility(GONE);
        if (over != null) over.setVisibility(VISIBLE);
        dress();
        if (over != null) for (int i = 2; i <= 4; i++) look((TextView) key(i), Studio.INK, Math.round((i == 3 ? 48 : 28) * size));
        requestLayout();
    }

    private View key(int i) {
        if (seven == null) {
            seven = new View[7];
            for (int k = 0; k < 7; k++) seven[k] = getChildAt(k);
        }
        return seven[i];
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        for (int i = 0; i < 7; i++) SheetKit.press(key(i));
        dress();
    }

    private void dress() {
        for (int i = 2; i <= 4; i++) {
            TextView t = (TextView) key(i);
            boolean play = i == 3;
            if (middle != null) {
                t.setBackgroundResource(R.drawable.player_round);
            } else if (slanted) {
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
        for (int i : new int[]{0, 1, 5, 6}) key(i).measure(side, side);
        if (middle != null) {
            setMeasuredDimension(width, px(HEIGHT));
            return;
        }
        float room = Math.min(width, WIDEST * d) - 2 * (SIDE + STEP) * d;
        if (slanted) {
            float k = Math.min(1f, (room + 2 * SEAM * d) / (226f * d));
            for (int i = 2; i <= 4; i++)
                key(i).measure(MeasureSpec.makeMeasureSpec(Math.round((i == 3 ? 86 : 70) * d * k), MeasureSpec.EXACTLY), tall);
        } else {
            int skip = MeasureSpec.makeMeasureSpec(Math.round(Math.min(56 * d, (room - ROUND * d) / 2f)), MeasureSpec.EXACTLY);
            int big = MeasureSpec.makeMeasureSpec(px(ROUND), MeasureSpec.EXACTLY);
            key(2).measure(skip, tall);
            key(3).measure(big, big);
            key(4).measure(skip, tall);
        }
        setMeasuredDimension(width, px(slanted ? HEIGHT : ROUND));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = r - l, half = Math.min(w, WIDEST * d) / 2f, mid = w / 2f, y = (b - t) / 2f;
        place(key(0), mid - half, y);
        place(key(1), mid - half + STEP * d, y);
        place(key(5), mid + half - (SIDE + STEP) * d, y);
        place(key(6), mid + half - SIDE * d, y);
        if (middle != null) return;
        float seam = slanted ? SEAM * d : 0f, wide = -2 * seam;
        for (int i = 2; i <= 4; i++) wide += key(i).getMeasuredWidth();
        float x = mid - wide / 2f;
        for (int i = 2; i <= 4; i++) {
            place(key(i), x, y);
            x += key(i).getMeasuredWidth() - seam;
        }
    }

    private static void place(View v, float x, float middle) {
        int left = Math.round(x), top = Math.round(middle - v.getMeasuredHeight() / 2f);
        v.layout(left, top, left + v.getMeasuredWidth(), top + v.getMeasuredHeight());
    }

    private int px(float dp) { return Math.round(dp * d); }
}
