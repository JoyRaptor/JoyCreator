package com.fadcam.ui.faditor;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;

/** Mirrors a clip left to right, top to bottom, or both. Each tap answers and closes. */
public class FlipPickerBottomSheet extends StudioSheet {

    public interface Callback {
        void onFlipChanged(boolean flipH, boolean flipV);
    }

    private static final String ACROSS = "flipH", DOWN = "flipV";

    @Nullable private Callback callback;

    public static FlipPickerBottomSheet newInstance(boolean flipH, boolean flipV) {
        Bundle b = new Bundle();
        b.putBoolean(ACROSS, flipH);
        b.putBoolean(DOWN, flipV);
        FlipPickerBottomSheet s = new FlipPickerBottomSheet();
        s.setArguments(b);
        return s;
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    @Override
    protected boolean heard() {
        return callback != null;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        boolean across = told().getBoolean(ACROSS), down = told().getBoolean(DOWN);
        LinearLayout all = titled(R.string.faditor_flip_title, null);
        all.setPadding(0, 0, 0, px(16));
        all.addView(mirror(R.string.studio_sheet_flip_horizontal, across, 0, () -> answer(!across, down)));
        // The same mirror a quarter turned is the other way over.
        all.addView(mirror(R.string.studio_sheet_flip_vertical, down, 90, () -> answer(across, !down)));
        if (across || down) {
            View back = resetRow(() -> answer(false, false));
            ((LinearLayout.LayoutParams) back.getLayoutParams()).topMargin = px(8);
            all.addView(back);
        }
        return scrolling(all);
    }

    private View mirror(int name, boolean on, float turned, Runnable tap) {
        SheetKit.Row r = SheetKit.row(requireContext(), "flip", getString(name), on, SheetKit.Trail.CHECK, v -> tap.run());
        if (r.icon != null) r.icon.setRotation(turned);
        return r.view;
    }

    private void answer(boolean across, boolean down) {
        if (callback != null) callback.onFlipChanged(across, down);
        dismiss();
    }
}
