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

/**
 * The buttons for what is picked: how many, After, More, Delete, Done. Built once; the controller decides where it
 * sits. By the thumb there is room for their names; above a selection they are marks only.
 */
@SuppressLint("ViewConstructor")
final class PickBar extends LinearLayout {

    interface Actions { void after(); void delete(); void more(); void done(); }

    private final TextView count;
    private final View after, delete, more;
    private final java.util.List<TextView> names = new java.util.ArrayList<>();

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
        after = button("start", Studio.INK, R.string.pick_name_after, R.string.pick_after, a::after);
        more = button("tune", Studio.INK, R.string.pick_name_more, R.string.pick_more, a::more);
        delete = button("delete", Studio.DANGER, R.string.pick_name_delete, R.string.pick_delete, a::delete);
        button("check", Studio.ARMED, R.string.pick_name_done, R.string.pick_done, a::done);
    }

    @NonNull
    private View button(@NonNull String glyph, int colour, int name, int what, @NonNull Runnable go) {
        Context c = getContext();
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(VERTICAL);
        cell.setGravity(Gravity.CENTER);
        TextView mark = SheetKit.iconButton(c, glyph, colour, c.getString(what));
        mark.setMinHeight(SheetKit.dp(c, 28));
        mark.setMinimumHeight(SheetKit.dp(c, 28));
        mark.setClickable(false);
        mark.setFocusable(false);
        mark.setBackground(null);
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(mark);
        TextView t = new TextView(c);
        t.setText(name);
        t.setTextColor(Studio.INK_DIM);
        t.setTextSize(11);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(t);
        names.add(t);
        cell.setBackground(SheetKit.rowBackground(c));
        SheetKit.label(cell, c.getString(what));
        SheetKit.press(cell);
        cell.setFocusable(true);
        cell.setOnClickListener(v -> go.run());
        addView(cell, new LayoutParams(SheetKit.dp(c, 44), SheetKit.dp(c, 44)));
        return cell;
    }

    /** With their names, a thumb wide, when it sits at the bottom. */
    void named(boolean on) {
        for (TextView t : names) {
            t.setVisibility(on ? VISIBLE : GONE);
            View cell = (View) t.getParent();
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            lp.width = SheetKit.dp(getContext(), on ? 60 : 44);
            lp.height = SheetKit.dp(getContext(), on ? 56 : 44);
            cell.setLayoutParams(lp);
        }
    }

    /** Is there anything after the playhead to pick? The button fades, it does not jump away. */
    void canAfter(boolean on) {
        after.setEnabled(on);
        after.setAlpha(on ? 1f : 0.35f);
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
