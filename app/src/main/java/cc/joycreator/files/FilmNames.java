package cc.joycreator.files;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;

import com.fadcam.R;

import cc.joycreator.files.FilePickRules.Found;

import java.util.Date;
import java.util.TimeZone;

/**
 * The name a film is shown under in the chooser (FILES-1). Cameras and recorders name films by
 * number (VID_20261229_111800), and a wall of those says nothing: such a name is replaced by when
 * the film was made, written the phone's own way. Any other name stays, without its ending.
 */
final class FilmNames {

    private FilmNames() {}

    @NonNull static String shown(@NonNull Context c, @NonNull Found film) {
        String title = FilePickRules.title(film.name);
        if (film.at <= 0 || !FilePickRules.byNumber(title)) return title;
        switch (FilePickRules.day(film.at, System.currentTimeMillis(), TimeZone.getDefault())) {
            case FilePickRules.TODAY:
                return c.getString(R.string.file_pick_today, time(c, film.at));
            case FilePickRules.YESTERDAY:
                return c.getString(R.string.file_pick_yesterday, time(c, film.at));
            case FilePickRules.THIS_WEEK:
                return DateUtils.formatDateTime(c, film.at, DateUtils.FORMAT_SHOW_WEEKDAY);
            case FilePickRules.THIS_YEAR:
                return DateUtils.formatDateTime(c, film.at, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_NO_YEAR);
            default:
                return DateUtils.formatDateTime(c, film.at, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR);
        }
    }

    /** The time of day, by the phone's own clock setting (12 or 24 hours). */
    @NonNull private static String time(@NonNull Context c, long at) {
        return DateFormat.getTimeFormat(c).format(new Date(at));
    }
}
