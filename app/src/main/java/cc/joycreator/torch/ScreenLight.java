package cc.joycreator.torch;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.util.HoverLabels;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** The whole screen white, as bright as you like and kept awake: a soft light, also for a phone without a lamp. */
public final class ScreenLight extends Dialog {

    private static final String FILE = "torch_prefs", BRIGHT = "screen_light_brightness";
    private static final int STEPS = 100;
    /** Darker than this and one could not find the way back. */
    private static final float LEAST = 0.02f;

    private final SharedPreferences prefs;

    public ScreenLight(@NonNull Context c) {
        super(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        prefs = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Context c = getContext();
        FrameLayout white = new FrameLayout(c);
        white.setId(R.id.torch_screen_light);
        white.setBackgroundColor(Color.WHITE);

        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(SheetKit.pillBackground(c, Studio.PANEL));
        int p = SheetKit.dp(c, 6);
        bar.setPadding(p, p, SheetKit.dp(c, 14), p);
        int size = SheetKit.dp(c, 44);
        bar.addView(SheetKit.closeButton(c, this::dismiss), new LinearLayout.LayoutParams(size, size));
        SeekBar bright = new SeekBar(c);
        bright.setId(R.id.torch_screen_bright);
        bright.setMax(STEPS);
        float now = prefs.getFloat(BRIGHT, 0.5f);
        bright.setProgress(Math.round(now * STEPS));
        bright.setProgressTintList(ColorStateList.valueOf(Studio.ARMED));
        bright.setThumbTintList(ColorStateList.valueOf(Studio.ARMED));
        bright.setProgressBackgroundTintList(ColorStateList.valueOf(Studio.INK_FAINT));
        SheetKit.label(bright, c.getString(R.string.torch_brightness));
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int at, boolean finger) { shine(at / (float) STEPS); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { prefs.edit().putFloat(BRIGHT, b.getProgress() / (float) STEPS).apply(); }
        });
        bar.addView(bright, new LinearLayout.LayoutParams(0, size, 1f));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        int side = SheetKit.dp(c, 20);
        at.setMargins(side, 0, side, SheetKit.dp(c, 40));
        white.addView(bar, at);
        setContentView(white);

        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.WHITE));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        shine(now);
        HoverLabels.watch(this);
    }

    private void shine(float bright) {
        Window w = getWindow();
        if (w == null) return;
        WindowManager.LayoutParams a = w.getAttributes();
        a.screenBrightness = Math.max(LEAST, Math.min(1f, bright));
        w.setAttributes(a);
    }
}
