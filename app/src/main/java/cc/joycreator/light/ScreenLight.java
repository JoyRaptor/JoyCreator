package cc.joycreator.light;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/** The whole screen as a white light, as strong as the slider says and awake for as long as it shows. */
public final class ScreenLight {

    private static final String FILE = "torch_prefs", KEY = "screen_light_brightness";

    private ScreenLight() { }

    @NonNull
    public static Dialog show(@NonNull Context c) {
        SharedPreferences saved = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        Dialog d = new Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout white = new FrameLayout(c);
        white.setBackgroundColor(Color.WHITE);

        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(SheetKit.dp(c, 6), 0, SheetKit.dp(c, 14), 0);
        GradientDrawable back = new GradientDrawable();
        back.setColor(Studio.PANEL);
        back.setCornerRadius(SheetKit.dp(c, 99));
        pill.setBackground(back);
        TextView close = SheetKit.iconButton(c, "close", Studio.INK, c.getString(R.string.close));
        close.setOnClickListener(v -> d.dismiss());
        pill.addView(close, new LinearLayout.LayoutParams(SheetKit.dp(c, 48), SheetKit.dp(c, 48)));
        SeekBar strong = new SeekBar(c);
        strong.setMax(100);
        strong.setProgress(Math.round(100 * saved.getFloat(KEY, 0.5f)));
        strong.setProgressTintList(ColorStateList.valueOf(Studio.ARMED));
        strong.setThumbTintList(ColorStateList.valueOf(Studio.ARMED));
        strong.setProgressBackgroundTintList(ColorStateList.valueOf(Studio.INK_FAINT));
        SheetKit.label(strong, c.getString(R.string.torch_brightness));
        strong.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int now, boolean finger) { bright(d, now / 100f); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { saved.edit().putFloat(KEY, b.getProgress() / 100f).apply(); }
        });
        pill.addView(strong, new LinearLayout.LayoutParams(0, SheetKit.dp(c, 48), 1f));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(SheetKit.dp(c, 300), SheetKit.dp(c, 52), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = SheetKit.dp(c, 40);
        white.addView(pill, at);

        d.setContentView(white);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(Color.WHITE));
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            WindowCompat.getInsetsController(w, white).hide(WindowInsetsCompat.Type.systemBars());
        }
        bright(d, strong.getProgress() / 100f);
        d.show();
        return d;
    }

    private static void bright(Dialog d, float to) {
        Window w = d.getWindow();
        if (w == null) return;
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.screenBrightness = Math.max(0.01f, to);        // 0 would turn some phones' screens off
        w.setAttributes(lp);
    }
}
