package cc.joycreator.files;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

/**
 * One row of films in the chooser (FILES-1): its tiles side by side, each as wide as the row
 * rule gave it, 14 apart, starting 16 from the left. The lines around a chosen film reach
 * outside its tile, so nothing here is clipped.
 */
final class FilmRowView extends ViewGroup {

    /** The space at both sides of a row, between two films, and between two rows, in dp. */
    static final float SIDE = 16f, GAP = 14f, BETWEEN = 12f;

    private final float d;
    private float[] widths = new float[0];
    private float high;

    FilmRowView(@NonNull Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
    }

    /** How many tiles the row holds, and how wide each is and how high they all are, in px. */
    void shape(@NonNull float[] widths, float high) {
        this.widths = widths;
        this.high = high;
        while (getChildCount() < widths.length) addView(new FilmTile(getContext()));
        while (getChildCount() > widths.length) removeViewAt(getChildCount() - 1);
        requestLayout();
    }

    @NonNull FilmTile tile(int i) {
        return (FilmTile) getChildAt(i);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int tileHigh = Math.round(high + FilmTile.UNDER * d);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.max(1, Math.round(widths[i])), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(tileHigh, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), tileHigh + Math.round(BETWEEN * d));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float x = SIDE * d;
        for (int i = 0; i < getChildCount(); i++) {
            View tile = getChildAt(i);
            int left = Math.round(x);
            tile.layout(left, 0, left + tile.getMeasuredWidth(), tile.getMeasuredHeight());
            x += widths[i] + GAP * d;
        }
    }
}
