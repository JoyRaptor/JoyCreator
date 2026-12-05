package cc.joycreator.updates;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;

/** As tall as its words, up to a share of the screen; then it scrolls, so the buttons stay in view. */
final class CappedScrollView extends NestedScrollView {

    private static final float SCREEN_SHARE = 0.38f;

    CappedScrollView(@NonNull Context c) {
        super(c);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int cap = Math.round(getResources().getDisplayMetrics().heightPixels * SCREEN_SHARE);
        if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
            cap = Math.min(cap, MeasureSpec.getSize(heightSpec));
        }
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
    }
}
