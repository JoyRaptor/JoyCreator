package cc.joycreator.rooms;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;

import com.fadcam.MainActivity;
import com.fadcam.R;

import java.util.List;

/** The chosen rooms on the home screen, as many as its size has room for. This name must stay: placed widgets are tied to it. */
public final class RoomsWidget extends AppWidgetProvider {
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    /** In dp: what one room needs across; its picture with the space around it; its name at the usual size of letters. */
    private static final float WIDE = 62, PICTURE = 54, NAME = 17;

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) m.updateAppWidget(id, both(c, m.getAppWidgetOptions(id)));
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle now) {
        m.updateAppWidget(id, both(c, now));
    }

    static void refresh(@NonNull Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;              // a phone without widgets
        for (int id : m.getAppWidgetIds(new ComponentName(c, RoomsWidget.class))) m.updateAppWidget(id, both(c, m.getAppWidgetOptions(id)));
    }

    /** One for the phone upright and one for it on its side (see ClockWidgetProvider). */
    private static RemoteViews both(Context c, Bundle o) {
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        int sideW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH), sideH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        if (w <= 0 || h <= 0) return look(c, 200, 80);
        RemoteViews up = look(c, w, h);
        return sideW <= 0 || sideH <= 0 ? up : new RemoteViews(look(c, sideW, sideH), up);
    }

    /** @param w how wide the place is, in dp; {@code h} how high */
    @NonNull public static RemoteViews look(@NonNull Context c, float w, float h) {
        RemoteViews all = new RemoteViews(c.getPackageName(), R.layout.widget_rooms);
        all.removeAllViews(R.id.rooms_widget);
        List<HomeRoom> rooms = RoomPicks.read(c);
        if (rooms.isEmpty()) {
            RemoteViews none = new RemoteViews(c.getPackageName(), R.layout.widget_rooms_none);
            none.setOnClickPendingIntent(R.id.rooms_widget_none, PendingIntent.getActivity(c, 100, new Intent(c, MainActivity.class)
                    .putExtra("open_shortcuts_widgets", true).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), FLAGS));
            all.addView(R.id.rooms_widget, none);
            return all;
        }
        float name = NAME * Math.max(1f, c.getResources().getConfiguration().fontScale);
        boolean named = h >= PICTURE + name;
        int across = Math.max(1, (int) (w / WIDE)), down = Math.max(1, (int) (h / (named ? PICTURE + name : PICTURE)));
        int n = Math.min(rooms.size(), across * down);
        // As even as they go: seven in a place four wide are four and three, never four, one and a hole.
        int lines = (n + across - 1) / across;
        across = (n + lines - 1) / lines;
        for (int i = 0; i < n; i += across) {
            RemoteViews line = new RemoteViews(c.getPackageName(), R.layout.widget_rooms_line);
            for (int k = i; k < i + across; k++) line.addView(R.id.rooms_widget_line, cell(c, k < n ? rooms.get(k) : null, named));
            all.addView(R.id.rooms_widget, line);
        }
        return all;
    }

    private static RemoteViews cell(Context c, HomeRoom r, boolean named) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_rooms_cell);
        if (r == null) {
            v.setViewVisibility(R.id.rooms_widget_cell, View.INVISIBLE);
            return v;
        }
        String name = c.getString(r.name);
        v.setImageViewResource(R.id.rooms_widget_icon, r.icon);
        v.setTextViewText(R.id.rooms_widget_name, name);
        v.setViewVisibility(R.id.rooms_widget_name, named ? View.VISIBLE : View.GONE);
        v.setContentDescription(R.id.rooms_widget_cell, name);
        v.setOnClickPendingIntent(R.id.rooms_widget_cell, PendingIntent.getActivity(c, r.ordinal(), r.door(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS));
        return v;
    }
}
