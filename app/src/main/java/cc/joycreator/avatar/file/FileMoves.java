package cc.joycreator.avatar.file;

import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A character's or a scene's file following its name, and the list of what was renamed to what, for those who still know the old path
 * (a Studio project, the lobby's door, a classic character's copy). Plain Java; {@link RenamedFiles} keeps the list on the phone.
 */
public final class FileMoves {
    /** The oldest renames are forgotten past this many. */
    static final int KEEP = 400;

    private FileMoves() {
    }

    /**
     * Renames the file at {@code rel} to match {@code name}. The file stays as it is when it already has that name, or that name and a
     * number because another file has the plain one. Returns where it is now ({@code rel} itself when it could not be renamed).
     */
    public static String rename(JoyFolder jf, String rel, String name, FileKind kind) throws IOException {
        if (name == null || name.trim().isEmpty()) return rel;
        String want = ReadableNames.sanitize(name), base = FileKind.baseOf(Placement.nameOf(rel)), ending = kind.ending();
        if (want.equals(base)) return rel;
        if (Pattern.matches(Pattern.quote(want) + " \\d+", base) && jf.fs.stat(Placement.join(Placement.parentOf(rel), want + ending)) != null) return rel;
        // renameFile keeps what comes after the last dot (.json), so the first half of our ending goes with the name
        String to = jf.renameFile(rel, want + ending.substring(0, ending.lastIndexOf('.')));
        return to == null ? rel : to;
    }

    /** The list with one more rename in it: everything that led to {@code from} leads to {@code to} now, and {@code to} is a real place. */
    public static Map<String, String> with(Map<String, String> moves, String from, String to) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : moves.entrySet()) if (!e.getKey().equals(from) && !e.getKey().equals(to)) out.put(e.getKey(), e.getValue().equals(from) ? to : e.getValue());
        if (!from.equals(to)) out.put(from, to);
        while (out.size() > KEEP) out.remove(out.keySet().iterator().next());
        return out;
    }
}
