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

    /** On the screen this opens: true when a person tapped the app's icon (its own intent no longer says so). */
    public static final String EXTRA_FROM_ICON = "from_icon";

    /** {@code in} came from a tap on the app's icon, straight or through this splash. */
    public static boolean fromIcon(Intent in) {
        return in != null && (in.getBooleanExtra(EXTRA_FROM_ICON, false)
                || Intent.ACTION_MAIN.equals(in.getAction()) && in.hasCategory(Intent.CATEGORY_LAUNCHER));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        ImageView iv = findViewById(R.id.splash_image);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Class<?> destination = RuntimeCompat.shouldUseWatchUi(SplashActivity.this)
                    ? WatchMainActivity.class
                    : MainActivity.class;
            startActivity(new Intent(SplashActivity.this, destination)
                    .putExtra(EXTRA_FROM_ICON, fromIcon(getIntent())));
            // Apply fade transition instead of default activity animation
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
            finish();
        }, SPLASH_DELAY_MS);
    }
}
