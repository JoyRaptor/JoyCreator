package com.fadcam.ui.faditor;

import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.type.Type;
import com.google.android.material.slider.Slider;

/** How loud a clip or a sound is, from silent to twice as loud, heard while the finger moves. Red past 100% and when muted. */
public class VolumeControlBottomSheet extends StudioSheet {

    public interface Callback {
        void onVolumeChanged(float volume, boolean muted);
    }

    private static final String VOLUME = "volume", MUTED = "muted";

    @Nullable private Callback callback;
    private float volume;
    private boolean muted;
    private TextView reading, sign, warning;
    private Slider slider;
    private SheetKit.Row mute;
    private View reset;

    public static VolumeControlBottomSheet newInstance(float volume, boolean muted) {
        Bundle b = new Bundle();
        b.putFloat(VOLUME, volume);
        b.putBoolean(MUTED, muted);
        VolumeControlBottomSheet s = new VolumeControlBottomSheet();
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
        volume = told().getFloat(VOLUME, 1f);
        muted = told().getBoolean(MUTED);
        reading = reading();
        LinearLayout all = titled(R.string.faditor_volume_title, reading);
        LinearLayout body = column();
        body.setPadding(px(SheetKit.ROW_INSET_DP), 0, px(SheetKit.ROW_INSET_DP), px(16));
        all.addView(body);

        // The loudspeaker mutes as the row under it does.
        sign = sign("volume_up", 22f);
        sign.setBackground(SheetKit.pillBackground(requireContext(), Studio.alpha(Studio.RAISED, 0)));
        sign.setFocusable(true);
        SheetKit.press(sign);
        sign.setOnClickListener(v -> set(volume, !muted, true));
        slider = slider(0f, 200f, 1f, R.string.faditor_volume_title);
        body.addView(line(sign, 40, 4, slider));

        warning = new TextView(requireContext());
        warning.setText(R.string.faditor_volume_warning);
        warning.setTextColor(Studio.DANGER);
        warning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        Type.body(warning, Type.REGULAR);
        warning.setPadding(px(44), 0, 0, px(2));
        body.addView(warning);

        mute = SheetKit.row(requireContext(), "volume_off", getString(R.string.faditor_volume_mute), false,
                SheetKit.Trail.CHECK, v -> set(volume, !muted, true));
        SheetKit.flush(mute.view, 10);
        body.addView(mute.view);
        reset = resetRow(() -> set(1f, false, true));
        SheetKit.flush(reset, 6);
        body.addView(reset);

        stand(slider, muted ? 0f : volume * 100f);
        paint();
        slider.addOnChangeListener((s, value, byFinger) -> {
            if (byFinger) set(value / 100f, muted && value <= 0f, false);
        });
        return scrolling(all);
    }

    private void set(float to, boolean silent, boolean moveSlider) {
        volume = to;
        muted = silent;
        if (moveSlider) stand(slider, silent ? 0f : to * 100f);
        paint();
        if (callback != null) callback.onVolumeChanged(to, silent);
    }

    private void paint() {
        boolean loud = !muted && volume > 1f, red = muted || loud;
        if (muted) reading.setText(R.string.faditor_tool_muted);
        else reading.setText(Math.round(volume * 100f) + "%");
        reading.setTextColor(red ? Studio.DANGER : Studio.INK_DIM);
        colour(slider, red ? Studio.DANGER : Studio.GO);
        warning.setVisibility(loud ? View.VISIBLE : View.GONE);
        reset.setVisibility(muted || Math.abs(volume - 1f) > 0.01f ? View.VISIBLE : View.GONE);

        boolean silent = muted || volume == 0f, soft = !silent && volume < 0.5f;
        sign.setText(silent ? "volume_off" : soft ? "volume_mute" : "volume_up");
        sign.setTextColor(silent || loud ? Studio.DANGER : soft ? Studio.INK_FAINT : Studio.GO);

        // Muted is a warning, not a choice: the whole row goes red with its tick.
        String next = getString(muted ? R.string.faditor_volume_unmute : R.string.faditor_volume_mute);
        if (muted) SheetKit.tintRow(mute, Studio.DANGER, true);
        else SheetKit.paintRow(mute, false, false);
        mute.label.setText(next);
        if (mute.trail != null) {
            mute.trail.setText("check");
            mute.trail.setTextColor(Studio.DANGER);
            mute.trail.setVisibility(muted ? View.VISIBLE : View.INVISIBLE);
        }
        SheetKit.label(mute.view, next);
        SheetKit.label(sign, next);
    }
}
