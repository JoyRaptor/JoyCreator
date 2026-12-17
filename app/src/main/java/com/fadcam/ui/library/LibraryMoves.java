package com.fadcam.ui.library;

import com.fadcam.joyfolder.FileKind;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * LIB-v5 (owner 12-17: "easily rename it and know where it is and move it"): which Library cards can be renamed or
 * moved as plain files of the Joy Creator folder, and where a file may move to. Pure, PC-tested.
 */
public final class LibraryMoves {

    /** The folder's own bookkeeping (Trash, index, half-written files); never a place to move to. */
    static final String HIDDEN = ".joycreator";
    /** A recording's saved state: its folder is the recording's own, not a place to move other files to. */
    static final String VOICE_JSON = "voice.json";

    private LibraryMoves() {}

    /**
     * A file of the folder that is only a file (a recording, an export, a picture, a sound, a document): renamed and
     * moved as itself. Projects, drawings, looks, characters, packs and fonts have their own homes and rules.
     */
    public static boolean isPlainFile(LibraryItem it) {
        if (it == null || it.folderPath == null || it.inPack || it.kind == LibraryKind.PROJECTS) return false;
        FileKind k = it.fileKind;
        return k == FileKind.VIDEO || k == FileKind.IMAGE || k == FileKind.AUDIO || k == FileKind.DOCUMENT;
    }

    /**
     * Every folder a file may move to: the top ("") and each folder that holds files, with the folders above them,
     * sorted, leaving out the hidden bookkeeping folder, packs and plugins ({@code sealed}) and recordings' own
     * folders. {@code paths} are the folder's file paths; the file's own folder stays in (the sheet marks it).
     */
    public static List<String> folderChoices(Collection<String> paths, Collection<String> sealed) {
        TreeSet<String> dirs = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        TreeSet<String> takes = new TreeSet<>();
        for (String p : paths) if (p != null && nameOf(p).equals(VOICE_JSON)) takes.add(parentOf(p));
        for (String p : paths) {
            if (p == null) continue;
            for (String d = parentOf(p); !d.isEmpty(); d = parentOf(d)) dirs.add(d);
        }
        List<String> out = new ArrayList<>();
        out.add("");
        for (String d : dirs) {
            if (d.equals(HIDDEN) || d.startsWith(HIDDEN + "/") || takes.contains(d) || inside(d, sealed)) continue;
            out.add(d);
        }
        return out;
    }

    /** What the person typed as a new name, cleaned: trimmed, no folder signs; null when nothing is left. */
    public static String cleanName(String typed) {
        if (typed == null) return null;
        String s = typed.replace('/', ' ').replace('\\', ' ').trim();
        while (s.startsWith(".")) s = s.substring(1).trim();   // a leading dot would hide it
        return s.isEmpty() ? null : s;
    }

    /** "Recordings/Voice" reads as "Recordings › Voice"; the top reads as {@code top}. */
    public static String readable(String dir, String top) {
        return dir == null || dir.isEmpty() ? top : dir.replace("/", " › ");
    }

    private static boolean inside(String d, Collection<String> sealed) {
        if (sealed == null) return false;
        String low = d.toLowerCase(Locale.ROOT);
        for (String s : sealed) {
            if (s == null || s.isEmpty()) continue;
            String l = s.toLowerCase(Locale.ROOT);
            if (low.equals(l) || low.startsWith(l + "/")) return true;
        }
        return false;
    }

    private static String nameOf(String p) { int i = p.lastIndexOf('/'); return i < 0 ? p : p.substring(i + 1); }

    private static String parentOf(String p) { int i = p.lastIndexOf('/'); return i < 0 ? "" : p.substring(0, i); }
}
