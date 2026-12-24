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

    /**
     * Along the top of the picture, in the editor's own frame: the picture may be zoomed, and this must not be. It goes
     * along when the picture gets another place or size (the phone turned, a drawer opened). A picture too small to hold it,
     * as with the phone on its side, leaves it to stand over {@code tools}: there it covers nothing that can be followed.
     */
    public void showOver(@NonNull FrameLayout editor, @NonNull View picture, @NonNull View tools) {
        setElevation(SheetKit.dp(getContext(), 13));
        editor.addView(this, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
        place(editor, picture, tools);
        View.OnLayoutChangeListener moved = (v, l, t, r, b, ol, ot, or, ob) -> post(() -> place(editor, picture, tools));
        picture.addOnLayoutChangeListener(moved);
        addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) { }
            @Override public void onViewDetachedFromWindow(@NonNull View v) { picture.removeOnLayoutChangeListener(moved); }
        });
    }

    private void place(FrameLayout editor, View picture, View tools) {
        if (getParent() != editor || !(picture.getParent() instanceof View)) return;
        int[] in = new int[2], at = new int[2];
        editor.getLocationInWindow(in);
        int side = SheetKit.dp(getContext(), 8), most = SheetKit.dp(getContext(), 400), w, left, top;
        if (picture.getWidth() >= SheetKit.dp(getContext(), 280)) {
            ((View) picture.getParent()).getLocationInWindow(at);
            w = Math.min(picture.getWidth() - 2 * side, most);
            left = at[0] - in[0] + picture.getLeft() + (picture.getWidth() - w) / 2;
            top = Math.max(0, at[1] - in[1] + picture.getTop()) + side;
        } else {
            tools.getLocationInWindow(at);
            w = Math.min(tools.getWidth() - 2 * side, most);
            left = at[0] - in[0] + (tools.getWidth() - w) / 2;
            measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED);
            top = at[1] - in[1] + (tools.getHeight() - getMeasuredHeight()) / 2;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
        if (lp.width == w && lp.leftMargin == left && lp.topMargin == top) return;
        lp.width = w;
        lp.leftMargin = left;
        lp.topMargin = top;
        setLayoutParams(lp);
    }
}
