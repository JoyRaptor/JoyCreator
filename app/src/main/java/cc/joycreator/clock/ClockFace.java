package cc.joycreator.clock;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.fadcam.MainActivity;
import com.fadcam.R;

/** The home-screen clock as the person set it, for a place of a given size: everything whole, whatever the day is called. */
public final class ClockFace {

    private static final float EDGE = 6f, GAP = 10f, SMALLEST = 8f;

    private ClockFace() { }

    /** @param w how wide the place is, in dp; {@code h} how high */
    @NonNull
    public static RemoteViews look(@NonNull Context c, float w, float h) {
        ClockChoices set = new ClockChoices(c);
        boolean h24 = set.is24HourFormat(), date = set.showDate(), islamic = set.showArabicDate(), days = date || islamic;
        float wide = w - 2 * EDGE, high = h - 2 * EDGE;
        String other = islamic ? IslamicDate.today(set.getArabicDateFormat()) : "", longest = date ? longest(set.getDateFormat()) : "";
        // Beside the time the days get what they need to be read, and the time what is left; too little left, and they stand under it.
        float need = 1.06f * Math.max(width(c, longest, 9.5f), width(c, other, 9.5f));
        float beside = days ? Math.min(wide * 0.6f, wide - GAP - need - (h24 ? 0 : 4)) : wide;
        boolean stack = days && (w < 190 && h >= 84 || beside < 60);
        if (stack) beside = wide;
        RemoteViews v = new RemoteViews(c.getPackageName(), stack ? R.layout.widget_clock_narrow : R.layout.widget_clock);

        float time = Math.max(20f, Math.min(112f, 56f * Math.min(w / 250f, h / 110f)));
        time = Math.max(time, Math.min(42f, 0.8f * high));
        // The time and its PM grow and shrink together.
        float needs = width(c, "00:00", time) + (h24 ? 0 : width(c, "MM", time / 4));
        time *= Math.min(1f, (h24 ? beside : beside - 4) / (1.04f * needs));
        int lines = (date ? 1 : 0) + (other.isEmpty() ? 0 : 1);
        float top = stack ? high * (lines == 2 ? 0.48f : 0.55f) : high;
        time = Math.min(time, top / 1.2f / text(c));
        live(v, R.id.clock_time, h24 ? "HH:mm" : "h:mm", time);
        if (h24) v.setViewVisibility(R.id.clock_ampm, View.GONE); else live(v, R.id.clock_ampm, "a", Math.max(8f, time / 4));

        float room = stack ? wide : wide - GAP - width(c, "00:00", time) - (h24 ? 0 : 4 + width(c, "MM", Math.max(8f, time / 4)));
        float line = ((stack ? high - top : high) - 2) / Math.max(1, lines) / (other.isEmpty() ? 1.29f : 1.42f) / text(c), least = SMALLEST / text(c);
        if (date) live(v, R.id.clock_date, set.getDateFormat(), Math.max(least, Math.min(line, fit(c, longest, 16f, room))));
        else v.setViewVisibility(R.id.clock_date, View.GONE);
        if (other.isEmpty()) v.setViewVisibility(R.id.clock_date_arabic, View.GONE);
        else {
            v.setTextViewText(R.id.clock_date_arabic, other);
            v.setTextViewTextSize(R.id.clock_date_arabic, TypedValue.COMPLEX_UNIT_SP, Math.max(least, Math.min(line, fit(c, other, 14f, room))));
            v.setViewVisibility(R.id.clock_date_arabic, View.VISIBLE);
        }

        v.setInt(R.id.clock_root, "setBackgroundResource", set.hasBlackBackground() ? R.drawable.widget_black_background : android.R.color.transparent);
        v.setViewVisibility(R.id.branding_logo, set.showBranding() ? View.VISIBLE : View.GONE);
        int mark = Math.round(Math.max(40f, Math.min(240f, 0.7f * h)) * c.getResources().getDisplayMetrics().density);
        v.setInt(R.id.branding_logo, "setMaxHeight", mark);
        v.setInt(R.id.branding_logo, "setMinimumHeight", mark);

        v.setOnClickPendingIntent(R.id.clock_root, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class).putExtra("open_shortcuts_widgets", true)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }

    /** It runs by itself, in the pattern the person chose whatever the phone's own 12 or 24 hours are. */
    private static void live(RemoteViews v, int id, String pattern, float sp) {
        v.setCharSequence(id, "setFormat12Hour", pattern);
        v.setCharSequence(id, "setFormat24Hour", pattern);
        v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp);
        v.setViewVisibility(id, View.VISIBLE);
    }

    /** The widest this date gets in the next year: a Friday must not choose a size that Wednesday does not fit. */
    @VisibleForTesting
    @NonNull
    public static String longest(@NonNull String pattern) {
        Paint p = new Paint();
        p.setTextSize(500);
        String most = "";
        float w = 0;
        for (long day = System.currentTimeMillis(), i = 0; i < 366; i += 1, day += DateUtils.DAY_IN_MILLIS) {
            String s = DateFormat.format(pattern, day).toString();
            float now = p.measureText(s);
            if (now > w) {
                w = now;
                most = s;
            }
        }
        return most;
    }

    /** {@code sp}, or as much less as it takes. */
    private static float fit(Context c, String words, float sp, float room) { return sp * Math.max(0.1f, Math.min(1f, room / (1.06f * width(c, words, sp)))); }

    /** In dp. Measured large: at the size of a date every letter's width is rounded to whole dots, and ten letters add up. */
    private static float width(Context c, String words, float sp) {
        Paint p = new Paint();
        p.setTextSize(500);
        return p.measureText(words) * sp * text(c) / 500;
    }

    /** The person's own text size. */
    private static float text(Context c) { return c.getResources().getConfiguration().fontScale; }
}
