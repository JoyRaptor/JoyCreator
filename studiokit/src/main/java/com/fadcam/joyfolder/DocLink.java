package com.fadcam.joyfolder;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DOC-1v: where a link in a document leads. {@code [[note]]}, {@code [[Folder/note#Heading]]}, {@code [[#Heading]]},
 * {@code [words](note.md)} and web addresses. A note is found the way Obsidian finds it: beside the document it is named
 * in, then from the folder's top, then by its name anywhere inside; capital letters do not matter. Pure Java.
 */
public final class DocLink {

    public enum Kind { NOTE, HEADING, WEB, NOWHERE }

    public final Kind kind;
    /** NOTE: the note as written, without its heading. WEB: the address. */
    public final String target;
    /** The heading to go to, or null. */
    public final String heading;

    private DocLink(Kind kind, String target, String heading) {
        this.kind = kind;
        this.target = target;
        this.heading = heading;
    }

    public static DocLink of(String link) {
        String s = link == null ? "" : link.trim();
        if (s.startsWith("<") && s.endsWith(">")) s = s.substring(1, s.length() - 1).trim();
        if (s.matches("(?i)^(https?://|mailto:).+")) return new DocLink(Kind.WEB, s, null);
        if (s.matches("(?i)^www\\.\\S+")) return new DocLink(Kind.WEB, "https://" + s, null);
        if (s.isEmpty() || s.matches("(?i)^[a-z][a-z0-9+.-]+:.*")) return new DocLink(Kind.NOWHERE, s, null);   // file:, content:, javascript:
        s = unescaped(s);
        int hash = s.indexOf('#');
        String name = (hash < 0 ? s : s.substring(0, hash)).trim(), head = hash < 0 ? "" : s.substring(hash + 1);
        head = head.substring(head.lastIndexOf('#') + 1).trim();                    // [[note#Part#Section]]: the last one
        if (head.startsWith("^")) head = "";                                        // Obsidian's block marks: its note is near enough
        if (name.isEmpty()) return head.isEmpty() ? new DocLink(Kind.NOWHERE, "", null) : new DocLink(Kind.HEADING, "", head);
        return new DocLink(Kind.NOTE, name, head.isEmpty() ? null : head);
    }

    /** "My%20note" to "My note"; anything that is not such a code stays as typed ("100% wool"). */
    private static String unescaped(String s) {
        if (!s.matches(".*%[0-9a-fA-F]{2}.*")) return s;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < b.length; i++) {
            int hi = i + 2 < b.length && b[i] == '%' ? Character.digit(b[i + 1], 16) : -1;
            int lo = hi < 0 ? -1 : Character.digit(b[i + 2], 16);
            if (lo < 0) {
                out.write(b[i]);
            } else {
                out.write(hi * 16 + lo);
                i += 2;
            }
        }
        String t = new String(out.toByteArray(), StandardCharsets.UTF_8);
        return t.indexOf('\uFFFD') >= 0 && s.indexOf('\uFFFD') < 0 ? s : t;
    }

    /**
     * The document a note link means, out of {@code paths} (every file in the folder), or null when there is none.
     * {@code from} is the document the link is in ("Talks/Light.md").
     */
    public static String find(String from, String note, Iterable<String> paths) {
        String near = beside(from, note), n = tidy(note);
        if (near == null && n == null) return null;
        String beside = key(near), top = key(n), any = "/" + top;
        String[] best = new String[3];
        for (String p : paths) {
            if (p.startsWith(JoyFolder.HIDDEN) || !DocText.isDoc(p)) continue;
            for (String k : new String[]{key(p), key(noEnding(p))}) {
                int how = k.equals(beside) ? 0 : top.isEmpty() ? -1 : k.equals(top) ? 1 : ("/" + k).endsWith(any) ? 2 : -1;
                if (how >= 0 && nearer(p, best[how])) best[how] = p;
            }
        }
        return best[0] != null ? best[0] : best[1] != null ? best[1] : best[2];
    }

    /** The link read as a path from the document it is in, or null when it climbs out of the folder. */
    private static String beside(String from, String note) {
        String dir = Placement.parentOf(from == null ? "" : from);
        return tidy(dir.isEmpty() ? note : dir + "/" + note);
    }

    /** Of two that answer the same name: the one less deep, Markdown before plain text, then by name. */
    private static boolean nearer(String p, String than) {
        if (than == null) return true;
        int d = depth(p) - depth(than);
        if (d != 0) return d < 0;
        if (DocText.isMarkdown(p) != DocText.isMarkdown(than)) return DocText.isMarkdown(p);
        return p.compareTo(than) < 0;
    }

    private static int depth(String p) {
        int n = 0;
        for (int i = 0; i < p.length(); i++) if (p.charAt(i) == '/') n++;
        return n;
    }

    /** What a new note for this link is called ("Notes on light.md"). */
    public static String nameFor(String note) {
        String name = ReadableNames.sanitize(Placement.nameOf(note.replace('\\', '/').trim()));
        return DocText.isDoc(name) ? name : name + ".md";
    }

    /** Where it goes: the folder the link names, else beside the document the link is in. */
    public static String dirFor(String from, String note) {
        String n = tidy(note), up = n == null ? beside(from, note) : null;
        if (up != null) return Placement.parentOf(up);
        String dir = n == null ? "" : Placement.parentOf(n);
        if (dir.isEmpty()) return Placement.parentOf(from == null ? "" : from);
        List<String> parts = new ArrayList<>();
        for (String s : dir.split("/")) parts.add(ReadableNames.sanitize(s));
        return String.join("/", parts);
    }

    /** Two headings that read the same: marks, spaces and capital letters aside. */
    public static boolean sameHeading(String a, String b) {
        return plain(a).equals(plain(b));
    }

    private static String plain(String s) {
        return key(s == null ? "" : s).replaceAll("[^\\p{L}\\p{N}\\p{M}]+", " ").trim();
    }

    /** A path to compare: small letters, accents put together one way, each part as a file could be called. */
    private static String key(String path) {
        if (path == null) return "";
        StringBuilder out = new StringBuilder();
        for (String s : path.split("/")) {
            if (s.isEmpty()) continue;
            if (out.length() > 0) out.append('/');
            out.append(ReadableNames.sanitize(s));
        }
        return Normalizer.normalize(out.toString(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static String noEnding(String p) {
        return p.substring(0, p.lastIndexOf('.'));
    }

    /** "Notes/../Talks/a" to "Talks/a"; null when it climbs out of the folder or names nothing. */
    static String tidy(String path) {
        List<String> out = new ArrayList<>();
        for (String s : path.replace('\\', '/').split("/")) {
            s = s.trim();
            if (s.isEmpty() || s.equals(".")) continue;
            if (s.equals("..")) {
                if (out.isEmpty()) return null;
                out.remove(out.size() - 1);
            } else out.add(s);
        }
        return out.isEmpty() ? null : String.join("/", out);
    }
}
