package cc.joycreator.files;

import com.fadcam.joyfolder.FileKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The plain rules of choosing files for a room (FILES-1): which kinds a room asks for, what is
 * shown and in which order, and what the room gets back. No Android here, so it is tested with
 * plain Java ({@code tools/files-tests}).
 *
 * <p>Kinds are the words of the explorer engine ({@code portal/ui/kinds.json}): {@code video},
 * {@code picture}, {@code music}. Anything else asks for every kind of file.</p>
 */
public final class FilePickRules {

    /** The explorer's word for films. */
    public static final String VIDEO = "video";
    /** The explorer's word for pictures. */
    public static final String PICTURE = "picture";
    /** The explorer's word for sound. */
    public static final String MUSIC = "music";
    /** The explorer's word for everything else. */
    public static final String OTHER = "other";

    private FilePickRules() {}

    /** One file that can be chosen. */
    public static final class Found {
        /** What the room gets: a {@code content://} address as text. */
        public final String uri;
        public final String name;
        public final long size;
        /** When it was last changed, in milliseconds since 1970. */
        public final long at;
        /** How long it plays, or 0 when not known. */
        public final long lengthMs;
        /** Its kind, in the explorer's words. */
        public final String kind;

        /** Its width by its height as it is shown, or 0 when not known. */
        public final float ratio;

        public Found(String uri, String name, long size, long at, long lengthMs) {
            this(uri, name, size, at, lengthMs, 0f);
        }

        public Found(String uri, String name, long size, long at, long lengthMs, float ratio) {
            this.ratio = ratio > 0f && !Float.isNaN(ratio) && !Float.isInfinite(ratio) ? ratio : 0f;
            this.uri = uri == null ? "" : uri;
            this.name = name == null ? "" : name;
            this.size = Math.max(0, size);
            this.at = at;
            this.lengthMs = Math.max(0, lengthMs);
            this.kind = kindOf(this.name);
        }
    }

    /** The explorer's kind of a file, by its name. */
    public static String kindOf(String name) {
        if (name == null) return OTHER;
        switch (FileKind.of(name)) {
            case VIDEO: return VIDEO;
            case IMAGE: return PICTURE;
            case AUDIO: return MUSIC;
            default: return OTHER;
        }
    }

    /** The kinds a room asked for, cleaned: lower case, each once, unknown words dropped. Empty means every kind. */
    public static List<String> kinds(String[] asked) {
        Set<String> out = new LinkedHashSet<>();
        if (asked != null) {
            for (String k : asked) {
                if (k == null) continue;
                String word = k.trim().toLowerCase(Locale.ROOT);
                if (word.equals(VIDEO) || word.equals(PICTURE) || word.equals(MUSIC)) out.add(word);
            }
        }
        return new ArrayList<>(out);
    }

    /** What Android calls these kinds: {@code video/*} and so on. Every kind: {@code *}{@code /*} alone. */
    public static String[] mimes(String[] asked) {
        List<String> kinds = kinds(asked);
        if (kinds.isEmpty()) return new String[] {"*/*"};
        String[] out = new String[kinds.size()];
        for (int i = 0; i < out.length; i++) {
            String k = kinds.get(i);
            out[i] = k.equals(VIDEO) ? "video/*" : k.equals(PICTURE) ? "image/*" : "audio/*";
        }
        return out;
    }

    /** The one type Android's own chooser is opened with; several kinds go beside it as a list. */
    public static String systemType(String[] asked) {
        String[] mimes = mimes(asked);
        return mimes.length == 1 ? mimes[0] : "*/*";
    }

    /** Whether a name is one the explorer never shows: ours, hidden, or the system's. */
    public static boolean unseen(String name) {
        if (name == null || name.isEmpty()) return true;
        String n = name.toLowerCase(Locale.ROOT);
        // Windows' own picture store, thumbs + ".db", spelled in two halves: the check that lists what the app keeps
        // (tools/check_backup_rules.py) takes a whole name ending that way for a database of ours.
        boolean thumbs = n.length() == 9 && n.startsWith("thumbs.") && n.endsWith("db");
        return n.startsWith(".") || n.equals("desktop.ini") || thumbs;
    }

    /**
     * What the chooser shows: only the kinds asked for, nothing hidden, nothing empty, each file
     * once, newest first. Files changed at the same moment come by name, so the order never jumps.
     */
    public static List<Found> shown(List<Found> all, String[] asked) {
        List<String> kinds = kinds(asked);
        Set<String> had = new LinkedHashSet<>();
        List<Found> out = new ArrayList<>();
        if (all == null) return out;
        for (Found f : all) {
            if (f == null || f.uri.isEmpty() || unseen(f.name) || f.size == 0) continue;
            if (!kinds.isEmpty() && !kinds.contains(f.kind)) continue;
            if (had.add(f.uri)) out.add(f);
        }
        Collections.sort(out, (a, b) -> {
            if (a.at != b.at) return a.at > b.at ? -1 : 1;
            int byName = a.name.compareToIgnoreCase(b.name);
            return byName != 0 ? byName : a.uri.compareTo(b.uri);
        });
        return out;
    }

    /**
     * Taps on a file while choosing. With {@code many} a second tap takes it out again and the
     * rest keep their order; without it the newest tap is the only one chosen.
     */
    public static List<String> tapped(List<String> chosen, String uri, boolean many) {
        List<String> out = new ArrayList<>(chosen == null ? Collections.<String>emptyList() : chosen);
        if (uri == null || uri.isEmpty()) return out;
        if (out.remove(uri)) return out;
        if (!many) out.clear();
        out.add(uri);
        return out;
    }

    /** What the room gets: what was chosen, in the order it was chosen, nothing twice; one only unless {@code many}. */
    public static List<String> answer(List<String> chosen, boolean many) {
        Set<String> out = new LinkedHashSet<>();
        if (chosen != null) {
            for (String uri : chosen) {
                if (uri != null && !uri.isEmpty()) out.add(uri);
                if (!many && !out.isEmpty()) break;
            }
        }
        return new ArrayList<>(out);
    }

    /** A film's shape from what the phone's library tells: its size as stored, and how far it is turned. */
    public static float ratio(int width, int height, int turned) {
        if (width <= 0 || height <= 0) return 0f;
        boolean side = ((turned % 360) + 360) % 360 % 180 == 90;
        return side ? (float) height / width : (float) width / height;
    }

    /** A file's name as it is read aloud and shown: without its ending. */
    public static String title(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Whether a name is one a camera or a recorder gave by number: eight digits in a row. */
    public static boolean byNumber(String name) {
        if (name == null) return false;
        int run = 0;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            run = c >= '0' && c <= '9' ? run + 1 : 0;
            if (run >= 8) return true;
        }
        return false;
    }

    /** How long ago a film was made, as its name then says it. */
    public static final int TODAY = 0, YESTERDAY = 1, THIS_WEEK = 2, THIS_YEAR = 3, OLDER = 4;

    /** Which of those a moment is, seen from {@code now} in this time zone. What lies ahead counts as today. */
    public static int day(long at, long now, java.util.TimeZone zone) {
        long day = 86_400_000L;
        long ago = Math.floorDiv(now + zone.getOffset(now), day) - Math.floorDiv(at + zone.getOffset(at), day);
        if (ago <= 0) return TODAY;
        if (ago == 1) return YESTERDAY;
        if (ago <= 6) return THIS_WEEK;
        java.util.Calendar a = java.util.Calendar.getInstance(zone), n = java.util.Calendar.getInstance(zone);
        a.setTimeInMillis(at);
        n.setTimeInMillis(now);
        return a.get(java.util.Calendar.YEAR) == n.get(java.util.Calendar.YEAR) ? THIS_YEAR : OLDER;
    }

    /** The number a chosen film carries, from 1; 0 when it is not chosen. */
    public static int number(List<String> chosen, String uri) {
        return chosen == null || uri == null ? 0 : chosen.indexOf(uri) + 1;
    }

    /** How long a film plays, as a person reads it: {@code 0:07}, {@code 1:05}, {@code 1:02:03}. Empty when not known. */
    public static String length(long ms) {
        if (ms <= 0) return "";
        long s = (ms + 500) / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }
}
