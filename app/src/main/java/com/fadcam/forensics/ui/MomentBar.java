package com.fadcam.forensics.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.LibraryViews;
import com.fadcam.ui.lobby.SlantDrawable;
import com.fadcam.ui.type.Type;

/** What to do with the chosen pictures, under the thumb: save, Story Board, Studio, Trash. Trash asks for a second tap. */
@SuppressLint("ViewConstructor")
final class MomentBar extends LinearLayout {

    interface Hand {
        void save();
        void pin();
        void studio();
        void trash();
    }

    private final LinearLayout row;
    private final LinearLayout trash;
    private boolean armed;

    MomentBar(@NonNull Context c, @NonNull Hand hand) {
        super(c);
        setId(R.id.detect_wall_bar);
        setOrientation(VERTICAL);
        View fade = new View(c);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Studio.alpha(Studio.GROUND, 0), Studio.GROUND}));
        addView(fade, new LayoutParams(-1, SheetKit.dp(c, 24)));
        row = new LinearLayout(c);
        row.setBackgroundColor(Studio.GROUND);
        row.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 4), SheetKit.dp(c, 12), SheetKit.dp(c, 10));
        row.setClickable(true);                                  // a tap beside a button must not reach the card under it
        addView(row, new LayoutParams(-1, -2));
        button(c, R.id.detect_wall_save, "file_download", R.string.detect_do_save, R.string.detect_do_save_tip, hand::save, true, false);
        button(c, R.id.detect_wall_pin, "dashboard", R.string.detect_do_pin, R.string.library_action_pin_board, hand::pin, false, false);
        button(c, R.id.detect_wall_studio, "movie_edit", R.string.detect_do_studio, R.string.library_action_open_studio, hand::studio, false, false);
        trash = button(c, R.id.detect_wall_trash, "delete", R.string.library_batch_trash, R.string.library_action_trash, () -> {
            if (armed) hand.trash(); else arm(true);
        }, false, true);
        arm(false);
        setVisibility(GONE);
    }

    private LinearLayout button(Context c, int id, String sign, int word, int tip, Runnable tap, boolean first, boolean last) {
        LinearLayout b = new LinearLayout(c);
        b.setId(id);
        b.setOrientation(VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(face(c, Studio.RAISED, first, last));
        b.setClickable(true);
        b.setFocusable(true);
        SheetKit.press(b);
        SheetKit.label(b, c.getString(tip));
        TextView s = LibraryViews.glyph(c, 20, Studio.INK);
        s.setText(sign);
        s.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        b.addView(s, new LayoutParams(-1, -2));
        TextView w = LibraryViews.line(c, 11, Studio.INK_DIM, false, Type.MEDIUM);
        w.setText(word);
        w.setGravity(Gravity.CENTER);
        LayoutParams under = new LayoutParams(-1, -2);
        under.topMargin = SheetKit.dp(c, 4);
        b.addView(w, under);
        b.setOnClickListener(v -> tap.run());
        LayoutParams p = new LayoutParams(0, SheetKit.dp(c, 54), 1);
        if (!last) p.setMarginEnd(SheetKit.dp(c, 3));
        row.addView(b, p);
        return b;
    }

    private static SlantDrawable face(Context c, int colour, boolean first, boolean last) {
        return new SlantDrawable(colour, colour, SheetKit.dp(c, DialogGeometry.LEAN), SheetKit.dp(c, DialogGeometry.ROUND_OVER), first, last);
    }

    private void arm(boolean on) {
        armed = on;
        Context c = getContext();
        trash.setBackground(face(c, on ? Studio.DANGER : Studio.RAISED, false, true));
        ((TextView) trash.getChildAt(0)).setTextColor(on ? Studio.GROUND : Studio.DANGER);
        TextView word = (TextView) trash.getChildAt(1);
        word.setTextColor(on ? Studio.GROUND : Studio.INK_DIM);
        Type.body(word, on ? Type.SEMIBOLD : Type.MEDIUM);
        word.setText(on ? R.string.library_batch_trash_again : R.string.library_batch_trash);
        SheetKit.label(trash, c.getString(on ? R.string.library_action_trash_confirm : R.string.library_action_trash));
    }

    /** Called whenever the choice changes: a Trash tapped once before was not for these. */
    void show(boolean on) {
        arm(false);
        setVisibility(on ? VISIBLE : GONE);
    }
}
