package com.fadcam;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.fadcam.ui.WatchMainActivity;
import com.fadcam.utils.RuntimeCompat;

/**
 * What the app's icon opens. Android draws this screen's window background, the Joy Creator logo, the moment the icon is
 * tapped, before any of the app has run; this screen adds nothing and waits for nothing (it held the lobby back by a flat
 * 800 ms until 12-23). It routes to the right main activity:
 * - Wear OS: {@link WatchMainActivity} (minimal watch UI)
 * - Phone/tablet: {@link MainActivity}
 */
public class SplashActivity extends Activity {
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
        com.fadcam.ui.lobby.LobbyMemory.warm(this);
        Class<?> destination = RuntimeCompat.shouldUseWatchUi(this) ? WatchMainActivity.class : MainActivity.class;
        startActivity(new Intent(this, destination).putExtra(EXTRA_FROM_ICON, fromIcon(getIntent())));
        // The logo stays up until the app's own first picture is ready to take its place: no blank and no slide between.
        overridePendingTransition(0, 0);
        finish();
    }
}
