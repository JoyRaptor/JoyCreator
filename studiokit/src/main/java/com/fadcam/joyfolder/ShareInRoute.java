package com.fadcam.joyfolder;

import java.util.Locale;

/**
 * Which door a file shared into Joy Creator goes through, and where in the folder it lands (DR4-c).
 *
 * <p>Pictures, clips and sounds keep exactly the behaviour they always had (beside the open project, else
 * the Assets folder, else the top). A drawing is new work: it lands where Joy Brush keeps its own copies
 * (the top, by its readable name) so the Joy Brush Library lists it. A look (VisLab, TextLab, grade, caption,
 * waveform, LUT) is a supply: it lands in {@code Supplies/Looks/}, which the Library lists under Supplies.
 * A {@code .joypack} is not filed at all: it goes to the pack screen, which shows what it holds.</p>
 *
 * <p>Pure Java so the rules are tested on a plain JVM (tools/joyfolder-tests).</p>
 */
public final class ShareInRoute {

    private ShareInRoute() {}

    public enum Home {
        /** A picture, clip or sound: the old share-in, unchanged. */
        MEDIA,
        /** A {@code .joybrush} drawing. */
        DRAWING,
        /** A look file: {@code .vis.json}, {@code .text.json}, {@code .grade.json} and the other look endings. */
        LOOK,
        /** A colour set ({@code .palette.json}): filed where JoyBrush's colour wheel and the full picker read. */
        PALETTE,
        /** A plain document ({@code .md}, {@code .markdown}, {@code .txt}): new work at the top, like a drawing (DOC-1c). */
        DOCUMENT,
        /** A {@code .joypack}: the pack screen installs it. */
        PACK,
        /** A {@code .joy} package: one Studio project sent from another device (BAK-1); imported as a new project. */
        PROJECT,
        /** A kind of file Joy Creator keeps nowhere here (a PDF, a zip that is no pack, a random binary). */
        UNSUPPORTED
    }

    /** Which home a shared file has, from its display name and the type its sender declared (either may be null). */
    public static Home of(String displayName, String mime) {
        String name = displayName == null ? "" : displayName.trim();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".joypack") && lower.length() > ".joypack".length()) return Home.PACK;
        if (lower.endsWith(".joy") && lower.length() > ".joy".length()) return Home.PROJECT;
        FileKind kind = FileKind.of(name);
        if (kind == FileKind.DRAWING) return Home.DRAWING;
        if (kind == FileKind.LOOK) return Home.LOOK;
        if (kind == FileKind.PALETTE) return Home.PALETTE;
        if (DocText.isDoc(name)) return Home.DOCUMENT;
        // A brush file is imported from JoyBrush's Brushes screen, not filed (BIM-g): never "media", even with no type.
        if (isBrushFile(name)) return Home.UNSUPPORTED;
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        // A note app may share its text as a file with no ending: the declared type says it is a document.
        if (kind == FileKind.OTHER && DocText.isDocMime(m)) return Home.DOCUMENT;
        if (m.startsWith("image/") || m.startsWith("video/") || m.startsWith("audio/")) return Home.MEDIA;
        if (kind == FileKind.IMAGE || kind == FileKind.VIDEO || kind == FileKind.AUDIO) return Home.MEDIA;
        // Nothing declared and nothing in the name: the old share-in took it, so it still does.
        if (m.isEmpty() && kind == FileKind.OTHER) return Home.MEDIA;
        return Home.UNSUPPORTED;
    }

    /** The same, with the ending its first bytes call for ({@link ShareInCopy#endingOf}), or null when they say nothing. */
    public static Home of(String displayName, String mime, String byBytes) {
        Home h = of(displayName, mime);
        // No ending that says anything: what is in it does. A film called "1000004521", type "a file", was turned away.
        if (byBytes == null || (h != Home.UNSUPPORTED && h != Home.DOCUMENT) || !isUnnamedKind(displayName)) return h;
        return Home.MEDIA;
    }

    /** True when the name says nothing about the kind of file, so its first bytes are worth reading. */
    public static boolean isUnnamedKind(String displayName) {
        String name = displayName == null ? "" : displayName.trim();
        return FileKind.of(name) == FileKind.OTHER && !isBrushFile(name) && !DocText.isDoc(name);
    }

    /** Which placement rule files this home. Null for homes that are not filed (PACK, UNSUPPORTED). */
    public static Placement.What placementOf(Home h) {
        switch (h) {
            case MEDIA:   return Placement.What.SHARE_IN;
            case DRAWING: return Placement.What.NEW_WORK;
            case DOCUMENT: return Placement.What.NEW_WORK;
            case LOOK:    return Placement.What.SUPPLY;
            case PALETTE: return Placement.What.SUPPLY;
            default:      return null;
        }
    }

    /** The supply or work kind that rule needs ({@link Placement#dirFor}'s last choice), or null. */
    public static FileKind kindOf(Home h) {
        switch (h) {
            case DRAWING: return FileKind.DRAWING;
            case LOOK:    return FileKind.LOOK;
            case PALETTE: return FileKind.PALETTE;
            case DOCUMENT: return FileKind.DOCUMENT;
            default:      return null;
        }
    }

    /**
     * The folder a file of this home lands in, given the open work (media only) and the folder's roles. The name
     * is the readable share-in name ({@link ReadableNames#forShareIn}); a clash is told apart by the folder
     * ({@link JoyFolder#freeName}: "Dino 2.joybrush"). Null for homes that are not filed.
     */
    public static String dirFor(Home h, String workRel, FolderRoles roles) {
        Placement.What what = placementOf(h);
        return what == null ? null : Placement.dirFor(what, h == Home.MEDIA ? workRel : null, null, kindOf(h), roles).dir;
    }

    /** Above this many files at once the share screen asks before it copies them all. A day's photos are well under it. */
    static final int MANY = 500;
    /** How many saved files are named one by one; the rest are counted. */
    private static final int NAMED = 6;

    public static boolean askFirst(int files) { return files > MANY; }

    /** The names of what was saved, one a line: a few, then "and 194 more", so the buttons under them stay on the screen. */
    public static String named(java.util.List<String> lines) {
        if (lines.size() <= NAMED + 1) return String.join("\n", lines);
        return String.join("\n", lines.subList(0, NAMED)) + "\nand " + (lines.size() - NAMED) + " more";
    }

    /** The sentence for files that could not be saved, by name and with the first one's reason; the others came in all the same. */
    public static String notSavedWords(java.util.List<String> names, String why) {
        if (names.size() == 1) return "\u201C" + names.get(0) + "\u201D wasn't saved: " + why;
        String which = names.size() <= NAMED + 1 ? String.join(", ", names)
                : String.join(", ", names.subList(0, NAMED)) + " and " + (names.size() - NAMED) + " more";
        return names.size() + " weren't saved: " + which + ". Why: " + why;
    }

    /** The same for files that failed for reasons of their own: reason to names, in the order they came. */
    public static String notSavedWords(java.util.Map<String, java.util.List<String>> byReason) {
        if (byReason.size() == 1) {
            java.util.Map.Entry<String, java.util.List<String>> only = byReason.entrySet().iterator().next();
            return notSavedWords(only.getValue(), only.getKey());
        }
        int all = 0;
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, java.util.List<String>> e : byReason.entrySet()) {
            java.util.List<String> n = e.getValue();
            all += n.size();
            sb.append(". ").append(n.size() <= NAMED + 1 ? String.join(", ", n)
                    : String.join(", ", n.subList(0, NAMED)) + " and " + (n.size() - NAMED) + " more").append(": ").append(e.getKey());
        }
        return all + " weren't saved" + sb;
    }

    /** The endings of brush files JoyBrush imports: Photoshop, Procreate, Krita, MyPaint. */
    private static final String[] BRUSH_ENDINGS = {".abr", ".brush", ".brushset", ".kpp", ".bundle", ".myb"};

    /** True for a name that ends like a brush file JoyBrush can import. */
    public static boolean isBrushFile(String displayName) {
        if (displayName == null) return false;
        String lower = displayName.trim().toLowerCase(Locale.ROOT);
        for (String e : BRUSH_ENDINGS) if (lower.endsWith(e) && lower.length() > e.length()) return true;
        return false;
    }

    /** The sentence for files that were left alone; brush files get the way to bring them in (BIM-g). */
    public static String leftAloneWords(java.util.List<String> names) {
        boolean brush = false;
        for (String n : names) if (isBrushFile(n)) brush = true;
        String which = names.size() <= NAMED + 1 ? String.join(", ", names)
                : String.join(", ", names.subList(0, NAMED)) + " and " + (names.size() - NAMED) + " more";
        String words = "Joy Creator keeps pictures, clips, sounds, drawings, looks and documents (.md, .txt), so these were left alone: "
                + which;
        return brush ? words + ". Brush files come in from JoyBrush: open Brushes, then Import." : words;
    }
}
