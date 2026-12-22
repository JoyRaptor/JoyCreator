package com.fadcam.ui.faditor.pick;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** The buttons for what is picked: how many, Delete, More, Done. Built once; the controller decides where it sits. */
@SuppressLint("ViewConstructor")
final class PickBar extends LinearLayout {

    interface Actions { void delete(); void more(); void done(); }

    private final TextView count;
    private final View delete, more;

    PickBar(@NonNull Context c, @NonNull Actions a) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(SheetKit.dp(c, 14), 0, SheetKit.dp(c, 4), 0);
        count = new TextView(c);
        count.setTextColor(Studio.INK);
        count.setTextSize(13);
        count.setMaxLines(1);
        count.setEllipsize(TextUtils.TruncateAt.END);
        addView(count, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        delete = button("delete", Studio.DANGER, R.string.pick_delete, a::delete);
        more = button("tune", Studio.INK, R.string.pick_more, a::more);
        button("check", Studio.ARMED, R.string.pick_done, a::done);
    }

    @NonNull
    private View button(@NonNull String glyph, int colour, int what, @NonNull Runnable go) {
        Context c = getContext();
        TextView b = SheetKit.iconButton(c, glyph, colour, c.getString(what));
        b.setOnClickListener(v -> go.run());
        addView(b, new LayoutParams(SheetKit.dp(c, 44), SheetKit.dp(c, 44)));
        return b;
    }

    void show(int n) {
        count.setText(n == 0 ? getContext().getString(R.string.pick_hint)
                : getContext().getString(R.string.pick_count, n));
        delete.setVisibility(n == 0 ? GONE : VISIBLE);
        more.setVisibility(n == 0 ? GONE : VISIBLE);
    }

    /** A touch between the buttons is the bar's, never the picture's behind it. */
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) { return true; }
}
