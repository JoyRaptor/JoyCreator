package com.fadcam.ui.faditor.slides;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.KitButtons;

/**
 * Stands in a card's place when it couldn't be drawn, with a way to try again; or when its page file is missing, where
 * trying again would do nothing. Only a small plate in the middle: the video under the card stays in sight. It shrinks to
 * fit a small preview. In the editor only: a film is drawn by {@link SlideRenderActivity}, which has none of this.
 */
final class SlideCalmCard extends ViewGroup {

    private final LinearLayout plate;
    @Nullable private final Button again;
    private final TextView say;

    /** @param tryAgain null: the page is missing */
    SlideCalmCard(@NonNull Context c, @Nullable Runnable tryAgain) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        plate = new LinearLayout(c);
        plate.setOrientation(LinearLayout.VERTICAL);
        plate.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(16 * d);
        plate.setPadding(pad, pad, pad, pad);
        GradientDrawable ground = new GradientDrawable();
        ground.setColor(ContextCompat.getColor(c, R.color.s_panel));
        ground.setCornerRadius(12 * d);
        plate.setBackground(ground);
        say = new TextView(c);
        say.setText(tryAgain != null ? R.string.slide_not_drawn : R.string.slide_page_missing);
        say.setTextColor(ContextCompat.getColor(c, R.color.s_ink));
        say.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        say.setTypeface(KitButtons.body(c, 500));
        say.setGravity(Gravity.CENTER);
        // As wide as its words: a column gives its children its own width, which then was the button's, and the words were cut.
        plate.addView(say, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        addView(plate);
        if (tryAgain == null) {
            again = null;
            return;
        }
        String words = c.getString(R.string.slide_web_try_again);
        again = KitButtons.make(c, words, DialogKind.Tone.GO, KitButtons.Look.CHOSEN, words);
        KitButtons.shape(again, false, false, true);
        again.setOnClickListener(v -> tryAgain.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, Math.round(DialogGeometry.BUTTON_H * d));
        lp.topMargin = Math.round(12 * d);
        plate.addView(again, lp);
    }

    /** This point of the view is on the button. */
    boolean onButton(float x, float y) {
        if (again == null) return false;
        float s = plate.getScaleX();
        float left = plate.getX() + plate.getPivotX() * (1 - s) + again.getLeft() * s;
        float top = plate.getY() + plate.getPivotY() * (1 - s) + again.getTop() * s;
        return x >= left && y >= top && x <= left + again.getWidth() * s && y <= top + again.getHeight() * s;
    }

    /** The same, for a point of the screen. */
    boolean buttonIsAt(float screenX, float screenY) {
        Rect r = new Rect();
        if (again == null || !again.isShown() || !again.getGlobalVisibleRect(r)) return false;
        int[] window = new int[2];
        getRootView().getLocationOnScreen(window);
        return r.contains(Math.round(screenX) - window[0], Math.round(screenY) - window[1]);
    }

    private void measurePlate(int widest) {
        plate.measure(MeasureSpec.makeMeasureSpec(widest, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    /** How much smaller the plate is drawn to fit in this. */
    private float shrunk(int w, int h) {
        return Math.min(1f, Math.min(w * 0.94f / Math.max(1, plate.getMeasuredWidth()), h * 0.94f / Math.max(1, plate.getMeasuredHeight())));
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        float d = getResources().getDisplayMetrics().density;
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), best = Math.round(260 * d);
        if (w > 0 && h > 0) {
            // A small preview shrinks the plate: as wide as leaves its words the largest, and never so narrow that one breaks.
            float word = 0, most = 0;
            for (String one : say.getText().toString().split(" ")) word = Math.max(word, say.getPaint().measureText(one));
            if (again != null) {
                again.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                word = Math.max(word, again.getMeasuredWidth());
            }
            int least = Math.round(word + plate.getPaddingLeft() + plate.getPaddingRight()) + 1;
            for (int wide = best; wide >= least; wide -= Math.round(10 * d)) {
                measurePlate(wide);
                float s = shrunk(w, h);
                if (s > most) {
                    most = s;
                    best = wide;
                }
            }
        }
        measurePlate(best);
        setMeasuredDimension(View.getDefaultSize(plate.getMeasuredWidth(), ws), View.getDefaultSize(plate.getMeasuredHeight(), hs));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = plate.getMeasuredWidth(), h = plate.getMeasuredHeight(), x = (r - l - w) / 2, y = (b - t - h) / 2;
        plate.layout(x, y, x + w, y + h);
        float s = shrunk(r - l, b - t);
        plate.setPivotX(w / 2f);
        plate.setPivotY(h / 2f);
        plate.setScaleX(s);
        plate.setScaleY(s);
    }
}
