package cc.joycreator.portal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What a key of the key bar sends, read from the notation of keybar-profiles.json. No Android: tested on the PC. */
final class PortalShortcut {

    enum Kind { KEYS, HOLD, DRAG, TEXT, OBS, LOCK, MEDIA }

    /** The order modifiers go down in, and stand in on the bar. */
    static final List<String> MODS = List.of("win", "ctrl", "alt", "shift");

    /** One key with the modifiers it wants. */
    static final class Chord {
        final List<String> mods;
        /** The engine's name for it. */
        final String key;

        Chord(List<String> mods, String key) {
            this.mods = mods;
            this.key = key;
        }
    }

    final Kind kind;
    /** KEYS: one after another. */
    final List<Chord> chords;
    /** HOLD and DRAG: modifiers. */
    final List<String> mods;
    /** DRAG: the button. TEXT: the words. OBS: the request. MEDIA: the key. */
    final String what;

    private PortalShortcut(Kind kind, List<Chord> chords, List<String> mods, String what) {
        this.kind = kind;
        this.chords = chords;
        this.mods = mods;
        this.what = what;
    }

    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    private static final Map<String, String> MEDIA = Map.of("MediaPlayPause", "play", "MediaPrev", "prev",
            "MediaNext", "next", "VolumeDown", "down", "VolumeUp", "up", "VolumeMute", "mute");

    static {
        String[] pairs = {"Esc", "escape", "Enter", "enter", "Tab", "tab", "Space", "space", "Backspace", "backspace",
                "Delete", "delete", "Insert", "insert", "Home", "home", "End", "end", "PageUp", "pageup", "PageDown",
                "pagedown", "Left", "left", "Right", "right", "Up", "up", "Down", "down", "PrintScreen", "printscreen",
                "NumDecimal", "decimal", "-", "minus", "=", "equals", "[", "leftbracket", "]", "rightbracket", "\\",
                "backslash", ";", "semicolon", "'", "quote", "`", "backquote", ",", "comma", ".", "period", "/", "slash"};
        for (int i = 0; i < pairs.length; i += 2) NAMES.put(pairs[i], pairs[i + 1]);
        for (int i = 1; i <= 12; i++) NAMES.put("F" + i, "f" + i);
        for (int i = 0; i <= 9; i++) NAMES.put("Num" + i, "numpad" + i);
    }

    /** The engine's name of a key as the profiles write it, or null when there is no such key. */
    static String key(String name) {
        if (name.length() == 1) {
            char c = Character.toLowerCase(name.charAt(0));
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') return String.valueOf(c);
        }
        return NAMES.get(name);
    }

    /** Every key one may choose for an own shortcut, as the profiles write them. */
    static List<String> choices() {
        List<String> out = new ArrayList<>();
        for (char c = 'A'; c <= 'Z'; c++) out.add(String.valueOf(c));
        for (char c = '0'; c <= '9'; c++) out.add(String.valueOf(c));
        out.addAll(NAMES.keySet());
        return out;
    }

    /** Null when it is not something the bar can send. */
    static PortalShortcut read(String send) {
        if (send == null || send.isEmpty()) return null;
        if (send.equals("lock")) return new PortalShortcut(Kind.LOCK, List.of(), List.of(), "");
        if (MEDIA.containsKey(send)) return new PortalShortcut(Kind.MEDIA, List.of(), List.of(), MEDIA.get(send));
        if (send.startsWith("text:")) return new PortalShortcut(Kind.TEXT, List.of(), List.of(), send.substring(5));
        if (send.startsWith("api:obs.")) return new PortalShortcut(Kind.OBS, List.of(), List.of(), send.substring(8));
        if (send.startsWith("hold:")) {
            List<String> mods = mods(send.substring(5).split("\\+"), -1);
            return mods == null || mods.isEmpty() ? null : new PortalShortcut(Kind.HOLD, List.of(), mods, "");
        }
        if (send.startsWith("drag:")) {
            String[] parts = send.substring(5).split("\\+");
            String button = parts[parts.length - 1].toLowerCase(java.util.Locale.ROOT);
            List<String> mods = mods(parts, parts.length - 1);
            if (mods == null || !List.of("left", "middle", "right").contains(button)) return null;
            return new PortalShortcut(Kind.DRAG, List.of(), mods, button);
        }
        List<Chord> chords = new ArrayList<>();
        for (String one : send.split(" ")) {
            String[] parts = one.split("\\+");
            if (parts.length == 0) return null;
            String key = key(parts[parts.length - 1]);
            List<String> mods = mods(parts, parts.length - 1);
            if (key == null || mods == null) return null;
            chords.add(new Chord(mods, key));
        }
        return new PortalShortcut(Kind.KEYS, chords, List.of(), "");
    }

    /** The first `n` parts as modifiers in the bar's order; null when one is none. */
    private static List<String> mods(String[] parts, int n) {
        List<String> found = new ArrayList<>();
        for (int i = 0; i < (n < 0 ? parts.length : n); i++) {
            String mod = parts[i].toLowerCase(java.util.Locale.ROOT);
            if (!MODS.contains(mod) || found.contains(mod)) return null;
            found.add(mod);
        }
        Collections.sort(found, (a, b) -> MODS.indexOf(a) - MODS.indexOf(b));
        return found;
    }
}
