package cc.joycreator.portal;

import java.util.Set;

/** File names from other apps, made safe to save. */
final class PortalNames {

    private static final int LONGEST = 120;

    private PortalNames() { }

    /** A plain file name (never a path), not one already in {@code taken}; it is added to {@code taken}. */
    static String safe(String offered, Set<String> taken) {
        String name = offered == null ? "" : offered;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}:*?\"<>|]", "_").trim();
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "file";
        int dot = name.lastIndexOf('.');
        String end = dot > 0 && name.length() - dot <= 16 ? name.substring(dot) : "";
        String stem = name.substring(0, name.length() - end.length());
        if (stem.length() > LONGEST) stem = stem.substring(0, LONGEST);
        String out = stem + end;
        for (int n = 2; !taken.add(out.toLowerCase(java.util.Locale.ROOT)); n++) out = stem + " (" + n + ")" + end;
        return out;
    }
}
