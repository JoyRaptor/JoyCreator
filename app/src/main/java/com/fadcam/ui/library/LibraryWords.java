package com.fadcam.ui.library;

import android.content.Context;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.fadcam.R;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** The phone's own words for searching: what it calls each kind and each day, and how it says why a thing was found. */
public final class LibraryWords {

    private LibraryWords() {}

    /** A filter that understands this phone's words. */
    @NonNull
    public static LibraryFilter filter(@NonNull Context c) {
        LibraryFilter f = new LibraryFilter();
        f.setKindWords(kinds(c));
        return f;
    }

    /** Set what is searched for, read against this moment. */
    public static void ask(@NonNull Context c, @NonNull LibraryFilter f, @Nullable String typed) {
        f.setQuery(typed, read(c, typed));
    }

    @NonNull
    public static Find.Query read(@NonNull Context c, @Nullable String typed) {
        return Find.read(typed, System.currentTimeMillis(), TimeZone.getDefault(), Locale.getDefault(), new String[]{
                c.getString(R.string.library_band_today), c.getString(R.string.library_band_yesterday),
                c.getString(R.string.library_band_week), c.getString(R.string.library_find_last_week),
                c.getString(R.string.library_band_month), c.getString(R.string.library_find_last_month),
                c.getString(R.string.library_find_this_year), c.getString(R.string.library_find_last_year)});
    }

    /** Each kind's chip, its card's tag, and the other words people use for it, folded and split. */
    @NonNull
    public static Map<LibraryKind, List<String>> kinds(@NonNull Context c) {
        Map<LibraryKind, List<String>> out = new EnumMap<>(LibraryKind.class);
        for (LibraryKind k : LibraryKind.values()) {
            if (k == LibraryKind.OTHER || k == LibraryKind.PROJECT_MEDIA) continue;
            int more = others(k);
            String all = c.getString(LibraryKindStyle.label(k)) + " " + (more == 0 ? "" : c.getString(more));
            List<String> words = new ArrayList<>();
            for (String w : Find.words(Find.fold(all))) if (w.length() > 1 && !w.equals("and")) words.add(w);
            out.put(k, words);
        }
        return out;
    }

    @StringRes
    private static int others(@NonNull LibraryKind k) {
        switch (k) {
            case PROJECTS:      return R.string.library_find_projects;
            case DRAWINGS:      return R.string.library_find_drawings;
            case SPRITE_SHEETS: return R.string.library_find_sprite_sheets;
            case AVATARS:       return R.string.library_find_avatars;
            case RECORDINGS:    return R.string.library_find_recordings;
            case PHOTOS:        return R.string.library_find_photos;
            case EXPORTS:       return R.string.library_find_exports;
            case CLIPS:         return R.string.library_find_clips;
            case IMAGES:        return R.string.library_find_images;
            case AUDIO:         return R.string.library_find_audio;
            case DOCUMENTS:     return R.string.library_find_documents;
            case SUPPLIES:      return R.string.library_find_supplies;
            default:            return 0;
        }
    }

    /** Why the search found it, in a few words, or null when what the card shows already says so. */
    @Nullable
    public static String why(@NonNull Context c, @NonNull LibraryFilter f, @NonNull LibraryItem it) {
        LibraryFilter.Why w = f.why(it);
        if (w == null) return null;
        switch (w.where) {
            case SPOKEN:     return c.getString(R.string.library_why_spoken, w.words);
            case WRITTEN:    return c.getString(R.string.library_why_written, w.words);
            case TAG:        return c.getString(R.string.library_why_tag, w.words);
            case OTHER_NAME: return c.getString(R.string.library_why_other_name, w.words);
            case FILE:       return w.words;
            default:         return DateUtils.formatDateTime(c, it.modified, DateUtils.FORMAT_SHOW_DATE
                    | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL);
        }
    }
}
