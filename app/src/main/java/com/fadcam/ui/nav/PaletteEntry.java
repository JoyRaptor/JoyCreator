package com.fadcam.ui.nav;

import androidx.annotation.NonNull;

import com.fadcam.ui.library.Find;

import java.util.ArrayList;
import java.util.List;

/**
 * One row the search palette can find (DR2-e): a room, an action, a Settings row or a thing in the
 * Library. Pure data; the words arrive already in the user's language and are folded once here so
 * every keystroke only compares.
 */
public final class PaletteEntry {

    /** Declaration order breaks ties: a room before an action before a setting before a file, a deleted one last. */
    public enum Kind { ROOM, ACTION, SETTING, WORK, TRASH }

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

    /** The words in its titles and spoken in it: found, though the row cannot show them all. */
    final List<Find.Words> inside = new ArrayList<>(2);
    /** Its {@link #modifiedMs} is a day the person did something, so "last week" can find it. */
    boolean dated;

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

    /** A thing the person made: found by when it changed, and by the words inside it. */
    @NonNull
    public PaletteEntry holding(boolean dated, @NonNull Find.Words... words) {
        this.dated = dated;
        for (Find.Words w : words) if (w != null) inside.add(w);
        return this;
    }

    @Override public String toString() { return key; }
}
