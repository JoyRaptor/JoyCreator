package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

/** The Quick Settings tile "Add my copy". */
public final class PortalCopyTile extends TileService {

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::open);
        else open();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")   // the old form is the only one before Android 14
    @SuppressWarnings("deprecation")
    private void open() {
        Intent add = new Intent(this, PortalAddActivity.Read.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, add, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(add);
        }
    }
}
