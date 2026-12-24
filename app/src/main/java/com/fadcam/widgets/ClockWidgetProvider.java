package com.fadcam.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import com.fadcam.MainActivity;
import com.fadcam.R;


import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.TextPaint;
import androidx.core.content.res.ResourcesCompat;

/**
 * Dark-themed clock App Widget. The time and the date are TextClocks, which the home screen itself keeps right to the
 * minute. They used to be pictures redrawn by a loose once-a-minute alarm, and Android holds such alarms back (or drops
 * them when the app is stopped), so the widget could stand still at an old time (12-22). A widget cannot use the app's own
 * font in live text, so these are in the phone's font.
 */
public class ClockWidgetProvider extends AppWidgetProvider {

    private static final String ACTION_UPDATE_CLOCK = "com.fadcam.widgets.ACTION_UPDATE_CLOCK";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            updateClock(context, appWidgetManager, id);
        }
        cancelMinuteUpdates(context);   // the alarm an older version left running
    }

    @Override
    public void onDisabled(Context context) {
        cancelMinuteUpdates(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId, android.os.Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        // Update widget when size changes
        updateClock(context, appWidgetManager, appWidgetId);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (Intent.ACTION_TIME_CHANGED.equals(intent.getAction()) ||
                Intent.ACTION_TIME_TICK.equals(intent.getAction()) ||
                Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()) ||
                ACTION_UPDATE_CLOCK.equals(intent.getAction())) {
            AppWidgetManager mgr = AppWidgetManager.getInstance(context);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(context, ClockWidgetProvider.class));
            for (int id : ids) {
                updateClock(context, mgr, id);
            }
        }
    }

    private void updateClock(Context context, AppWidgetManager manager, int appWidgetId) {
        manager.updateAppWidget(appWidgetId, look(context, getWidgetSize(context, manager, appWidgetId), widthNowDp(manager, appWidgetId)));
    }

    /** The widget as the person set it, for a place of {@code widgetSize} dp that is {@code wideNow} dp wide with the phone upright. */
    public static RemoteViews look(Context context, android.util.Size widgetSize, float wideNow) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_clock);
        WidgetPreferences prefs = new WidgetPreferences(context);

    float scaleFactor = calculateScaleFactor(widgetSize);

    // Compute dynamic text sizes (in sp)
    float timeSizeSp = Math.max(42f, 56f * scaleFactor);
    float ampmSizeSp = Math.max(12f, 14f * scaleFactor);

    final float baseWidth = 250f;
    float widthScale = widgetSize != null ? (float) widgetSize.getWidth() / baseWidth : 1f;
    float dateScale = Math.max(0.85f, Math.min(1.0f, widthScale));
    float dateSizeSp = Math.max(13f, Math.min(18f, 16f * dateScale));
    float arabicDateSizeSp = Math.max(11f, Math.min(16f, 14f * dateScale));

            // Set background color only
            if (prefs.hasBlackBackground()) {
                views.setInt(R.id.clock_root, "setBackgroundResource", R.drawable.widget_black_background);
            } else {
                views.setInt(R.id.clock_root, "setBackgroundResource", android.R.color.transparent);
            }

            // Branding overlay visibility via dedicated ImageView
            views.setViewVisibility(R.id.branding_logo, prefs.showBranding() ? android.view.View.VISIBLE : android.view.View.GONE);

        // Dynamic branding flag sizing: keep it a small band, not full height
        if (prefs.showBranding()) {
            float widgetHeightDp = widgetSize != null ? widgetSize.getHeight() : 110f;
            // Even stronger scaling and larger default band
            float desiredDp = widgetHeightDp * 0.70f; // 70% of height
            float clampedDp = Math.max(72f, Math.min(240f, desiredDp));
            int px = dpToPx(context, clampedDp);
            views.setInt(R.id.branding_logo, "setMaxHeight", px);
            views.setInt(R.id.branding_logo, "setMinimumHeight", px);

            // Slight upward nudge to avoid overlapping the time line visually
            // Note: setTranslationY is not available via RemoteViews, but we can use setY relative adjustment with current position
            // Instead, rely on layout translation set in XML; keep here in case future API allows
        }

        // Prepare colors
        int arabicColor = Color.parseColor("#C0C0C0");

        int widgetWidthPx = dpToPx(context, widgetSize != null ? widgetSize.getWidth() : 250);
        // Reserve around 55% of width for date section; keep some gap
        int dateMaxWidth = (int) (widgetWidthPx * 0.55f);

        // Ubuntu regular typeface from res/font
        android.graphics.Typeface ubuntu = ResourcesCompat.getFont(context, R.font.ubuntu_regular);

        // Format time based on preference (default: 12-hour)
        boolean h24 = prefs.is24HourFormat();
        showLive(views, R.id.clock_time, h24 ? "HH:mm" : "h:mm", timeSizeSp);
        if (h24) views.setViewVisibility(R.id.clock_ampm, android.view.View.GONE);
        else showLive(views, R.id.clock_ampm, "a", ampmSizeSp);

        // Show/hide date based on preference
        if (prefs.showDate()) {
            float room = wideNow - 12 - 12   // the edges, and the gaps around the time
                    - widthDp(context, "00:00", timeSizeSp) - (h24 ? 0 : 4 + widthDp(context, "PM", ampmSizeSp));
            String today = android.text.format.DateFormat.format(prefs.getDateFormat(), System.currentTimeMillis()).toString();
            // as wide as it can be and still whole; under 9 it goes on two lines instead
            float fits = dateSizeSp * Math.min(1f, room / Math.max(1f, widthDp(context, today, dateSizeSp) * 1.06f));
            showLive(views, R.id.clock_date, prefs.getDateFormat(), Math.max(9f, fits));
        } else {
            views.setViewVisibility(R.id.clock_date, android.view.View.GONE);
        }
        
        // Arabic date (independent of regular date setting)
        if (prefs.showArabicDate()) {
            String arabicDateFormat = prefs.getArabicDateFormat();
            String arabicDate = ArabicDateUtils.getArabicDate(arabicDateFormat);
            Bitmap arabicBmp = renderTextBitmap(context, arabicDate, arabicDateSizeSp, arabicColor, true, true, dateMaxWidth, ubuntu);
            views.setImageViewBitmap(R.id.clock_date_arabic, arabicBmp);
            views.setViewVisibility(R.id.clock_date_arabic, android.view.View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.clock_date_arabic, android.view.View.GONE);
        }
        
        // Show date_container if either regular date OR Arabic date is enabled
        if (prefs.showDate() || prefs.showArabicDate()) {
            views.setViewVisibility(R.id.date_container, android.view.View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.date_container, android.view.View.GONE);
        }

        // Click to open the app at Shortcuts & Widgets screen
        Intent launch = new Intent(context, com.fadcam.MainActivity.class);
        launch.putExtra("open_shortcuts_widgets", true);
        launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.clock_root, pi);

        return views;
    }

    /** How wide the widget is with the phone upright, which is the narrower way (Android gives that as the least width). */
    private static float widthNowDp(AppWidgetManager manager, int id) {
        android.os.Bundle o = manager.getAppWidgetOptions(id);
        int w = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        return w > 0 ? w : 200f;
    }

    /** The width of {@code text} in the phone's font, with the person's text size setting. */
    private static float widthDp(Context context, String text, float sizeSp) {
        Paint p = new Paint();
        p.setTextSize(sizeSp * context.getResources().getConfiguration().fontScale);
        return p.measureText(text);
    }

    /** A line of live text: {@code pattern} is the person's choice, whatever the phone's own 12 or 24 hour setting is. */
    private static void showLive(RemoteViews views, int id, String pattern, float sizeSp) {
        views.setCharSequence(id, "setFormat12Hour", pattern);
        views.setCharSequence(id, "setFormat24Hour", pattern);
        views.setTextViewTextSize(id, android.util.TypedValue.COMPLEX_UNIT_SP, sizeSp);
        views.setViewVisibility(id, android.view.View.VISIBLE);
    }

    private static int dpToPx(Context context, float dp) {
        final float density = context.getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    private void cancelMinuteUpdates(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(context, ClockWidgetProvider.class).setAction(ACTION_UPDATE_CLOCK);
        PendingIntent pi = PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    private android.util.Size getWidgetSize(Context context, AppWidgetManager manager, int appWidgetId) {
        android.os.Bundle options = manager.getAppWidgetOptions(appWidgetId);
        if (options == null) {
            // Return default size if options not available
            return new android.util.Size(250, 110);
        }
        
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
        int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250);
        int maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110);
        
        // Use max dimensions for better scaling
        return new android.util.Size(maxWidth, maxHeight);
    }

    private static float calculateScaleFactor(android.util.Size widgetSize) {
        // Base size is approximately a 4x1 widget (250x110 dp)
        int baseWidth = 250;
        int baseHeight = 110;
        
        float widthScale = (float) widgetSize.getWidth() / baseWidth;
        float heightScale = (float) widgetSize.getHeight() / baseHeight;
        
        // Use the smaller scale to ensure content fits
        float scale = Math.min(widthScale, heightScale);
        
        // Clamp scale between 0.7 and 2.0 for reasonable sizing
        return Math.max(0.7f, Math.min(2.0f, scale));
    }

    private static Bitmap renderTextBitmap(Context context, String text, float textSizeSp, int color,
                                    boolean addShadow, boolean rtl, int maxWidthPx,
                                    android.graphics.Typeface typeface) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setColor(color);
        paint.setTextSize(textSizeSp * context.getResources().getDisplayMetrics().scaledDensity);
        if (typeface != null) paint.setTypeface(typeface);

        if (addShadow) {
            paint.setShadowLayer(1.5f, 1f, 1f, Color.BLACK);
        }

        // Measure text
        Rect bounds = new Rect();
        paint.getTextBounds(text, 0, text.length(), bounds);
        float textWidth = paint.measureText(text);
        float textHeight = bounds.height();

        int bmpWidth = (int) Math.ceil(textWidth);
        int bmpHeight = (int) Math.ceil(textHeight * 1.3f);

        if (maxWidthPx > 0 && bmpWidth > maxWidthPx) {
            // Simple ellipsizing to fit max width
            String ellipsized = android.text.TextUtils.ellipsize(text, paint, maxWidthPx, android.text.TextUtils.TruncateAt.END).toString();
            text = ellipsized;
            paint.getTextBounds(text, 0, text.length(), bounds);
            textWidth = paint.measureText(text);
            bmpWidth = (int) Math.ceil(textWidth);
            bmpHeight = (int) Math.ceil(bounds.height() * 1.3f);
        }

        if (bmpWidth <= 0) bmpWidth = 1;
        if (bmpHeight <= 0) bmpHeight = (int) Math.ceil(textSizeSp);

        Bitmap bmp = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.TRANSPARENT);

        Paint.FontMetrics fm = paint.getFontMetrics();
        float x = 0f;
        if (rtl) {
            x = bmpWidth; // drawText with align RIGHT for RTL
            paint.setTextAlign(Paint.Align.RIGHT);
        }
        float y = bmpHeight - (bmpHeight - (bounds.bottom - bounds.top)) / 2f - bounds.bottom;
        canvas.drawText(text, x, y, paint);
        return bmp;
    }
}
