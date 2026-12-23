package com.fadcam.fadrec.ui;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.fadcam.MainActivity;

/** The floating recorder among Android's quick settings: one tap on, one tap off. Without the permission it opens the app. */
public class OverlayTile extends TileService {

    @Override public void onStartListening() { paint(OverlayLauncher.isRunning()); }

    @Override public void onClick() {
        switch (OverlayLauncher.decide(OverlayLauncher.canDraw(this), OverlayLauncher.isRunning())) {
            case STOP:
                OverlayLauncher.stop(this);
                paint(false);
                break;
            case START:
                OverlayLauncher.start(this);
                paint(true);
                break;
            default:
                openApp();
        }
    }

    /** The lobby explains the permission and asks for it; a tile cannot. */
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(i);
        }
    }

    private void paint(boolean on) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
