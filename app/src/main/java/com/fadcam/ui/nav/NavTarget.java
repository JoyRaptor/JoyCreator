package com.fadcam.ui.nav;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where a search palette row or a floor-fan child goes (DR2-e). Pure data, no Android, so the
 * palette's ranking and the fan's children are host-tested; {@link NavRouter} does the going.
 */
public final class NavTarget {

    public enum Type {
        /** Enter a lobby room as its marquee word does; {@link #arg} is the room's launch key ("room_studio"). */
        ROOM,
        /** Start something new in a room, as the hero's New does; {@link #arg} is the room's key. */
        NEW,
        /** A main-screen tab ({@link #arg} is its position: 0 Capture, 2 Remote, 5 Detect). */
        TAB,
        /** Open one Settings row exactly as the hub's row opens it; {@link #arg} is its SettingsKey name. */
        SETTING,
        /** The Settings hub scrolled to the section of {@link #arg} (a SettingsKey name), or its top when empty. */
        SETTINGS_AT,
        /** The Library on one kind's chip ({@link #arg} a LibraryKind name), or on All when empty. */
        LIBRARY,
        /** The Library searched for {@link #arg}; empty: with its search open. */
        LIBRARY_SEARCH,
        /** Trash, brought to one thing in it; {@link #arg} is its key. */
        TRASH,
        /** One thing the Library holds; {@link #payload} is its LibraryItem. */
        WORK,
        /** Joybot's chat. */
        JOYBOT
    }

    @NonNull public final Type type;
    @NonNull public final String arg;
    @Nullable public final Object payload;

    private NavTarget(@NonNull Type type, @NonNull String arg, @Nullable Object payload) {
        this.type = type;
        this.arg = arg;
        this.payload = payload;
    }

    @NonNull public static NavTarget room(@NonNull String key) { return new NavTarget(Type.ROOM, key, null); }
    @NonNull public static NavTarget make(@NonNull String key) { return new NavTarget(Type.NEW, key, null); }
    @NonNull public static NavTarget tab(int position) { return new NavTarget(Type.TAB, Integer.toString(position), null); }
    @NonNull public static NavTarget setting(@NonNull String key) { return new NavTarget(Type.SETTING, key, null); }
    @NonNull public static NavTarget settingsAt(@NonNull String key) { return new NavTarget(Type.SETTINGS_AT, key, null); }
    @NonNull public static NavTarget library(@NonNull String kind) { return new NavTarget(Type.LIBRARY, kind, null); }
    @NonNull public static NavTarget librarySearch(@NonNull String query) { return new NavTarget(Type.LIBRARY_SEARCH, query, null); }
    @NonNull public static NavTarget trash(@NonNull String key) { return new NavTarget(Type.TRASH, key, null); }
    @NonNull public static NavTarget work(@NonNull String key, @NonNull Object item) { return new NavTarget(Type.WORK, key, item); }
    @NonNull public static NavTarget joybot() { return new NavTarget(Type.JOYBOT, "", null); }

    /** The main-screen tab position of a {@link Type#TAB} target, or -1. */
    public int tab() {
        if (type != Type.TAB) return -1;
        try { return Integer.parseInt(arg); } catch (NumberFormatException e) { return -1; }
    }

    @Override public String toString() { return type + ":" + arg; }
}
