package com.fadcam.ui.capture;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.ui.dialogkit.JoyToast;

/**
 * D2, "When to record": always, when something moves or when something is heard. Nearly everybody films right away, so
 * it is a row in the camera's settings; Capture says at the top when a take will wait, and a tap there opens these words.
 * The choice is the same two switches the classic screen keeps (CaptureTriggerRow), and applies when a take starts.
 */
final class CaptureWhen {
    static final int[] NAMES = {R.string.capture_trigger_always, R.string.capture_trigger_motion, R.string.capture_trigger_sound};
    static final int[] HINTS = {R.string.capture_trigger_always_hint, R.string.capture_trigger_motion_hint, R.string.capture_trigger_sound_hint};

    private final FrameLayout slot;
    private final SharedPreferencesManager prefs;
    private final TextView[] words = new TextView[3];
    private final Runnable changed;
    private boolean open, liveTake;

    CaptureWhen(@NonNull FrameLayout slot, @NonNull Runnable changed) {
        this.slot = slot;
        this.changed = changed;
        Context c = slot.getContext();
        prefs = SharedPreferencesManager.getInstance(c);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        for (CaptureTrigger t : CaptureTrigger.values()) {
            TextView w = new TextView(c);
            w.setText(NAMES[t.ordinal()]);
            CaptureSigns.word(w, 12);
            CaptureSigns.press(w, c.getString(HINTS[t.ordinal()]));
            w.setOnClickListener(v -> choose(t));
            words[t.ordinal()] = w;
            row.addView(w, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, CaptureSigns.dp(c, 48)));
        }
        slot.addView(row, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        slot.setVisibility(View.GONE);
        paint();
    }

    CaptureTrigger chosen() { return of(prefs); }

    static CaptureTrigger of(@NonNull SharedPreferencesManager prefs) {
        return CaptureTrigger.of(prefs.isMotionModeEnabled(), prefs.isSoundTriggerEnabled());
    }

    static void save(@NonNull SharedPreferencesManager prefs, @NonNull CaptureTrigger t) {
        prefs.setMotionModeEnabled(t.motionSwitch());
        prefs.setSoundTriggerEnabled(t.soundSwitch());
    }

    /** A take is running: a change now is for the next one. */
    void setTake(boolean liveTake) { this.liveTake = liveTake; }

    boolean isOpen() { return open; }

    void open(boolean show) {
        open = show;
        changed.run();
        if (show && slot.getVisibility() == View.VISIBLE) words[chosen().ordinal()].requestFocus();
    }

    void choose(@NonNull CaptureTrigger t) {
        boolean other = t != chosen();
        save(prefs, t);
        paint();
        open(false);
        if (other && liveTake) JoyToast.makeText(slot.getContext(), R.string.capture_trigger_next_take, Toast.LENGTH_SHORT).show();
    }

    /** Re-read the choice (another screen may have changed it) and repaint. */
    void paint() {
        CaptureTrigger now = chosen();
        for (CaptureTrigger t : CaptureTrigger.values()) CaptureSigns.lit(words[t.ordinal()], t == now, true);
    }
}
