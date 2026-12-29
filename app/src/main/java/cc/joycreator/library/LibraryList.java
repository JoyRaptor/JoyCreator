package cc.joycreator.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The list file in the person's web folder: one file name on a line, "= a nicer name" after it if they like, "#" for a
 * note. What "dir /b" or "ls" prints is already one. Lines that lead out of the folder or to another website are left out.
 */
public final class LibraryList {

    public static final int MOST_BYTES = 256 * 1024;
    public static final int MOST_ITEMS = 500;

    /** What a letter that isn't UTF-8 is read as. */
    private static final char NOT_READ = '\uFFFD';

    @NonNull public final List<LibraryItem> items;
    /** Lines that name nothing a card can use. */
    public final int leftOut;
    /** Names with letters that can't be read: "dir" writes those its own computer's way, and the file doesn't say which. */
    public final int unreadable;
    /** Good lines past the {@value #MOST_ITEMS} there is room for. */
    public final int tooMany;

    private LibraryList(@NonNull List<LibraryItem> items, int leftOut, int unreadable, int tooMany) {
        this.items = Collections.unmodifiableList(items);
        this.leftOut = leftOut;
        this.unreadable = unreadable;
        this.tooMany = tooMany;
    }

    @NonNull
    public static LibraryList read(@NonNull byte[] file, @NonNull String ownName) throws LibraryTrouble {
        String all = words(file);
        if (all.trim().startsWith("<")) throw new LibraryTrouble(LibraryTrouble.Kind.NO_LIST);   // the website's own "not found" page
        List<LibraryItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int leftOut = 0, unreadable = 0, tooMany = 0;
        for (String raw : all.split("[\\r\\n]+")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.indexOf(NOT_READ) >= 0) {
                unreadable++;
                continue;
            }
            String name = line, label = "";
            int is = line.indexOf(" = ");
            if (is < 0 && LibraryItem.Kind.of(line) == null) is = line.indexOf('=');
            if (is >= 0) {
                name = line.substring(0, is).trim();
                label = plain(line.substring(line.indexOf('=', is) + 1));
            }
            String path = inside(name);
            if (path != null && (path.equals(ownName) || seen.contains(path))) continue;
            LibraryItem.Kind kind = path == null ? null : LibraryItem.Kind.of(path);
            if (kind == null) {
                leftOut++;
                continue;
            }
            seen.add(path);
            if (items.size() == MOST_ITEMS) tooMany++;
            else items.add(new LibraryItem(kind, path, label.isEmpty() ? fromName(path) : label));
        }
        if (items.isEmpty()) throw new LibraryTrouble(unreadable > 0 ? LibraryTrouble.Kind.UNREADABLE_LIST : LibraryTrouble.Kind.EMPTY_LIST);
        return new LibraryList(items, leftOut, unreadable, tooMany);
    }

    /**
     * {@code name} as a path that stays in the folder, or null. A dot, slash or colon written in its code (or the code
     * of a code) is refused too: the app sends such a sign as it stands, but some websites read it twice.
     */
    @Nullable
    private static String inside(@NonNull String name) {
        String p = name.startsWith("./") ? name.substring(2) : name;
        if (p.isEmpty() || p.length() > 300 || p.indexOf(':') >= 0 || p.indexOf('\\') >= 0) return null;
        if (p.matches("(?i).*%(?:25)*(?:2e|2f|5c|3a|0[0-9a-f]).*")) return null;
        for (int i = 0; i < p.length(); i++) if (Character.isISOControl(p.charAt(i))) return null;
        for (String part : p.split("/", -1)) if (part.trim().isEmpty() || part.trim().equals(".") || part.trim().equals("..")) return null;
        return p;
    }

    @NonNull
    private static String fromName(@NonNull String path) {
        String n = path.substring(path.lastIndexOf('/') + 1);
        String words = plain(n.substring(0, n.lastIndexOf('.')).replace('_', ' ').replace('-', ' '));
        return words.isEmpty() ? n : words;
    }

    /** A name fit to show: one line, no hidden signs that turn the words round, not endless. */
    @NonNull
    private static String plain(@NonNull String s) {
        String t = s.replaceAll("[\\p{Cc}\\p{Cf}]", "").replaceAll("\\s+", " ").trim();
        return t.codePointCount(0, t.length()) <= 80 ? t : t.substring(0, t.offsetByCodePoints(0, 79)) + "…";
    }

    /** UTF-8, or the two-byte kind PowerShell and Notepad mark at the front. */
    @NonNull
    static String words(@NonNull byte[] b) {
        int a = b.length > 0 ? b[0] & 0xff : 0, c = b.length > 1 ? b[1] & 0xff : 0;
        if (a == 0xff && c == 0xfe) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        if (a == 0xfe && c == 0xff) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        String s = new String(b, StandardCharsets.UTF_8);
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
    }
}
