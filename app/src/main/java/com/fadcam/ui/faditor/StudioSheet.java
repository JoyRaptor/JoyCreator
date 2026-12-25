package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.slider.Slider;

/** What every small sheet over the editor shares: its frame, its title, and leaving when nobody listens to it any more. */
public abstract class StudioSheet extends BottomSheetDialogFragment {

    /** Whether the editor that opened this sheet still hears it. */
    protected abstract boolean heard();

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle saved) {
        Dialog dialog = super.onCreateDialog(saved);
        // E6 (bug hunt 11-15): the phone unfolded or went dark and Android rebuilt the editor, this sheet with it but not
        // who it answers to, so every button would do nothing. It closes; the person opens it again.
        if (saved != null && !heard()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isAdded()) dismissAllowingStateLoss();
            });
        }
        SheetKit.install(dialog, null);
        return dialog;
    }

    /** What the opener said, or nothing at all. */
    @NonNull
    protected final Bundle told() {
        Bundle b = getArguments();
        return b != null ? b : Bundle.EMPTY;
    }

    protected final int px(float dp) {
        return SheetKit.dp(requireContext(), dp);
    }

    @NonNull
    protected final LinearLayout column() {
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    /** An upright stack under the sheet's title. */
    @NonNull
    protected final LinearLayout titled(int title, @Nullable View trailing) {
        LinearLayout all = column();
        SheetKit.Header head = SheetKit.header(requireContext(), getString(title), null);
        if (trailing != null) head.addTrailing(trailing);
        all.addView(head.view);
        return all;
    }

    /** As tall as it needs, scrolling when the phone is shorter, clear of the navigation bar. */
    @NonNull
    protected final View scrolling(@NonNull View all) {
        NestedScrollView s = new NestedScrollView(requireContext());
        s.setFillViewport(true);
        s.addView(all);
        return SheetKit.fitNavBar(s);
    }

    /** The red row that puts everything back. */
    @NonNull
    protected final View resetRow(@NonNull Runnable back) {
        SheetKit.Row r = SheetKit.row(requireContext(), "refresh", getString(R.string.studio_sheet_reset), false,
                SheetKit.Trail.NONE, v -> back.run());
        SheetKit.tintRow(r, Studio.DANGER, true);
        return r.view;
    }

    /** A number in the title that changes while the slider moves: its digits keep their width. */
    @NonNull
    protected final TextView reading() {
        TextView t = new TextView(requireContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, SheetKit.TITLE_SP);
        Type.mono(t, Type.SEMIBOLD);
        return t;
    }

    /** A sign and a slider on one line. */
    @NonNull
    protected final LinearLayout line(@NonNull TextView sign, float signDp, float gapDp, @NonNull View slider) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(4), 0, px(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(signDp), px(signDp));
        lp.setMarginEnd(px(gapDp));
        row.addView(sign, lp);
        row.addView(slider, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    @NonNull
    protected final TextView sign(@NonNull String ligature, float sp) {
        TextView t = new TextView(requireContext());
        t.setTypeface(SheetKit.icons(requireContext()));
        t.setText(ligature);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /**
     * A slider that stands on whole steps. Material's throws when it is given anything between two of them, and a clip can
     * be at any speed or volume (Joybot, a drag on the line): {@link #stand} puts it on the nearest.
     */
    @NonNull
    protected final Slider slider(float from, float to, float step, int name) {
        Context themed = new ContextThemeWrapper(requireContext(), R.style.Widget_FadCam_BottomSheetSlider);
        Slider s = new Slider(themed);
        s.setValueTo(to);
        s.setValueFrom(from);
        s.setValue(from);
        s.setStepSize(step);
        s.setContentDescription(getString(name));
        s.setTrackInactiveTintList(ColorStateList.valueOf(Studio.OFF));
        return s;
    }

    protected static void stand(@NonNull Slider s, float value) {
        float from = s.getValueFrom(), step = s.getStepSize();
        float on = from + Math.round((value - from) / step) * step;
        s.setValue(Math.max(from, Math.min(s.getValueTo(), on)));
    }

    protected static void colour(@NonNull Slider s, int colour) {
        s.setTrackActiveTintList(ColorStateList.valueOf(colour));
        s.setThumbTintList(ColorStateList.valueOf(colour));
    }
}
