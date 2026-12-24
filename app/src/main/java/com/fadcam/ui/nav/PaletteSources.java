package com.fadcam.ui.nav;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.fadcam.R;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.library.LibraryKindStyle;
import com.fadcam.ui.library.LibraryWords;
import com.fadcam.ui.settingshub.SettingsLinks;
import com.fadcam.ui.trash.TrashEntry;
import com.fadcam.ui.trash.TrashLock;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * What the search palette can find (DR2-e), read from the places that already hold it: the lobby's
 * rooms, the Settings hub's rows ({@link SettingsLinks}), and the Library's own read for things you
 * made (handed in by the palette from {@code LibraryGlance}, never a second scan). Also the palette's
 * small memory of what was picked when, which is what "recency-ranked" ranks by.
 */
final class PaletteSources {

    private static final String PREFS = "nav_palette";
    private static final String KEY_PICKS = "picks";
    /** Remember this many picks; the oldest is forgotten first. */
    private static final int MEMORY = 60;

    private PaletteSources() {}

    /** Rooms, actions and settings: everything that does not need the Library's read. */
    @NonNull
    static List<PaletteEntry> fixed(@NonNull Context c) {
        List<PaletteEntry> out = new ArrayList<>();
        String roomTag = c.getString(R.string.nav_tag_room);
        room(out, c, roomTag, "room_studio",   R.string.lobby_room_studio,   R.string.nav_names_room_studio,   "ic_room_studio");
        room(out, c, roomTag, "room_capture",  R.string.lobby_room_capture,  R.string.nav_names_room_capture,  "ic_room_capture");
        room(out, c, roomTag, "room_joybrush", R.string.lobby_room_joybrush, R.string.nav_names_room_joybrush, "ic_room_joybrush");
        room(out, c, roomTag, "room_sprite_lab", R.string.lobby_room_sprites, R.string.nav_names_room_sprites, "ic_room_spritelab");
        room(out, c, roomTag, "room_avatar",   R.string.lobby_room_avatar,   R.string.nav_names_room_avatar,   "ic_room_avatar");
        room(out, c, roomTag, "room_viz_lab",  R.string.lobby_room_viz,      R.string.nav_names_room_viz,      "ic_room_vislab");
        room(out, c, roomTag, "room_textlab",  R.string.lobby_room_textlab,  R.string.nav_names_room_textlab,  "ic_room_textlab");

        String act = c.getString(R.string.nav_tag_action);
        action(out, c, act, "new_drawing",   R.string.nav_act_new_drawing,   R.string.nav_names_new_drawing,   "ic_make_paint",          NavTarget.make("room_joybrush"));
        action(out, c, act, "new_project",   R.string.nav_act_new_project,   R.string.nav_names_new_project,   "ic_make_video",     NavTarget.make("room_studio"));
        action(out, c, act, "record",        R.string.nav_act_record,        R.string.nav_names_record,        "fiber_manual_record", NavTarget.tab(0));
        action(out, c, act, "new_look",      R.string.nav_act_new_look,      R.string.nav_names_new_look,      "ic_room_vislab",     NavTarget.make("room_viz_lab"));
        action(out, c, act, "new_character", R.string.nav_act_new_character, R.string.nav_names_new_character, "ic_room_avatar",           NavTarget.make("room_avatar"));
        action(out, c, act, "new_words",     R.string.nav_act_new_words,     R.string.nav_names_new_words,     "ic_room_textlab",          NavTarget.make("room_textlab"));
        action(out, c, act, "library",       R.string.nav_act_library,       R.string.nav_names_library,       "ic_room_library",    NavTarget.library(""));
        action(out, c, act, "supplies",      R.string.nav_act_supplies,      R.string.nav_names_supplies,      "inventory_2",    NavTarget.library(LibraryKind.SUPPLIES.name()));
        action(out, c, act, "joybot",        R.string.nav_act_joybot,        R.string.nav_names_joybot,        "joybot_neutral",      NavTarget.joybot());
        action(out, c, act, "detect",        R.string.nav_act_detect,        R.string.nav_names_detect,        "travel_explore", NavTarget.tab(5));
        action(out, c, act, "remote",        R.string.nav_act_remote,        R.string.nav_names_remote,        "cast",           NavTarget.tab(2));
        action(out, c, act, "settings",      R.string.nav_act_settings,      R.string.nav_names_settings,      "tune",           NavTarget.settingsAt(""));

        for (SettingsLinks.Link l : SettingsLinks.rows(c)) {
            out.add(new PaletteEntry("set:" + l.key.name(), PaletteEntry.Kind.SETTING, l.title, l.section,
                    l.names + " " + l.summary, l.art != 0 ? c.getResources().getResourceEntryName(l.art) : l.glyph,
                    0L, NavTarget.setting(l.key.name())));
        }
        return out;
    }

    /** The Library's things you would look for by name (not the copies it keeps inside projects). */
    @NonNull
    static List<PaletteEntry> work(@NonNull Context c, @NonNull List<LibraryItem> items) {
        List<PaletteEntry> out = new ArrayList<>(items.size());
        Map<Integer, String> tags = new HashMap<>();
        Map<LibraryKind, List<String>> kinds = LibraryWords.kinds(c);
        // The app lock keeps recordings and photos from sight until it is opened; the Library's own search asks for it.
        boolean locked = TrashLock.locked(c);
        for (LibraryItem it : items) {
            if (it.kind == null || it.kind == LibraryKind.PROJECT_MEDIA || it.name == null || it.name.isEmpty()) continue;
            if (locked && (it.kind == LibraryKind.RECORDINGS || it.kind == LibraryKind.PHOTOS)) continue;
            int res = LibraryKindStyle.tag(it);
            String tag = tags.get(res);
            if (tag == null) { tag = c.getString(res); tags.put(res, tag); }
            out.add(new PaletteEntry("work:" + it.key, PaletteEntry.Kind.WORK, it.name, tag,
                    names(it, it.builtIn ? null : kinds.get(it.kind)), LibraryKindStyle.glyph(it.kind),
                    it.modified, NavTarget.work(it.key, it)).holding(!it.builtIn, it.written, it.spoken));
        }
        return out;
    }

    /** Everything else it answers to: its file, its other name, its project, its tags, the words for its kind. */
    @NonNull
    private static String names(@NonNull LibraryItem it, @Nullable List<String> kind) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{it.fileName, it.searchAlias, it.parentName}) if (s != null) b.append(s).append(' ');
        for (String s : it.tags) b.append(s).append(' ');
        if (kind != null) for (String s : kind) b.append(s).append(' ');
        return b.toString();
    }

    /** What is in Trash, by name and kind: found last, and it opens Trash at that card. */
    @NonNull
    static List<PaletteEntry> trash(@NonNull Context c, @NonNull List<TrashEntry> entries) {
        List<PaletteEntry> out = new ArrayList<>(entries.size());
        Map<LibraryKind, List<String>> kinds = LibraryWords.kinds(c);
        for (TrashEntry e : entries) {
            out.add(new PaletteEntry("trash:" + e.key, PaletteEntry.Kind.TRASH, e.look.name, c.getString(R.string.nav_tag_trash),
                    names(e.look, kinds.get(e.look.kind)), "delete", e.deletedAt, NavTarget.trash(e.key)));
        }
        return out;
    }

    private static void room(List<PaletteEntry> out, Context c, String tag, String key,
                             @StringRes int title, @StringRes int names, String glyph) {
        NavTarget t = NavTarget.room(key);
        if (!NavRouter.available(c, t)) return;
        out.add(new PaletteEntry("room:" + key, PaletteEntry.Kind.ROOM, c.getString(title), tag,
                c.getString(names), glyph, 0L, t));
    }

    private static void action(List<PaletteEntry> out, Context c, String tag, String id,
                               @StringRes int title, @StringRes int names, String glyph, NavTarget t) {
        if (!NavRouter.available(c, t)) return;
        out.add(new PaletteEntry("act:" + id, PaletteEntry.Kind.ACTION, c.getString(title), tag,
                c.getString(names), glyph, 0L, t));
    }

    // ── memory ──────────────────────────────────────────────────────────────

    /** When each row was last picked, by its key. Wall-clock milliseconds. */
    @NonNull
    static Map<String, Long> picks(@NonNull Context c) {
        Map<String, Long> out = new HashMap<>();
        try {
            JSONObject o = new JSONObject(prefs(c).getString(KEY_PICKS, "{}"));
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                out.put(k, o.optLong(k, 0L));
            }
        } catch (Exception ignored) {
            // A damaged memory only costs the ordering; the palette still finds everything.
        }
        return out;
    }

    static void remember(@NonNull Context c, @NonNull String key, long nowMs) {
        Map<String, Long> p = picks(c);
        p.put(key, nowMs);
        while (p.size() > MEMORY) {
            String oldest = null;
            long t = Long.MAX_VALUE;
            for (Map.Entry<String, Long> e : p.entrySet()) {
                if (e.getValue() < t) { t = e.getValue(); oldest = e.getKey(); }
            }
            p.remove(oldest);
        }
        prefs(c).edit().putString(KEY_PICKS, new JSONObject(p).toString()).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
