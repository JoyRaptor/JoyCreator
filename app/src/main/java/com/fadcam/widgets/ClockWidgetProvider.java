package com.fadcam.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;

import cc.joycreator.clock.ClockFace;

/** Hands the clock to the home screen. This name must stay: every clock already out there is tied to it. */
public final class ClockWidgetProvider extends AppWidgetProvider {

    private static final String OLD_ALARM = "com.fadcam.widgets.ACTION_UPDATE_CLOCK";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, both(c, m.getAppWidgetOptions(id)));
        AlarmManager alarms = c.getSystemService(AlarmManager.class);       // one an early version left running, every minute
        if (alarms != null) alarms.cancel(PendingIntent.getBroadcast(c, 0, new Intent(c, ClockWidgetProvider.class).setAction(OLD_ALARM), PendingIntent.FLAG_IMMUTABLE));
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle now) { m.updateAppWidget(id, both(c, now)); }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (!Intent.ACTION_TIME_CHANGED.equals(i.getAction()) && !Intent.ACTION_TIMEZONE_CHANGED.equals(i.getAction())) return;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        onUpdate(c, m, m.getAppWidgetIds(new ComponentName(c, ClockWidgetProvider.class)));
    }

    /** One for the phone on its side and one for it upright: Android gives the least width with the most height for upright. */
    @NonNull
    private static RemoteViews both(Context c, Bundle o) {
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        int sideW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), sideH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        if (w <= 0 || h <= 0) return ClockFace.look(c, 250, 80);            // a home screen that does not say
        RemoteViews up = ClockFace.look(c, w, h);
        return sideW <= 0 || sideH <= 0 ? up : new RemoteViews(ClockFace.look(c, sideW, sideH), up);
    }
}
