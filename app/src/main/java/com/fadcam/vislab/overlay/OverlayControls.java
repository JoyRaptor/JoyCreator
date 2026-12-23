package com.fadcam.vislab.overlay;

import android.content.Context;
import com.fadcam.R;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.motion.Motion;
import com.fadcam.vislab.room.Ui;

import java.util.List;

/**
 * The floating visualiser's one row of controls: previous look, its name (and what it is
 * listening to), next look, box / full screen, close. Tapping the name opens every look by name
 * above the row ({@link OverlayPicker}). Frosted like the drawers, every button labelled for a
 * stylus hover.
 */
final class OverlayControls extends LinearLayout {

    interface Actions {
        void step(int dir);

        void toggleFull();

        void close();

        @NonNull List<String> lookIds();

        @NonNull List<String> lookNames();

        @Nullable String currentLook();

        void pickLook(@NonNull String id);

        /** The person is using the controls: keep them up a while longer. */
        void touched();

        /** Pixels the look list may take above the row (a short box has less). */
        int roomForList();

        /** Hear the phone's own sound (asks Android first), or stop and go back to the microphone. */
        void togglePhoneAudio();
    }

    /** The buttons' size, the row's edge, and the name's width when there is room and when there is not. */
    private static final int BUTTON_DP = 40, EDGE_DP = 6, NAME_DP = 128, NAME_LEAST_DP = 64;

    private final TextView name, hears, mode, phone;
    private final LinearLayout row;
    private final View words;
    private final OverlayPicker picker;
    private final Actions actions;

    OverlayControls(@NonNull Context c, @NonNull Actions a) {
        super(c);
        actions = a;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        picker = new OverlayPicker(c, a);
        picker.setVisibility(GONE);
        LayoutParams pl = new LayoutParams(Ui.dp(c, 300), Ui.dp(c, 228));
        pl.bottomMargin = Ui.dp(c, 6);
        addView(picker, pl);

        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        LinearLayout looks = new LinearLayout(c), box = new LinearLayout(c);
        looks.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, EDGE_DP);
        row.setPadding(p, p, p, p);
        row.setBackground(Ui.round(VisOverlayService.LEGIBLE, Ui.dp(c, EDGE_DP + BUTTON_DP / 2)));
        looks.addView(button(c, "chevron_left", c.getString(R.string.vl_ov_prev), v -> a.step(-1)));
        LinearLayout words = new LinearLayout(c);
        this.words = words;
        words.setOrientation(VERTICAL);
        words.setGravity(Gravity.CENTER);
        name = Ui.text(c, "", 13, Studio.INK, false, 600);
        name.setGravity(Gravity.CENTER);
        name.setSingleLine(true);
        hears = Ui.text(c, "", 10, Studio.INK_FAINT, false, 400);
        hears.setGravity(Gravity.CENTER);
        hears.setSingleLine(true);
        words.addView(name);
        words.addView(hears);
        Ui.label(words, R.string.vl_ov_pick_look);
        words.setOnClickListener(v -> {
            Motion.press(v);
            togglePicker();
        });
        looks.addView(words, new LayoutParams(Ui.dp(c, NAME_DP), LayoutParams.WRAP_CONTENT));
        looks.addView(button(c, "chevron_right", c.getString(R.string.vl_ov_next), v -> a.step(1)));
        phone = button(c, "speaker", c.getString(R.string.vl_ov_phone_on_tip), v -> a.togglePhoneAudio());
        box.addView(phone);
        mode = button(c, "fullscreen", c.getString(R.string.vl_ov_full_tip), v -> a.toggleFull());
        box.addView(mode);
        box.addView(button(c, "close", c.getString(R.string.vl_ov_off), v -> a.close()));
        row.addView(looks);
        row.addView(box);
        addView(row, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    }

    /** Every button whole in this much width: the name gives way first, then the row folds in two. */
    void fit(int width) {
        Context c = getContext();
        int room = width - Ui.dp(c, 5 * BUTTON_DP + 2 * EDGE_DP);
        boolean two = room < Ui.dp(c, NAME_LEAST_DP);
        if (two) room = width - Ui.dp(c, 2 * BUTTON_DP + 2 * EDGE_DP);
        room = Math.max(0, Math.min(Ui.dp(c, NAME_DP), room));
        int list = Math.min(Ui.dp(c, 300), width);
        if (words.getLayoutParams().width == room && picker.getLayoutParams().width == list) return;
        row.setOrientation(two ? VERTICAL : HORIZONTAL);
        words.getLayoutParams().width = room;
        picker.getLayoutParams().width = list;
        requestLayout();
        words.requestLayout();
        picker.requestLayout();
    }

    /** How tall the buttons are now, in pixels. */
    int rowHeight() {
        return Ui.dp(getContext(), 2 * EDGE_DP + (row.getOrientation() == VERTICAL ? 2 : 1) * BUTTON_DP);
    }

    void setLook(@NonNull String look) {
        name.setText(look);
    }

    void setSource(int kind) {
        hears.setText(kind == OverlaySound.RECORDING ? R.string.vl_ov_hear_recording
                : kind == OverlaySound.PHONE ? R.string.vl_ov_hear_phone
                : kind == OverlaySound.MIC ? R.string.vl_ov_hear_mic : R.string.vl_ov_hear_none);
        boolean on = kind == OverlaySound.PHONE;
        // ON = solid cyan with the icon cut out (the owner's rule).
        phone.setTextColor(on ? Studio.GROUND : Studio.INK);
        phone.setBackground(on ? Ui.round(Studio.ARMED, Ui.dp(getContext(), 999)) : null);
        Ui.label(phone, on ? R.string.vl_ov_phone_off_tip : R.string.vl_ov_phone_on_tip);
    }

    void setFull(boolean full) {
        mode.setText(full ? "fullscreen_exit" : "fullscreen");
        Ui.label(mode, full ? R.string.vl_ov_box_tip : R.string.vl_ov_full_tip);
    }

    private void togglePicker() {
        if (picker.getVisibility() == VISIBLE) {
            closePicker();
            return;
        }
        picker.show(actions.lookIds(), actions.lookNames(), actions.currentLook());
        LayoutParams pl = (LayoutParams) picker.getLayoutParams();
        pl.height = Math.max(Ui.dp(getContext(), 80), Math.min(Ui.dp(getContext(), 228), actions.roomForList()));
        picker.setLayoutParams(pl);
        picker.setVisibility(VISIBLE);
        actions.touched();
    }

    void closePicker() {
        picker.setVisibility(GONE);
    }

    boolean pickerOpen() {
        return picker.getVisibility() == VISIBLE;
    }

    @NonNull
    private static TextView button(@NonNull Context c, @NonNull String lig, @NonNull String hover,
                                   @NonNull View.OnClickListener l) {
        TextView t = Ui.icon(c, lig, 22, Studio.INK);
        t.setGravity(Gravity.CENTER);
        int s = Ui.dp(c, BUTTON_DP);
        t.setLayoutParams(new LayoutParams(s, s));
        Ui.label(t, hover);
        t.setOnClickListener(v -> {
            Motion.press(v);
            l.onClick(v);
        });
        return t;
    }
}
