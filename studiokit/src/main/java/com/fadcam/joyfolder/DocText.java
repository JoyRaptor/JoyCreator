package com.fadcam.joyfolder;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A plain document in the Joy Creator folder: a {@code .md}, {@code .markdown} or {@code .txt} file (DOC-1c).
 *
 * <p>The file is the source of truth. Nothing here rewrites it unless the person edits it: {@link #save} writes
 * only when the text changed, and keeps the file's own line endings and byte-order mark, so opening and closing
 * without an edit leaves it byte for byte the same.</p>
 *
 * <p>{@link #preview} is the Library's text-only preview (no picture): a title (the first heading, else the file
 * name) and the first few lines with the Markdown marks taken out. The full renderer is DOC-1a's engine.</p>
 *
 * <p>Pure Java so the rules are tested on a plain JVM (tools/joyfolder-tests).</p>
 */
public final class DocText {

    private DocText() {}

    /** Bytes a preview reads at most: enough for a title and a handful of lines. */
    public static final int PREVIEW_BYTES = 4096;

    /** Longest file the in-app editor opens (a script, notes, a story; not a book export). */
    public static final int MAX_EDIT_BYTES = 2 * 1024 * 1024;

    private static final String[] ENDINGS = {".md", ".markdown", ".txt"};

    /** True for a file name this object handles. */
    public static boolean isDoc(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (String e : ENDINGS) if (n.endsWith(e) && n.length() > e.length()) return true;
        return false;
    }

    /** True for a type a sender declares for a plain document. */
    public static boolean isDocMime(String mime) {
        if (mime == null) return false;
        String m = mime.toLowerCase(Locale.ROOT);
        int semi = m.indexOf(';');
        if (semi >= 0) m = m.substring(0, semi).trim();
        return m.equals("text/plain") || m.equals("text/markdown") || m.equals("text/x-markdown");
    }

    /** True for Markdown (rather than plain text). */
    public static boolean isMarkdown(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".md") || n.endsWith(".markdown");
    }

    // ── Decoding ─────────────────────────────────────────────────────────

    /** The text of a file, as read: UTF-8, a leading byte-order mark remembered, line endings remembered. */
    public static final class Text {
        public final String body;       // always "\n" line endings, no mark
        public final boolean bom;
        public final String newline;    // "\r\n" or "\n": what the file used (its first line ending)

        /** The letters it was written in: UTF-8 nearly always. */
        final Charset charset;

        public Text(String body, boolean bom, String newline) {
            this(body, bom, newline, StandardCharsets.UTF_8);
        }

        Text(String body, boolean bom, String newline, Charset charset) {
            this.body = body;
            this.bom = bom;
            this.newline = newline;
            this.charset = charset;
        }

        /** Other words in a file written the same way. */
        public Text with(String words) {
            return new Text(words, bom, newline, charset);
        }
    }

    private static final Charset WINDOWS = Charset.isSupported("windows-1252") ? Charset.forName("windows-1252") : StandardCharsets.ISO_8859_1;

    /**
     * Read a file's words in whatever letters it was written: UTF-8, "Unicode" (UTF-16) as Windows' Notepad saved it, or an
     * older Windows text file. Read as UTF-8 those showed boxes, and an edit saved the boxes over the letters (12-24).
     */
    public static Text decode(byte[] bytes) {
        Charset cs = charsetOf(bytes);
        String s = new String(bytes, cs);
        boolean bom = !s.isEmpty() && s.charAt(0) == '\uFEFF';
        if (bom) s = s.substring(1);
        int lf = s.indexOf('\n');
        String nl = lf > 0 && s.charAt(lf - 1) == '\r' ? "\r\n" : "\n";
        return new Text(s.replace("\r\n", "\n"), bom, nl, cs);
    }

    private static Charset charsetOf(byte[] b) {
        int n = b.length;
        if (n >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) return StandardCharsets.UTF_16LE;
        if (n >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) return StandardCharsets.UTF_16BE;
        int look = Math.min(n, 512) & ~1, even = 0, odd = 0;                  // no mark: every other byte of plain words is 0
        for (int i = 0; i < look; i += 2) {
            if (b[i] == 0) even++;
            if (b[i + 1] == 0) odd++;
        }
        if (look >= 4 && odd * 4 > look && even * 8 < odd) return StandardCharsets.UTF_16LE;
        if (look >= 4 && even * 4 > look && odd * 8 < even) return StandardCharsets.UTF_16BE;

        int good = 0, bad = 0;                                                // letters past plain English that are UTF-8, and bytes that are not
        boolean none = false;
        for (int i = 0; i < n; ) {
            int c = b[i] & 0xFF;
            if (c < 0x80) { i++; continue; }
            int more = c >= 0xC2 && c <= 0xDF ? 1 : c >= 0xE0 && c <= 0xEF ? 2 : c >= 0xF0 && c <= 0xF4 ? 3 : 0, k = 1;
            while (k <= more && i + k < n && (b[i + k] & 0xC0) == 0x80) k++;
            if (more > 0 && (k > more || i + k >= n)) good++;                 // the last letter may be cut (only the start was read)
            else {
                bad++;
                if (c == 0x81 || c == 0x8D || c == 0x8F || c == 0x90 || c == 0x9D) none = true;
            }
            i += k;
        }
        if (bad == 0 || good > bad) return StandardCharsets.UTF_8;            // one bad byte does not make it another kind of file
        return none ? StandardCharsets.ISO_8859_1 : WINDOWS;                  // bytes Windows has no letter for must come back as they were
    }

    /** The bytes for {@code body} written the way {@code like} was (its letters, mark and line endings). */
    public static byte[] encode(String body, Text like) {
        String s = body.replace("\r\n", "\n");
        if (like != null && "\r\n".equals(like.newline)) s = s.replace("\n", "\r\n");
        if (like != null && like.bom) s = '\uFEFF' + s;
        Charset cs = like == null ? StandardCharsets.UTF_8 : like.charset;
        if (!cs.newEncoder().canEncode(s)) cs = StandardCharsets.UTF_8;       // letters the old kind has no room for
        return s.getBytes(cs);
    }

    // ── Saving ───────────────────────────────────────────────────────────

    /**
     * Write {@code body} over {@code rel} only when it differs from what {@code opened} held. Returns false when
     * nothing was written. The write is atomic and keeps the replaced copy as an earlier version.
     */
    public static boolean save(JoyFolder jf, String rel, Text opened, String body) throws IOException {
        if (opened != null && opened.body.equals(body.replace("\r\n", "\n"))) return false;
        jf.writeAtomic(rel, encode(body, opened));
        return true;
    }

    /** Write {@code body} the way {@code like} was written, unless the file already says exactly that. */
    public static boolean saveAs(JoyFolder jf, String rel, String body, Text like) throws IOException {
        byte[] b = encode(body, like);
        if (jf.fs.stat(rel) != null && java.util.Arrays.equals(b, jf.readAll(rel))) return false;
        jf.writeAtomic(rel, b);
        return true;
    }

    /**
     * Two people (or two apps) changed the same document: {@code base} is what both began with. The words with both changes
     * in them, or null when they changed the same place and one has to win.
     */
    public static String merge(String base, String mine, String theirs) {
        if (mine.equals(theirs) || base.equals(theirs)) return mine;
        if (base.equals(mine)) return theirs;
        int[] a = change(base, mine), b = change(base, theirs);
        boolean aFirst = a[0] < b[0] || (a[0] == b[0] && a[1] < b[1]);
        int[] one = aFirst ? a : b, two = aFirst ? b : a;
        String o = aFirst ? mine : theirs, t = aFirst ? theirs : mine;
        if (one[1] >= two[0]) return null;                              // touching counts as the same place
        return base.substring(0, one[0]) + o.substring(one[0], one[2]) + base.substring(one[1], two[0])
                + t.substring(two[0], two[2]) + base.substring(two[1]);
    }

    /** Where {@code now} differs from {@code was}: {from, to in was, to in now}. */
    public static int[] change(String was, String now) {
        int p = 0, n = Math.min(was.length(), now.length());
        while (p < n && was.charAt(p) == now.charAt(p)) p++;
        if (p > 0 && Character.isHighSurrogate(was.charAt(p - 1))) p--;
        int s = 0;
        while (s < n - p && was.charAt(was.length() - 1 - s) == now.charAt(now.length() - 1 - s)) s++;
        if (s > 0 && Character.isLowSurrogate(was.charAt(was.length() - s))) s--;
        return new int[]{p, was.length() - s, now.length() - s};
    }

    /**
     * A new, empty document: a free name in {@code dir} ("Untitled.md", "Untitled 2.md"), written and indexed.
     * {@code firstLine} may be null; Markdown files start with it as a heading.
     */
    public static String create(JoyFolder jf, String dir, String desiredName, String firstLine) throws IOException {
        String name = ReadableNames.sanitize(desiredName == null || desiredName.trim().isEmpty() ? "Untitled.md" : desiredName.trim());
        if (!isDoc(name)) name = name + ".md";
        String body = firstLine == null || firstLine.trim().isEmpty() ? ""
                : (isMarkdown(name) ? "# " : "") + firstLine.trim() + "\n";
        return jf.addFile(dir, name, new java.io.ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)), "new");
    }

    /**
     * A name for shared text that arrived with no file: its first line (marks taken out, a link becomes "Note"),
     * else "Shared note", ending in {@code .md}.
     */
    public static String nameForText(String text) {
        String first = "";
        if (text != null) {
            for (String l : text.replace("\r\n", "\n").split("\n", -1)) {
                String t = plain(l.replaceFirst("^\\s*(#{1,6}\\s+|[-*+>]\\s+)", "")).trim();
                if (!t.isEmpty()) { first = t; break; }
            }
        }
        if (first.matches("(?i)^(https?://|www\\.)\\S*$")) first = "Shared link";
        if (first.length() > 60) {
            int cut = first.lastIndexOf(' ', 60);
            first = first.substring(0, cut > 20 ? cut : 60).trim();
        }
        if (first.isEmpty()) first = "Shared note";
        return ReadableNames.sanitize(first) + ".md";
    }

    // ── Preview ──────────────────────────────────────────────────────────

    /** What a Library tile shows for a document. */
    public static final class Preview {
        public final String title;
        public final List<String> lines;

        Preview(String title, List<String> lines) {
            this.title = title;
            this.lines = Collections.unmodifiableList(lines);
        }

        /** Title, then the lines, one per row. */
        public String asText() {
            StringBuilder sb = new StringBuilder(title);
            for (String l : lines) sb.append('\n').append(l);
            return sb.toString();
        }
    }

    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern SETEXT = Pattern.compile("^ {0,3}(=+|-+)\\s*$");
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(```|~~~).*$");
    private static final Pattern TABLE_RULE = Pattern.compile("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$");
    private static final Pattern TASK = Pattern.compile("^(\\s*)[-*+]\\s+\\[([ xX])\\]\\s+(.*)$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$");
    private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$");

    /**
     * @param text     the start of the file (any line endings; a byte-order mark is dropped)
     * @param fileName the file's name, for the title when there is no heading
     * @param maxLines most lines after the title
     */
    public static Preview preview(String text, String fileName, int maxLines) {
        String s = text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n');
        if (!s.isEmpty() && s.charAt(0) == '﻿') s = s.substring(1);
        String[] raw = s.split("\n", -1);
        boolean md = fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".txt");
        int i = 0;
        // Obsidian notes often start with "---" properties: not part of what you read.
        if (md && raw.length > 0 && raw[0].trim().equals("---")) {
            for (int j = 1; j < raw.length; j++) {
                if (raw[j].trim().equals("---") || raw[j].trim().equals("...")) { i = j + 1; break; }
            }
        }
        String title = null;
        List<String> lines = new ArrayList<>();
        boolean inFence = false;
        for (; i < raw.length && lines.size() < maxLines; i++) {
            String l = raw[i];
            if (md) {
                if (FENCE.matcher(l).matches()) { inFence = !inFence; continue; }
                if (inFence) { if (!l.trim().isEmpty()) lines.add(l.trim()); continue; }
                Matcher h = HEADING.matcher(l);
                if (h.matches()) {
                    String t = plain(h.group(2)).trim();
                    if (t.isEmpty()) continue;
                    if (title == null) title = t; else lines.add(t);
                    continue;
                }
                if (i + 1 < raw.length && !l.trim().isEmpty() && SETEXT.matcher(raw[i + 1]).matches()
                        && !TABLE_RULE.matcher(l).matches()) {
                    String t = plain(l).trim();
                    if (title == null) title = t; else lines.add(t);
                    i++;
                    continue;
                }
                if (RULE.matcher(l).matches() || TABLE_RULE.matcher(l).matches()) continue;
                if (l.trim().startsWith("<!--")) continue;
            }
            String t = md ? line(l) : l.trim();
            if (t.isEmpty()) continue;
            lines.add(t);
        }
        if (title == null) title = baseName(fileName);
        return new Preview(title, lines);
    }

    /** One body line of Markdown made readable: list marks, task boxes, quotes and table bars. */
    static String line(String l) {
        Matcher m = TASK.matcher(l);
        if (m.matches()) return ("x".equalsIgnoreCase(m.group(2)) ? "☑ " : "☐ ") + plain(m.group(3)).trim();
        String t = l;
        while (t.trim().startsWith(">")) t = t.trim().substring(1);
        m = BULLET.matcher(t);
        if (m.matches()) return "• " + plain(m.group(2)).trim();
        m = NUMBERED.matcher(t);
        if (m.matches()) return m.group(2) + ". " + plain(m.group(3)).trim();
        String tt = t.trim();
        if (tt.startsWith("|") || (tt.contains(" | ") && tt.indexOf('|') != tt.lastIndexOf('|'))) {
            String body = tt;
            if (body.startsWith("|")) body = body.substring(1);
            if (body.endsWith("|")) body = body.substring(0, body.length() - 1);
            List<String> cells = new ArrayList<>();
            for (String c : body.split("(?<!\\\\)\\|", -1)) {
                String p = plain(c).trim();
                if (!p.isEmpty()) cells.add(p);
            }
            StringBuilder row = new StringBuilder();   // not String.join: API 26 (minSdk 24)
            for (String c : cells) row.append(row.length() == 0 ? "" : " · ").append(c);
            return row.toString();
        }
        return plain(t).trim();
    }

    private static final Pattern IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)\\]\\([^)]*\\)");
    private static final Pattern WIKI = Pattern.compile("!?\\[\\[([^\\]|]+)(?:\\|([^\\]]+))?\\]\\]");
    private static final Pattern TAG = Pattern.compile("</?[A-Za-z][^>]*>");

    /** Inline marks out: emphasis, code ticks, links (their words stay), images (gone), HTML tags. */
    static String plain(String s) {
        String t = IMAGE.matcher(s).replaceAll("");
        // By hand: Matcher.replaceAll(Function) is API 34 on Android (minSdk 24).
        Matcher w = WIKI.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (w.find()) w.appendReplacement(sb, Matcher.quoteReplacement(w.group(2) != null ? w.group(2) : w.group(1)));
        w.appendTail(sb);
        t = sb.toString();
        t = LINK.matcher(t).replaceAll("$1");
        t = TAG.matcher(t).replaceAll("");
        t = t.replaceAll("(\\*\\*|__)(.+?)\\1", "$2");
        t = t.replaceAll("(?<![\\w*])[*_](?!\\s)(.+?)(?<!\\s)[*_](?![\\w*])", "$1");
        t = t.replaceAll("~~(.+?)~~", "$1");
        t = t.replaceAll("==(.+?)==", "$1");
        t = t.replace("`", "");
        t = t.replaceAll("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|])", "$1");
        return t;
    }

    /** "notes/Wet on wet.md" -> "Wet on wet". */
    public static String baseName(String fileName) {
        if (fileName == null || fileName.isEmpty()) return "Untitled";
        String n = Placement.nameOf(fileName);
        String lower = n.toLowerCase(Locale.ROOT);
        for (String e : ENDINGS) {
            if (lower.endsWith(e) && n.length() > e.length()) return n.substring(0, n.length() - e.length());
        }
        return n;
    }
}
