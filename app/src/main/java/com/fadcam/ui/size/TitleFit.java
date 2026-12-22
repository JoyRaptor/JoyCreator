package com.fadcam.ui.size;

import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * A screen title that steps down in size when the buttons after it would otherwise be pushed off the
 * edge (a small screen with large text). Works for a title in a horizontal row of fixed-size buttons:
 * it gives back exactly the width the row is short of.
 */
public final class TitleFit {
    private TitleFit() { }

    public static void keep(@NonNull TextView title) {
        title.setMaxLines(1);
        final float wanted = title.getTextSize();
        ViewGroup row = (ViewGroup) title.getParent();
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l == or - ol && title.getTag() != null) return;
            int others = row.getPaddingLeft() + row.getPaddingRight();
            for (int i = 0; i < row.getChildCount(); i++) {
                View c = row.getChildAt(i);
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) c.getLayoutParams();
                if (c.getVisibility() == View.GONE) continue;
                others += lp.leftMargin + lp.rightMargin;
                if (c != title && lp.width > 0) others += lp.width;
            }
            float size = sizeFor(wanted, title.getPaint().measureText(title.getText().toString()
                    .toUpperCase(java.util.Locale.getDefault())) * wanted / title.getTextSize() + 2f, r - l - others);
            title.setTag(size);
            if (Math.abs(size - title.getTextSize()) > 0.5f) {
                title.post(() -> title.setTextSize(TypedValue.COMPLEX_UNIT_PX, size));
            }
        });
    }

    /** The text size that fits: the wanted one, or less in proportion, never under half. */
    static float sizeFor(float wanted, float widthAtWanted, float room) {
        if (widthAtWanted <= room || widthAtWanted <= 0f) return wanted;
        return Math.max(wanted / 2f, wanted * room / widthAtWanted);
    }
}
