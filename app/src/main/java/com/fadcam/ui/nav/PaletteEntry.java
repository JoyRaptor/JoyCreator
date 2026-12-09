package com.fadcam.ui.nav;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * One row the search palette can find (DR2-e): a room, an action, a Settings row or a thing in the
 * Library. Pure data; the words arrive already in the user's language and are folded once here so
 * every keystroke only compares.
 */
public final class PaletteEntry {

    /** Declaration order breaks ties: a room before an action before a setting before a file. */
    public enum Kind { ROOM, ACTION, SETTING, WORK }

    /** Stable across launches, for the palette's memory of what was picked ("room:room_studio"). */
    @NonNull public final String key;
    @NonNull public final Kind kind;
    @NonNull public final String title;
    /** The short caps line at the row's end: ROOM, the Settings section, the Library's tag. */
    @NonNull public final String detail;
    /** A materialicons ligature. */
    @NonNull public final String glyph;
    /** When the thing itself last changed (Library items), or 0. */
    public final long modifiedMs;
    @NonNull public final NavTarget target;

    final String fTitle, fNames, fDetail;
    final List<String> titleWords, nameWords, detailWords;
    /** The first letter of each title word ("jb" for Joy Brush). */
    final String initials;

    public PaletteEntry(@NonNull String key, @NonNull Kind kind, @NonNull String title, @NonNull String detail,
                        @NonNull String names, @NonNull String glyph, long modifiedMs, @NonNull NavTarget target) {
        this.key = key;
        this.kind = kind;
        this.title = title;
        this.detail = detail;
        this.glyph = glyph;
        this.modifiedMs = modifiedMs;
        this.target = target;
        fTitle = PaletteRank.fold(title);
        fNames = PaletteRank.fold(names);
        fDetail = PaletteRank.fold(detail);
        titleWords = PaletteRank.words(fTitle);
        nameWords = PaletteRank.words(fNames);
        detailWords = PaletteRank.words(fDetail);
        StringBuilder in = new StringBuilder();
        for (String w : titleWords) in.append(w.charAt(0));
        initials = in.toString();
    }

    @Override public String toString() { return key; }
}
