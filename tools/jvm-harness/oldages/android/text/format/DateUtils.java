package android.text.format;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Stands in for Android's: "7 Jun 2016", with the hour, the year and the short month only when they are asked for. */
public class DateUtils {
    public static final int FORMAT_SHOW_TIME = 1, FORMAT_SHOW_YEAR = 4, FORMAT_SHOW_DATE = 16, FORMAT_ABBREV_MONTH = 65536;

    public static String formatDateTime(Context c, long when, int flags) {
        String p = ((flags & FORMAT_SHOW_DATE) != 0 ? "d " + ((flags & FORMAT_ABBREV_MONTH) != 0 ? "MMM" : "MMMM") : "")
                + ((flags & FORMAT_SHOW_YEAR) != 0 ? " yyyy" : "") + ((flags & FORMAT_SHOW_TIME) != 0 ? ", HH:mm" : "");
        SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(when));
    }
}
