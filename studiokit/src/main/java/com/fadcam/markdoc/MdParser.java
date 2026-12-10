package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1a: Markdown text to blocks. CommonMark's everyday blocks plus GitHub's tables, task lists, fenced code and strikethrough:
 * ATX headings (# .. ######) and setext (=== / --- under a line), paragraphs (soft breaks join with a space, two trailing spaces
 * or a backslash keep the break), bullet and ordered lists nested by indent, - [ ] / - [x] task boxes, ``` and ~~~ fences,
 * > quotes (nested), --- / *** / ___ rules, | tables | with an alignment row. Plain .txt reads as paragraphs. Never throws on
 * any input. The file is the source of truth; this only reads it. Pure Java.
 */
public final class MdParser {

    private MdParser() {}

    public static List<Block> parse(String text) {
        String[] raw = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<Block> out = new ArrayList<>();
        StringBuilder para = null;
        int i = 0;
        while (i < raw.length) {
            String line = tabs(raw[i]);
            String t = line.trim();
            if (t.isEmpty()) { para = close(para, out); i++; continue; }

            // fenced code
            String fence = fenceOf(t);
            if (fence != null) {
                para = close(para, out);
                Block b = new Block(Block.Kind.CODE);
                b.lang = t.substring(fence.length()).trim();
                int indent = line.indexOf(fence.charAt(0));
                i++;
                while (i < raw.length && !raw[i].trim().startsWith(fence)) {
                    String l = tabs(raw[i]);
                    int cut = 0;
                    while (cut < indent && cut < l.length() && l.charAt(cut) == ' ') cut++;
                    b.lines.add(l.substring(cut));
                    i++;
                }
                i++;                                                               // the closing fence (or the end)
                out.add(b);
                continue;
            }
            // setext heading: the line under a paragraph line
            if (para != null && (t.matches("=+") || t.matches("-+")) && indent(line) < 4) {
                Block h = new Block(Block.Kind.HEADING);
                h.level = t.charAt(0) == '=' ? 1 : 2;
                h.spans = Inline.parse(para.toString().trim());
                out.add(h);
                para = null;
                i++;
                continue;
            }
            // rule
            if (isRule(t)) { para = close(para, out); out.add(new Block(Block.Kind.RULE)); i++; continue; }
            // ATX heading
            int hashes = 0;
            while (hashes < t.length() && t.charAt(hashes) == '#') hashes++;
            if (hashes >= 1 && hashes <= 6 && (hashes == t.length() || t.charAt(hashes) == ' ')) {
                para = close(para, out);
                Block h = new Block(Block.Kind.HEADING);
                h.level = hashes;
                String body = t.substring(hashes).trim().replaceAll("\\s+#+$", "");
                if (body.matches("#+")) body = "";
                h.spans = Inline.parse(body);
                out.add(h);
                i++;
                continue;
            }
            // table: a | row followed by an alignment row
            if (t.contains("|") && i + 1 < raw.length && isAlignRow(raw[i + 1].trim())) {
                para = close(para, out);
                Block tb = new Block(Block.Kind.TABLE);
                List<String> head = cells(t);
                for (String c : head) tb.header.add(Inline.parse(c));
                for (String a : cells(raw[i + 1].trim())) tb.align.add(alignOf(a));
                while (tb.align.size() < head.size()) tb.align.add(Block.Align.LEFT);
                i += 2;
                while (i < raw.length && raw[i].trim().contains("|") && !raw[i].trim().isEmpty()) {
                    List<String> cs = cells(raw[i].trim());
                    List<List<Span>> row = new ArrayList<>();
                    for (int k = 0; k < head.size(); k++) row.add(Inline.parse(k < cs.size() ? cs.get(k) : ""));
                    tb.rows.add(row);
                    i++;
                }
                out.add(tb);
                continue;
            }
            // quote
            if (t.startsWith(">")) {
                para = close(para, out);
                int depth = 0;
                String q = t;
                while (q.startsWith(">")) { depth++; q = q.substring(1).trim(); }
                StringBuilder body = new StringBuilder(q);
                i++;
                while (i < raw.length && raw[i].trim().startsWith(">")) {           // more lines of the same quote
                    String r = raw[i].trim();
                    int d = 0;
                    while (r.startsWith(">")) { d++; r = r.substring(1).trim(); }
                    if (d != depth) break;
                    if (r.isEmpty()) { body.append('\n'); } else body.append(body.length() == 0 || body.charAt(body.length() - 1) == '\n' ? "" : " ").append(r);
                    i++;
                }
                for (String part : body.toString().split("\n")) {
                    if (part.trim().isEmpty()) continue;
                    Block b = new Block(Block.Kind.QUOTE);
                    b.level = depth;
                    b.spans = Inline.parse(part.trim());
                    out.add(b);
                }
                continue;
            }
            // list item
            Block item = listItem(line);
            if (item != null) {
                para = close(para, out);
                StringBuilder body = new StringBuilder(item.text().isEmpty() ? "" : rawBody(line));
                int contentIndent = contentIndent(line);
                i++;
                while (i < raw.length) {                                           // lazy continuation lines join the item
                    String nx = tabs(raw[i]);
                    String nt = nx.trim();
                    if (nt.isEmpty() || listItem(nx) != null || fenceOf(nt) != null || isRule(nt) || nt.startsWith("#")
                            || nt.startsWith(">") || (nt.contains("|") && indent(nx) < contentIndent)) break;
                    body.append(' ').append(nt);
                    i++;
                }
                String b = body.toString();
                if (item.checked != null) b = b.replaceFirst("^\\[[ xX]\\]\\s?", "");
                item.spans = Inline.parse(b.trim());
                out.add(item);
                continue;
            }
            // paragraph: a soft break joins with a space; two trailing spaces or a trailing backslash keep the break
            if (para == null) para = new StringBuilder();
            else {
                String p = para.toString();
                boolean hard = p.endsWith("  ") || p.endsWith("\\");
                para.setLength(0);
                para.append(p.endsWith("\\") ? p.substring(0, p.length() - 1) : p.replaceAll(" +$", "")).append(hard ? '\n' : ' ');
            }
            para.append(line.replaceAll("^\\s+", ""));
            i++;
        }
        close(para, out);
        return out;
    }

    /** The first heading's text, else the first line's, else "" (a document's title). */
    public static String title(List<Block> blocks) {
        for (Block b : blocks) if (b.kind == Block.Kind.HEADING && !b.text().isEmpty()) return b.text();
        for (Block b : blocks) if (!b.text().trim().isEmpty()) return b.text().split("\n")[0].trim();
        return "";
    }

    private static StringBuilder close(StringBuilder para, List<Block> out) {
        if (para == null) return null;
        String text = para.toString().replaceAll("[ \\\\]+$", "");
        Block b = new Block(Block.Kind.PARAGRAPH);
        // a kept line break becomes its own paragraph line inside the same block: spans carry a "\n"
        b.spans = Inline.parse(text);
        if (!text.trim().isEmpty()) out.add(b);
        return null;
    }

    private static Block listItem(String line) {
        int ind = indent(line);
        String t = line.trim();
        Block b = null;
        if (t.length() >= 2 && "-*+".indexOf(t.charAt(0)) >= 0 && t.charAt(1) == ' ') {
            b = new Block(Block.Kind.BULLET_ITEM);
        } else {
            int d = 0;
            while (d < t.length() && d < 9 && Character.isDigit(t.charAt(d))) d++;
            if (d > 0 && d + 1 < t.length() && (t.charAt(d) == '.' || t.charAt(d) == ')') && t.charAt(d + 1) == ' ') {
                b = new Block(Block.Kind.ORDERED_ITEM);
                b.number = Integer.parseInt(t.substring(0, d));
            } else if (d > 0 && d + 1 == t.length() && (t.charAt(d) == '.' || t.charAt(d) == ')')) {
                b = new Block(Block.Kind.ORDERED_ITEM);
                b.number = Integer.parseInt(t.substring(0, d));
            }
        }
        if (b == null && t.length() == 1 && "-*+".indexOf(t.charAt(0)) >= 0) b = new Block(Block.Kind.BULLET_ITEM);
        if (b == null) return null;
        b.level = Math.min(ind / 2, 8);
        String body = rawBody(line);
        if (body.matches("^\\[[ xX]\\](\\s.*)?$")) b.checked = body.charAt(1) != ' ';
        b.spans = Inline.parse(body);
        return b;
    }

    private static String rawBody(String line) {
        String t = line.trim();
        int k = 0;
        if ("-*+".indexOf(t.charAt(0)) >= 0) k = 1;
        else while (k < t.length() && Character.isDigit(t.charAt(k))) k++;
        if (k < t.length() && (t.charAt(k) == '.' || t.charAt(k) == ')') && k > 0 && Character.isDigit(t.charAt(0))) k++;
        return k >= t.length() ? "" : t.substring(k).trim();
    }

    private static int contentIndent(String line) {
        String t = line.trim();
        int ind = indent(line);
        int k = 0;
        while (k < t.length() && t.charAt(k) != ' ') k++;
        return ind + k + 1;
    }

    private static String fenceOf(String t) {
        if (t.startsWith("```")) return t.substring(0, count(t, '`'));
        if (t.startsWith("~~~")) return t.substring(0, count(t, '~'));
        return null;
    }

    private static int count(String t, char c) {
        int k = 0;
        while (k < t.length() && t.charAt(k) == c) k++;
        return k;
    }

    private static boolean isRule(String t) {
        String s = t.replace(" ", "");
        return s.length() >= 3 && (s.matches("-+") || s.matches("\\*+") || s.matches("_+"));
    }

    private static boolean isAlignRow(String t) {
        if (!t.contains("-")) return false;
        String s = t;
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        if (s.trim().isEmpty()) return false;
        for (String c : s.split("\\|", -1)) if (!c.trim().matches(":?-+:?")) return false;
        return true;
    }

    private static Block.Align alignOf(String c) {
        String s = c.trim();
        boolean l = s.startsWith(":"), r = s.endsWith(":");
        return l && r ? Block.Align.CENTER : r ? Block.Align.RIGHT : Block.Align.LEFT;
    }

    /** A table row's cells: outer pipes dropped, \| kept as a pipe inside a cell. */
    private static List<String> cells(String t) {
        String s = t.trim();
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0, s.length() - 1);
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length() && s.charAt(i + 1) == '|') { cur.append('|'); i++; continue; }
            if (c == '|') { out.add(cur.toString().trim()); cur.setLength(0); continue; }
            cur.append(c);
        }
        out.add(cur.toString().trim());
        return out;
    }

    private static int indent(String line) {
        int k = 0;
        while (k < line.length() && line.charAt(k) == ' ') k++;
        return k;
    }

    private static String tabs(String line) {
        return line.indexOf('\t') < 0 ? line : line.replace("\t", "    ");
    }
}
