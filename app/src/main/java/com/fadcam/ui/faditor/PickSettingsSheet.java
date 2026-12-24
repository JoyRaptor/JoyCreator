package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.pick.PickSettings;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.function.Consumer;

/** Hold the Select button: how picking works. Written straight to {@link PickSettings}; nothing to confirm. */
public class PickSettingsSheet extends BottomSheetDialogFragment {

    /** The editor hears about a change at once. */
    public interface Owner { void onPickSettingsChanged(); }

    @Override public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle state) {
        Dialog d = super.onCreateDialog(state);
        SheetKit.install(d, null);
        return d;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        final Context c = requireContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 20));
        SheetKit.Header header = SheetKit.header(c, getString(R.string.pick_settings_title), null);
        header.addTrailing(SheetKit.closeButton(c, this::dismiss));
        root.addView(header.view);
        root.addView(choice(c, R.string.pick_hold_title, R.string.pick_hold_picks, R.string.pick_hold_drawer,
                !PickSettings.holdPicks(c), on -> PickSettings.setHoldPicks(c, !on)));
        root.addView(choice(c, R.string.pick_bar_title, R.string.pick_bar_thumb, R.string.pick_bar_above,
                !PickSettings.barByThumb(c), on -> PickSettings.setBarByThumb(c, !on)));
        root.addView(choice(c, R.string.pick_box_title, R.string.pick_box_touch, R.string.pick_box_full,
                PickSettings.boxFullOnly(c), on -> PickSettings.setBoxFullOnly(c, on)));
        return SheetKit.fitNavBar(root);
    }

    /** A question and its two answers as chips; the first is how it starts. */
    @NonNull
    private View choice(@NonNull Context c, int title, int first, int second, boolean isSecond,
                        @NonNull Consumer<Boolean> set) {
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        int side = SheetKit.dp(c, 20);
        block.setPadding(side, SheetKit.dp(c, 6), side, SheetKit.dp(c, 10));
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(Studio.INK);
        t.setTextSize(14);
        t.setPadding(0, 0, 0, SheetKit.dp(c, 6));
        block.addView(t);
        LinearLayout chips = new LinearLayout(c);
        TextView[] both = {SheetKit.chip(c, getString(first)), SheetKit.chip(c, getString(second))};
        for (int i = 0; i < 2; i++) {
            final boolean on = i == 1;
            SheetKit.setChipSelected(both[i], on == isSecond);
            both[i].setOnClickListener(v -> {
                set.accept(on);
                SheetKit.setChipSelected(both[0], !on);
                SheetKit.setChipSelected(both[1], on);
                if (getActivity() instanceof Owner) ((Owner) getActivity()).onPickSettingsChanged();
            });
            chips.addView(both[i]);
        }
        // Two choices that do not fit side by side (the biggest text on a small phone) stand one above the other.
        int need = 0;
        for (TextView b : both) {
            b.measure(0, 0);
            need += b.getMeasuredWidth() + SheetKit.dp(c, 8);
        }
        if (need > c.getResources().getDisplayMetrics().widthPixels - 2 * side) chips.setOrientation(LinearLayout.VERTICAL);
        block.addView(chips);
        return block;
    }
}
