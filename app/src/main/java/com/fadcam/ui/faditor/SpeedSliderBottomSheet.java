package com.fadcam.ui.faditor;

import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.type.Type;
import com.google.android.material.slider.Slider;

import java.util.Locale;

/** How fast a clip or a sound plays: a slider, the usual speeds as chips, and whether voices keep their pitch. */
public class SpeedSliderBottomSheet extends StudioSheet {

    public interface Callback {
        /** On every step of the slider, so the picture follows the finger. */
        void onSpeedChanged(float speed);

        default void onPitchCompensationChanged(boolean enabled) {}

        /** Once, as the sheet closes: the place for work too heavy to do on every step. */
        default void onSpeedCommitted() {}
    }

    private static final String SPEED = "speed", PITCH = "pitch", NO_PITCH = "no_pitch";
    private static final float[] USUAL = {0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f, 6f, 8f, 10f};

    @Nullable private Callback callback;
    private float speed;
    private TextView reading;
    private Slider slider;
    private final TextView[] chips = new TextView[USUAL.length];
    private View reset;

    public static SpeedSliderBottomSheet newInstance(float speed) {
        return newInstance(speed, true);
    }

    public static SpeedSliderBottomSheet newInstance(float speed, boolean pitchCompensation) {
        Bundle b = new Bundle();
        b.putFloat(SPEED, speed);
        b.putBoolean(PITCH, pitchCompensation);
        SpeedSliderBottomSheet s = new SpeedSliderBottomSheet();
        s.setArguments(b);
        return s;
    }

    /** STU-8p: a sound always keeps its pitch (the export stretches it so), so there is no pitch tick to show. */
    public static SpeedSliderBottomSheet newInstanceForSound(float speed) {
        SpeedSliderBottomSheet s = newInstance(speed, true);
        s.told().putBoolean(NO_PITCH, true);
        return s;
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    @Override
    protected boolean heard() {
        return callback != null;
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        if (callback != null) callback.onSpeedCommitted();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        speed = told().getFloat(SPEED, 1f);
        reading = reading();
        LinearLayout all = titled(R.string.faditor_speed_title, reading);
        LinearLayout body = column();
        body.setPadding(px(SheetKit.ROW_INSET_DP), 0, px(SheetKit.ROW_INSET_DP), px(16));
        all.addView(body);

        slider = slider(25f, 1000f, 5f, R.string.faditor_speed_title);   // hundredths
        stand(slider, speed * 100f);
        TextView sign = sign("speed", 20f);
        sign.setTextColor(SheetKit.ROW_ICON);
        body.addView(line(sign, 32, 6, slider));
        body.addView(usual());
        body.addView(pitch());
        reset = resetRow(() -> choose(1f));
        SheetKit.flush(reset, 10);
        body.addView(reset);

        paint();
        slider.addOnChangeListener((s, value, byFinger) -> {
            if (byFinger) set(value / 100f);
        });
        return SheetKit.fitNavBar(all);
    }

    private View usual() {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < USUAL.length; i++) {
            float one = USUAL[i];
            chips[i] = SheetKit.chip(requireContext(), words(one));
            chips[i].setOnClickListener(v -> choose(one));
            row.addView(chips[i]);
        }
        HorizontalScrollView along = new HorizontalScrollView(requireContext());
        along.setHorizontalScrollBarEnabled(false);
        along.setPadding(0, px(4), 0, 0);
        along.addView(row);
        return along;
    }

    private View pitch() {
        CheckBox keep = new CheckBox(requireContext());
        SheetKit.styleCheckbox(keep);
        keep.setChecked(told().getBoolean(PITCH, true));
        keep.setText(R.string.studio_speed_maintain_pitch);
        keep.setTextColor(SheetKit.ROW_LABEL);
        keep.setTextSize(TypedValue.COMPLEX_UNIT_SP, SheetKit.ROW_SP);
        Type.body(keep, Type.REGULAR);
        keep.setButtonTintList(ColorStateList.valueOf(Studio.ARMED));
        SheetKit.label(keep, getString(R.string.lane_d_pitch_tip));
        keep.setOnCheckedChangeListener((b, on) -> {
            if (callback != null) callback.onPitchCompensationChanged(on);
        });
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, px(8), 0, 0);
        row.addView(keep);
        row.setVisibility(told().getBoolean(NO_PITCH) ? View.GONE : View.VISIBLE);
        return row;
    }

    /** A speed named outright, so the slider goes there too. */
    private void choose(float to) {
        stand(slider, to * 100f);
        set(to);
    }

    private void set(float to) {
        speed = to;
        paint();
        if (callback != null) callback.onSpeedChanged(to);
    }

    private static boolean same(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    private void paint() {
        boolean asFilmed = same(speed, 1f);
        int colour = asFilmed ? Studio.INK_FAINT : Studio.GO;
        reading.setText(words(speed));
        reading.setTextColor(colour);
        colour(slider, colour);
        for (int i = 0; i < chips.length; i++) {
            boolean on = same(USUAL[i], speed);
            SheetKit.setChipSelected(chips[i], on);
            Type.mono(chips[i], on ? Type.SEMIBOLD : Type.MEDIUM);   // so the row does not shift as the choice moves
        }
        reset.setVisibility(asFilmed ? View.GONE : View.VISIBLE);
    }

    /** 1x, 1.5x, 1.25x: every digit that counts and no more. */
    static String words(float speed) {
        int hundredths = Math.round(speed * 100f);
        if (hundredths % 100 == 0) return hundredths / 100 + "x";
        return String.format(Locale.US, hundredths % 10 == 0 ? "%.1fx" : "%.2fx", hundredths / 100.0);
    }
}
