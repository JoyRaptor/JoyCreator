package com.fadcam.vislab.room;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.DrawerSpot;
import com.fadcam.ui.faditor.tools.DrawerSpotLook;
import com.fadcam.ui.motion.Motion;

/**
 * The editor drawer's place button on a wide window (TAB-1; the same one button as Studio's drawer header, the same
 * icons and the same saved choice): ONE button showing where the drawer is now, along the bottom, beside the look, or
 * beside it full height, and a tap moves it on ({@link DrawerSpot}; owner 12-11: "one icon that toggles"). A layout
 * choice, not an edit, so never an undo step; a place, not an on/off, so never filled.
 */
final class PlaceButtons extends LinearLayout {

    interface Press {
        /** Move the drawer to {@code to}. */
        void moveTo(@NonNull DrawerSpot to);
    }

    private final ImageView button;
    private final Press press;
    @NonNull private DrawerSpot now = DrawerSpot.DROP;

    PlaceButtons(@NonNull Context c, @NonNull Press press) {
        super(c);
        this.press = press;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        button = new ImageView(c);
        int pad = Ui.dp(c, 7);
        button.setPadding(pad, pad, pad, pad);
        button.setImageTintList(ColorStateList.valueOf(Studio.INK_DIM));
        button.setOnClickListener(x -> {
            Motion.press(x);
            this.press.moveTo(now.next());
        });
        LayoutParams lp = new LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32));
        lp.setMarginEnd(Ui.dp(c, 4));
        addView(button, lp);
        setVisibility(GONE);
    }

    /** What to show now: nothing on a phone, else the one button for where the drawer is. */
    void show(boolean offered, boolean isBeside, boolean isColumn) {
        setVisibility(offered ? VISIBLE : GONE);
        now = DrawerSpot.of(isBeside, isColumn);
        button.setImageResource(DrawerSpotLook.icon(now, false));
        Ui.label(button, DrawerSpotLook.label(now, getContext(), false));
    }
}
