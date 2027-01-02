package cc.joycreator.portal;

import java.util.Locale;

/**
 * What to write on the key of an open window: what is its own, not the program's name, which its icon says already.
 * No Android: tested on the PC.
 */
final class PortalWindowName {
    private static final String[] DASHES = {" - ", " – ", " — ", " | "};

    private PortalWindowName() { }

    /** `title` as Windows gives it, `program` its name. The program's name only when the title says no more than that. */
    static String of(String title, String program) {
        // Edge puts marks of no width in its name.
        String t = title.replaceAll("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]", "").replace('\u00A0', ' ');
        String name = program.trim();
        t = t.replaceFirst("^\\s*[●•*]\\s*", "");                               // not saved yet
        String cut = last(t, name);
        if (cut != null) {
            t = cut;
            if (low(name).contains("edge")) t = t.replaceFirst("\\s[-–—]\\s(Personal|Work|Profile \\d+|InPrivate|\\[InPrivate])$", "");
        }
        for (String dash : DASHES) {
            int at = t.indexOf(dash);
            if (at > 0 && same(t.substring(0, at), name)) t = t.substring(at + dash.length());
        }
        t = t.replaceFirst("(?i)\\s+and \\d+ more (tabs?|pages?)$", "").trim();
        t = file(t).trim();
        return t.isEmpty() || t.equalsIgnoreCase(name) ? name.isEmpty() ? title.trim() : name : t;
    }

    /** The title without the program's name at its end, or null when it does not end so. */
    private static String last(String t, String name) {
        int at = -1, length = 0;
        for (String dash : DASHES) {
            int i = t.lastIndexOf(dash);
            if (i > at) {
                at = i;
                length = dash.length();
            }
        }
        return at >= 0 && same(t.substring(at + length), name) ? t.substring(0, at) : null;
    }

    /** "Chrome" and "Google Chrome", "Blender 4.2" and "Blender": one program. */
    private static boolean same(String said, String name) {
        String a = low(said).replaceFirst("\\s+v?[\\d.]+$", ""), b = low(name);
        return !a.isEmpty() && !b.isEmpty() && (a.equals(b) || (" " + b + " ").contains(" " + a + " ")
                || (" " + a + " ").contains(" " + b + " "));
    }

    private static String low(String s) {
        return s.trim().toLowerCase(Locale.ROOT).replace("windows explorer", "file explorer");   // it calls itself the one, its windows the other
    }

    /** Of a whole path only its last piece. */
    private static String file(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[A-Za-z]:\\\\[^\\]|<>\"]*").matcher(t);
        if (!m.find()) return t;
        String path = m.group().trim().replaceFirst("\\\\+$", "");
        String piece = path.substring(path.lastIndexOf('\\') + 1);
        return piece.isEmpty() ? path : piece;
    }

    /** Where a name may be broken in two: after a space, dash, stroke or underscore, and before the dot of an ending. */
    static int[] breaks(String words) {
        int[] out = new int[words.length()];
        int n = 0;
        for (int i = 1; i < words.length() - 1; i++) {
            char before = words.charAt(i - 1);
            if (before == ' ' || words.charAt(i) == '.' || before == '-' || before == '_' || before == '/') out[n++] = i;
        }
        return java.util.Arrays.copyOf(out, n);
    }
}
