package com.fadcam.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.JoyToast;

/** A black screen over a take that goes on. A long press, a swipe up or three quick taps lead back, as the person has set them. */
public class PrivacyBlackActivity extends Activity {
    private static final int SWIPE = 50, SPEED = 100, NEXT_TAP_MS = 500;       // px, px a second

    private int taps;

    @Override protected void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View black = new View(this);
        black.setBackgroundColor(Color.BLACK);
        black.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        setContentView(black);

        SharedPreferencesManager p = SharedPreferencesManager.getInstance(this);
        GestureDetector hand = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(@NonNull MotionEvent e) {
                if (p.isPrivacyBlackLongPressEnabled()) leave();
            }

            @Override public boolean onFling(@Nullable MotionEvent from, @NonNull MotionEvent to, float vx, float vy) {
                boolean up = from != null && from.getY() - to.getY() > SWIPE && Math.abs(vy) > SPEED && p.isPrivacyBlackSwipeUpEnabled();
                if (up) leave();
                return up;
            }
        });
        Runnable forget = () -> taps = 0;
        black.setOnTouchListener((v, e) -> {
            hand.onTouchEvent(e);
            if (e.getAction() == MotionEvent.ACTION_DOWN && p.isPrivacyBlackTripleTapEnabled()) {
                v.removeCallbacks(forget);
                v.postDelayed(forget, NEXT_TAP_MS);
                if (++taps == 3) leave();
            }
            return true;
        });
        JoyToast.makeText(this, getString(R.string.privacy_black_mode_enabled_toast), Toast.LENGTH_SHORT).show();
    }

    private void leave() {
        if (isFinishing()) return;
        JoyToast.makeText(this, getString(R.string.privacy_black_mode_disabled_toast), Toast.LENGTH_SHORT).show();
        finish();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }
}
