package com.fadcam.ui.library;

import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * DEBUG BUILDS ONLY in effect: what the debug RoomDoor asked the Library to show, for phone-queue scripts that can't
 * read the screen (uiautomator dumps fail while Joybot animates). RoomDoor sets it just before opening the Library:
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.RoomDoorActivity -e room library --ez all true -e q "name" --ez sheet true</pre>
 *
 * all: every kind, no shared filter (the chip the person left on is ignored); kind: one kind chip instead, by its
 * name ("documents", "projects"; LibraryKind's names, any case); q: the search; sheet: open the first
 * match's sheet. The Library then logs (tag LibraryDoor) what it shows, "shown N: name [pinned] | ...", and once the
 * sheet is up, each row's words and centre on screen, "row <words> at x,y", so a script can tap by coordinates.
 * Release builds never set it (RoomDoor exists only in debug), so nothing here runs for real users.
 */
public final class LibraryDoor {

    static final String TAG = "LibraryDoor";

    private static volatile boolean pending, all, sheet;
    private static volatile String query, kind;
    /** True while the sheet a door opened should log its rows. */
    static volatile boolean logRows;

    private LibraryDoor() {}

    /** From RoomDoor (debug), before it opens the Library. */
    public static void ask(boolean everyKind, @Nullable String q, boolean openSheet) {
        ask(everyKind, null, q, openSheet);
    }

    /** The same, choosing one kind chip ({@code kindName}, a LibraryKind name in any case) instead of every kind. */
    public static void ask(boolean everyKind, @Nullable String kindName, @Nullable String q, boolean openSheet) {
        kind = kindName;
        all = everyKind;
        query = q;
        sheet = openSheet;
        pending = true;
    }

    /** One request, taken once: null when the door asked nothing. */
    @Nullable
    static Request take() {
        if (!pending) return null;
        pending = false;
        Request r = new Request(all, query, sheet);
        if (kind != null) {
            for (LibraryKind k : LibraryKind.values()) if (k.name().equalsIgnoreCase(kind.trim())) r.kind = k;
        }
        return r;
    }

    static final class Request {
        final boolean all, sheet;
        @Nullable final String query;
        /** One kind chip to choose (applied after {@link #all}); null leaves the chips alone. */
        @Nullable LibraryKind kind;
        /** Set once the first complete load was logged (and the sheet opened). */
        boolean done;

        Request(boolean all, @Nullable String query, boolean sheet) {
            this.all = all;
            this.query = query;
            this.sheet = sheet;
        }
    }

    static void logShown(@NonNull List<LibraryItem> shown) {
        StringBuilder b = new StringBuilder("shown ").append(shown.size()).append(':');
        int n = 0;
        for (LibraryItem it : shown) {
            if (n++ == 20) { b.append(" ..."); break; }
            b.append(' ').append(it.name);
            if (it.pinned) b.append(" [pinned]");
            b.append(" |");
        }
        Log.i(TAG, b.toString());
    }

    /** Each row of a sheet's action list: its words and its centre on screen. */
    static void logRows(@NonNull ViewGroup actions) {
        for (int i = 0; i < actions.getChildCount(); i++) {
            View row = actions.getChildAt(i);
            if (row.getVisibility() != View.VISIBLE || !row.isClickable()) continue;
            String words = wordsOf(row);
            Rect r = new Rect();
            if (!row.getGlobalVisibleRect(r) || words.isEmpty()) continue;
            Log.i(TAG, "row " + words + " at " + r.centerX() + "," + r.centerY());
        }
    }

    private static String wordsOf(View v) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            String s = t == null ? "" : t.toString();
            return s.contains("_") || s.equals(s.toLowerCase(java.util.Locale.ROOT)) && !s.contains(" ") ? "" : s;   // skip icon ligatures
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String s = wordsOf(g.getChildAt(i));
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }
}
