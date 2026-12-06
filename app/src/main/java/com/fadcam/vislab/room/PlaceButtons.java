package com.fadcam.vislab.room;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.motion.Motion;

/**
 * The editor drawer's two layout switches on a wide window (TAB-1, the same pair as Studio's drawer header, with the
 * same icons and the same saved choice): beside the look or along the bottom, and, beside, the editing desk or the
 * tall column. A layout choice, not an edit, so never an undo step. On = solid cyan with the icon punched out.
 */
final class PlaceButtons extends LinearLayout {

    interface Press {
        void toggleBeside();
        void toggleColumn();
    }

    private final ImageView beside, column;

    PlaceButtons(@NonNull Context c, @NonNull Press press) {
        super(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        beside = button(c, R.drawable.ic_drawer_desk_24, R.string.vl_room_place_beside, press::toggleBeside);
        column = button(c, R.drawable.ic_drawer_column_24, R.string.vl_room_place_column, press::toggleColumn);
        setVisibility(GONE);
    }

    /** What to show now: nothing on a phone, the column switch only beside. */
    void show(boolean offered, boolean isBeside, boolean isColumn) {
        setVisibility(offered ? VISIBLE : GONE);
        column.setVisibility(isBeside ? VISIBLE : GONE);
        paint(beside, isBeside);
        paint(column, isColumn);
    }

    @NonNull
    private ImageView button(@NonNull Context c, @DrawableRes int icon, @StringRes int label, @NonNull Runnable run) {
        ImageView v = new ImageView(c);
        v.setImageResource(icon);
        int pad = Ui.dp(c, 7);
        v.setPadding(pad, pad, pad, pad);
        Ui.label(v, label);
        v.setOnClickListener(x -> {
            Motion.press(x);
            run.run();
        });
        LayoutParams lp = new LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32));
        lp.setMarginEnd(Ui.dp(c, 4));
        addView(v, lp);
        return v;
    }

    private void paint(@NonNull ImageView v, boolean on) {
        v.setBackground(on ? Ui.round(Studio.ARMED, Ui.dp(getContext(), 8)) : null);
        v.setImageTintList(ColorStateList.valueOf(on ? Studio.GROUND : Studio.INK_DIM));
        v.setSelected(on);
    }
}
