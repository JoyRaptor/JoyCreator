package com.fadcam.ui.library;

import android.content.Context;
import android.text.format.DateUtils;
import android.text.format.Formatter;

import androidx.annotation.NonNull;

import com.fadcam.R;

import cc.joycreator.clock.Ago;

import java.util.Calendar;

/**
 * The words and numbers under a card. Same voice as the lobby's recents ("RECORDING · 2h ago"), so a
 * thing reads the same on the front door and in the Library.
 */
public final class LibraryFormat {

    private LibraryFormat() {}

    /** "just now", "12m ago", "3h ago", "5d ago", "2mo ago"; beyond a year the day it was, "15 Jun 2016" ({@link Ago}). */
    @NonNull
    public static String ago(@NonNull Context c, long when) {
        return Ago.say(when, System.currentTimeMillis(), c::getString, t -> day(c, t), R.string.library_ago_now,
                R.string.library_ago_minutes, R.string.library_ago_hours, R.string.library_ago_days, R.string.library_ago_months);
    }

    /** The day alone, "13 Oct 2026", written as {@link #date} writes it: a card's one line has no room for the hour. */
    @NonNull
    public static String day(@NonNull Context c, long when) {
        if (when <= 0) return c.getString(R.string.project_meta_unknown_date);   // these words are in the app's other languages too
        return DateUtils.formatDateTime(c, when, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH);
    }

    /** "24 MB", or "" when the size is not known. */
    @NonNull
    public static String size(@NonNull Context c, long bytes) {
        return bytes < 0 ? "" : Formatter.formatShortFileSize(c, bytes);
    }

    /** A full date for the item sheet: "13 Oct 2026, 14:32" in the phone's own style; for no date the card's words, not a day in 1970. */
    @NonNull
    static String date(@NonNull Context c, long when) {
        if (when <= 0) return c.getString(R.string.project_meta_unknown_date);
        return DateUtils.formatDateTime(c, when, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME
                | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH);
    }

    /**
     * The card's second line. A sheet or a character says which project it lives in, since that is
     * what tells two "Walk cycle"s apart; everything else says how long ago. A project also says
     * its running time, and in the roomier list its layers too, in the lobby's order:
     * {@code PROJECT · 6 layers · 0:47 · 2h ago}.
     */
    @NonNull
    static String meta(@NonNull Context c, @NonNull LibraryItem it, boolean roomy) {
        String tag = c.getString(LibraryKindStyle.tag(it));
        String second;
        if (it.trouble != null) {
            second = c.getString(it.trouble == LibraryItem.Trouble.COPY ? R.string.library_trouble_copy_short
                    : R.string.library_trouble_unreadable_short);
        } else if (it.why != null) {
            return c.getString(R.string.library_meta, tag, it.why);   // a search found it by something its name does not say
        } else if (it.needsRestore) {
            second = c.getString(R.string.library_folder_only);
        } else if (it.parentName != null && !it.parentName.isEmpty()) {
            second = c.getString(R.string.library_in_project, it.parentName);
        } else if (it.avatarDir != null) {
            second = c.getString(R.string.library_avatar_library);
        } else {
            second = ago(c, it.modified);
        }
        if (it.durationMs > 0) {
            second = c.getString(R.string.library_meta, LibraryClock.of(it.durationMs), second);
        }
        if (roomy && it.layers > 0) {
            second = c.getString(R.string.library_meta,
                    c.getResources().getQuantityString(R.plurals.projects_layers, it.layers, it.layers), second);
        }
        return c.getString(R.string.library_meta, tag, second);
    }

    /** What a screen reader says for a card: name, kind, age, and whether it was shared in. */
    @NonNull
    static String describe(@NonNull Context c, @NonNull LibraryItem it) {
        String s = c.getString(R.string.library_a11y_card, it.name,
                c.getString(LibraryKindStyle.label(it.kind)), ago(c, it.modified));
        if (it.trouble != null) s += " " + LibraryOpener.troubleWords(c, it);
        if (it.why != null) s = c.getString(R.string.library_meta, s, it.why);
        return it.sharedIn ? s + " " + c.getString(R.string.library_a11y_shared) : s;
    }

    /** Local midnight today, for the date bands. */
    static long startOfToday() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    @NonNull
    static String bandLabel(@NonNull Context c, @NonNull LibrarySections.Band b) {
        switch (b) {
            case TODAY:      return c.getString(R.string.library_band_today);
            case YESTERDAY:  return c.getString(R.string.library_band_yesterday);
            case THIS_WEEK:  return c.getString(R.string.library_band_week);
            case THIS_MONTH: return c.getString(R.string.library_band_month);
            default:         return c.getString(R.string.library_band_earlier);
        }
    }
}
