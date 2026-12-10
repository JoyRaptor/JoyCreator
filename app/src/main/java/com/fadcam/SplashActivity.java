package com.fadcam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.fadcam.ui.WatchMainActivity;
import com.fadcam.utils.RuntimeCompat;

/**
 * Simple splash screen activity showing the Joy Creator logo centered.
 * Uses a short delay, then routes to the appropriate main activity:
 * - Wear OS: {@link WatchMainActivity} (minimal watch UI)
 * - Phone/tablet: {@link MainActivity}
 */
public class SplashActivity extends Activity {
    private static final long SPLASH_DELAY_MS = 800; // short, just to show logo

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        ImageView iv = findViewById(R.id.splash_image);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> destination = RuntimeCompat.shouldUseWatchUi(SplashActivity.this)
                    ? WatchMainActivity.class
                    : MainActivity.class;
            Intent next = new Intent(SplashActivity.this, destination);
            // Debug builds only: adb-driven screen checks (a broken-screen test phone cannot tap) open a
            // screen by name through MainActivity's open_overlay. Release builds ignore it, so no other
            // app can open screens through this exported door.
            String overlay = getIntent().getStringExtra("open_overlay");
            if (BuildConfig.DEBUG && overlay != null && destination == MainActivity.class) {
                next.putExtra("open_overlay", overlay);
            }
            startActivity(next);
            // Apply fade transition instead of default activity animation
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
            finish();
        }, SPLASH_DELAY_MS);
    }
}
