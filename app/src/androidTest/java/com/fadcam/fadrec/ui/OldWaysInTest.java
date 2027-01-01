package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** A phone that once stood Joy Creator under another icon keeps that way in: one icon, ours, with our name, and it opens (FR1-appicons). */
@RunWith(AndroidJUnit4.class)
public class OldWaysInTest extends CameraRoomCase {

    private static final String OURS = "com.fadcam.SplashActivity";
    private final List<String> old = new ArrayList<>();

    private void set(String way, int to) {
        rig.app.getPackageManager().setComponentEnabledSetting(new ComponentName(rig.app, way), to, PackageManager.DONT_KILL_APP);
    }

    private static Bitmap drawn(Drawable d) {
        Bitmap b = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 144, 144);
        d.draw(new Canvas(b));
        return b;
    }

    /**
     * Android tells of a switched entry a second or more later, and then closes the screens opened under one that is off now.
     * The next way in is tried after that: on 1-1 such a late word closed the screen this test had just opened.
     */
    private void told(Runnable change) throws Exception {
        AtomicLong last = new AtomicLong();
        BroadcastReceiver hear = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { last.set(SystemClock.uptimeMillis()); }
        };
        IntentFilter changed = new IntentFilter(Intent.ACTION_PACKAGE_CHANGED);
        changed.addDataScheme("package");
        rig.app.registerReceiver(hear, changed);
        try {
            change.run();
            until("Android tells of the change", 30_000, () -> last.get() > 0 && SystemClock.uptimeMillis() - last.get() > 2500);
        } finally {
            rig.app.unregisterReceiver(hear);
        }
    }

    @After public void asItCame() {
        if (rig == null) return;
        set(OURS, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
        for (String way : old) set(way, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT);
    }

    @Test public void eachIsOursAndOpens() throws Exception {
        PackageManager pm = rig.app.getPackageManager();
        for (ActivityInfo a : pm.getPackageInfo(rig.app.getPackageName(), PackageManager.GET_ACTIVITIES | PackageManager.MATCH_DISABLED_COMPONENTS).activities) {
            if (a.name.startsWith("com.fadcam.MainActivity.")) old.add(a.name);
        }
        assertEquals("the old ways in: " + old, 15, old.size());
        Bitmap ours = drawn(pm.getActivityIcon(new ComponentName(rig.app, OURS)));
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(rig.app.getPackageName());
        for (String way : old) {
            told(() -> {
                set(way, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
                set(OURS, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
                for (String other : old) if (!other.equals(way)) set(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
            });
            List<ResolveInfo> on = pm.queryIntentActivities(home, 0);
            assertEquals(way + ": one icon", 1, on.size());
            assertEquals(way, on.get(0).activityInfo.name);
            assertEquals(way + ": our name", rig.app.getString(R.string.app_name), on.get(0).loadLabel(pm).toString());
            assertTrue(way + ": our picture", ours.sameAs(drawn(on.get(0).loadIcon(pm))));
            View was = byId(R.id.nav_container);
            rig.app.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(rig.app, way))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            until(way + " opens the app", 30_000, () -> {
                View now = byId(R.id.nav_container);
                return now != null && now != was && now.hasWindowFocus();
            });
        }
    }
}
