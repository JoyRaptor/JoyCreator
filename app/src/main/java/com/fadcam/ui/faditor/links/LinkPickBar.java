package com.fadcam.ui.faditor.links;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/** While Link waits for what to follow: the question at the top of the picture, with the list of names and a way out. */
public final class LinkPickBar extends LinearLayout {

    public LinkPickBar(@NonNull Context c, @NonNull String childName, @NonNull Runnable names, @NonNull Runnable stop) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(SheetKit.cardBackground(c));
        setPadding(SheetKit.dp(c, 14), SheetKit.dp(c, 2), SheetKit.dp(c, 4), SheetKit.dp(c, 2));
        setClickable(true);                   // a tap on the bar is not a tap on the picture under it
        TextView ask = new TextView(c);
        ask.setText(c.getString(R.string.links_pick_bar, childName));
        ask.setTextColor(Studio.INK);
        ask.setTextSize(13);
        ask.setMaxLines(2);
        Type.body(ask, Type.REGULAR);
        addView(ask, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView list = SheetKit.pillButton(c, c.getString(R.string.links_pick_bar_list), true, v -> names.run());
        SheetKit.label(list, c.getString(R.string.links_pick_bar_list_desc));
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(c, 10));
        addView(list, lp);
        TextView no = SheetKit.iconButton(c, "close", Studio.INK_DIM, c.getString(R.string.links_pick_bar_stop_desc));
        no.setOnClickListener(v -> stop.run());
        addView(no);
    }

    /** Along the top of the picture, in the editor's own frame: the picture may be zoomed, and this must not be. */
    public void showOver(@NonNull FrameLayout editor, @NonNull View picture) {
        Context c = getContext();
        int[] in = new int[2], at = new int[2];
        editor.getLocationInWindow(in);
        ((View) picture.getParent()).getLocationInWindow(at);
        int side = SheetKit.dp(c, 8);
        int w = Math.min(picture.getWidth() - 2 * side, SheetKit.dp(c, 400));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        lp.leftMargin = at[0] - in[0] + picture.getLeft() + (picture.getWidth() - w) / 2;
        lp.topMargin = Math.max(0, at[1] - in[1] + picture.getTop()) + side;
        setElevation(SheetKit.dp(c, 13));
        editor.addView(this, lp);
    }
}
