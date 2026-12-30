package com.fadcam.ui.player;

import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.Rational;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.R;

import java.util.Collections;

/** The player in Android's small window over other apps (PLAY-g4), with its own play and pause button on it. */
final class PlayerSmall {

    private static final String ACTION = "com.fadcam.player.SMALL_PLAY";

    private final PlayerActivity a;
    @Nullable private BroadcastReceiver press;

    PlayerSmall(@NonNull PlayerActivity a) { this.a = a; }

    static boolean can(@NonNull Context c) {
        return Build.VERSION.SDK_INT >= 26 && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    /** False when Android refuses (the person switched it off for the app). */
    boolean enter(float aspect) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            return a.enterPictureInPictureMode(params(aspect));
        } catch (IllegalStateException | IllegalArgumentException e) {
            FLog.w("PlayerSmall", "no small window: " + e.getMessage());
            return false;
        }
    }

    void changed(boolean small) {
        if (small && press == null) {
            press = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) { a.togglePlay(); }
            };
            ContextCompat.registerReceiver(a, press, new IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED);
        } else if (!small) close();
    }

    /** Play became pause or the other way round. */
    void refresh(float aspect) {
        if (Build.VERSION.SDK_INT >= 26 && press != null) a.setPictureInPictureParams(params(aspect));
    }

    void close() {
        if (press != null) a.unregisterReceiver(press);
        press = null;
    }

    @androidx.annotation.RequiresApi(26)
    private PictureInPictureParams params(float aspect) {
        float r = Math.max(0.42f, Math.min(2.38f, aspect > 0 ? aspect : 16 / 9f));      // Android takes no longer shape
        boolean plays = a.wantsToPlay();
        String words = a.getString(plays ? R.string.player_pause : R.string.player_play);
        PendingIntent tap = PendingIntent.getBroadcast(a, 0, new Intent(ACTION).setPackage(a.getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Icon icon = Icon.createWithResource(a, plays ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        return new PictureInPictureParams.Builder().setAspectRatio(new Rational(Math.round(r * 1000), 1000))
                .setActions(Collections.singletonList(new RemoteAction(icon, words, words, tap))).build();
    }
}
