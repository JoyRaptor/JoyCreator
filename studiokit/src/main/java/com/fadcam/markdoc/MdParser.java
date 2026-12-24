package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1a: Markdown text to blocks. CommonMark's everyday blocks plus GitHub's tables, task lists, fenced code and strikethrough:
 * ATX headings (# .. ######) and setext (=== / --- under a line), paragraphs (a line stays a line), bullet and ordered lists nested by indent, - [ ] / - [x] task boxes, ``` and ~~~ fences,
 * > quotes (nested), Obsidian's callouts ({@code > [!note] Title}), its properties at the top (never shown), a picture on a line of
 * its own; a line break is kept as Obsidian shows it (owner writes there, 12-23), --- / *** / ___ rules, | tables | with an alignment row. Plain .txt reads as paragraphs. Never throws on
 * any input. The file is the source of truth; this only reads it. Pure Java.
 */
public final class MdParser {

    private MdParser() {}

    public static List<Block> parse(String text) {
        return parse(text, 0);
    }

    /** [deep]: how many quotes and callouts this text came out of. Past {@link #DEEPEST_QUOTE} a quote is only words, so no page can run a phone out of stack. */
    private static List<Block> parse(String text, int deep) {
        String[] raw = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        List<Block> out = new ArrayList<>();
        StringBuilder para = null;
        int i = afterProperties(raw);
        boolean noPercent = false, noComment = false;                              // a comment that never closes is looked for once
        List<Integer> steps = new ArrayList<>();                                   // how far in each open list stands
        while (i < raw.length) {
            String line = tabs(raw[i]);
            String t = line.trim();
            // a comment on lines of its own: %% ... %% or <!-- ... -->
            if (t.equals("%%") && !noPercent) {
                int j = i + 1;
                while (j < raw.length && !raw[j].contains("%%")) j++;
                if (j < raw.length) { para = close(para, out); i = j + 1; continue; }
                noPercent = true;
            }
            if (t.startsWith("<!--") && !noComment) {
                int j = i;
                while (j < raw.length && !raw[j].contains("-->")) j++;
                if (j < raw.length) {
                    String after = raw[j].substring(raw[j].indexOf("-->") + 3);
                    if (after.trim().isEmpty()) { para = close(para, out); i = j + 1; continue; }
                    raw[j] = after;                                                 // words after it on its line are the page's
                    i = j;
                    continue;
                }
                noComment = true;
            }
            if (t.isEmpty()) { para = close(para, out); i++; continue; }
            if (indent(line) == 0 && !isItem(t)) steps.clear();                     // back at the page's edge: the list is over

            // fenced code
            String fence = fenceOf(t);
            if (fence != null) {
                para = close(para, out);
                Block b = new Block(Block.Kind.CODE);
                b.lang = t.substring(fence.length()).trim();
                int indent = line.indexOf(fence.charAt(0));
                i++;
                while (i < raw.length && !closes(raw[i].trim(), fence)) {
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
            if (t.contains("|") && i + 1 < raw.length && isAlignRow(raw[i + 1].trim())
                    && (raw[i + 1].contains("|") || cells(t).size() == 1)) {              // a | b over a bare --- is a title
                para = close(para, out);
                Block tb = new Block(Block.Kind.TABLE);
                List<String> head = cells(t), dashes = cells(raw[i + 1].trim());
                List<List<String>> body = new ArrayList<>();
                int wide = Math.max(head.size(), dashes.size());
                i += 2;
                while (i < raw.length && raw[i].trim().contains("|")) {
                    List<String> cs = cells(raw[i].trim());
                    int used = cs.size();
                    while (used > 0 && cs.get(used - 1).isEmpty()) used--;
                    wide = Math.max(wide, used);                                    // a cell too many gets a column: its words are kept
                    body.add(cs);
                    i++;
                }
                for (int k = 0; k < wide; k++) {
                    tb.header.add(Inline.parse(k < head.size() ? head.get(k) : ""));
                    tb.align.add(k < dashes.size() ? alignOf(dashes.get(k)) : Block.Align.LEFT);
                }
                for (List<String> cs : body) {
                    List<List<Span>> row = new ArrayList<>();
                    for (int k = 0; k < wide; k++) row.add(Inline.parse(k < cs.size() ? cs.get(k) : ""));
                    tb.rows.add(row);
                }
                out.add(tb);
                continue;
            }
            // quote
            if (t.startsWith(">")) {
                para = close(para, out);
                java.util.regex.Matcher call = CALLOUT.matcher(t);
                if (deep < DEEPEST_QUOTE && call.matches()) {
                    StringBuilder in = new StringBuilder();
                    i++;
                    while (i < raw.length && raw[i].trim().startsWith(">")) {
                        String r = raw[i].trim().substring(1);
                        in.append(r.startsWith(" ") ? r.substring(1) : r).append('\n');
                        i++;
                    }
                    callout(call.group(1), call.group(2).trim(), in.toString(), out, deep + 1);
                    continue;
                }
                int depth = quoted(t);
                if (deep < DEEPEST_QUOTE && depth <= DEEPEST_QUOTE) {                                       // it may hold more than words
                    int j = i;
                    StringBuilder in = new StringBuilder();
                    boolean more = false;
                    for (; j < raw.length && raw[j].trim().startsWith(">"); j++) {
                        String r = raw[j].trim().substring(1), w = tabs(unquoted(r));
                        in.append(r.startsWith(" ") ? r.substring(1) : r).append('\n');
                        more |= !w.isEmpty() && (isItem(w) || w.startsWith("#") || w.startsWith("![") || w.startsWith("[!")
                                || fenceOf(w) != null || isRule(w) || isAlignRow(w));
                    }
                    if (more) {
                        quote(parse(in.toString(), deep + 1), out);
                        i = j;
                        continue;
                    }
                }
                StringBuilder body = new StringBuilder(unquoted(t));
                i++;
                while (i < raw.length && raw[i].trim().startsWith(">")) {           // more lines of the same quote
                    String r = raw[i].trim();
                    if (quoted(r) != depth) break;
                    r = unquoted(r);
                    if (r.isEmpty()) { body.append('\n'); } else body.append(body.length() == 0 || body.charAt(body.length() - 1) == '\n' ? "" : "\u2028").append(r);
                    i++;
                }
                for (String part : body.toString().split("\n")) {
                    if (part.trim().isEmpty()) continue;
                    Block b = new Block(Block.Kind.QUOTE);
                    b.level = Math.min(depth, 9);
                    b.spans = Inline.parse(part.trim().replace('\u2028', '\n'));
                    out.add(b);
                }
                continue;
            }
            // list item
            Block item = listItem(line);
            if (item != null) {
                para = close(para, out);
                int in = indent(line);
                while (!steps.isEmpty() && in < steps.get(steps.size() - 1)) steps.remove(steps.size() - 1);
                if (steps.isEmpty() || in > steps.get(steps.size() - 1) + 1) steps.add(in);
                item.level = Math.min(steps.size() - 1, 8);                          // one step in, however many spaces (or a tab) it is
                StringBuilder body = new StringBuilder(item.text().isEmpty() ? "" : rawBody(line));
                int contentIndent = contentIndent(line);
                i++;
                while (i < raw.length) {                                           // lazy continuation lines join the item
                    String nx = tabs(raw[i]);
                    String nt = nx.trim();
                    if (nt.isEmpty() || listItem(nx) != null || fenceOf(nt) != null || isRule(nt) || nt.startsWith("#")
                            || nt.startsWith(">") || (nt.contains("|") && indent(nx) < contentIndent)) break;
                    body.append(body.length() == 0 ? "" : "\n").append(nt);
                    i++;
                }
                String b = body.toString();
                if (item.checked != null) b = b.replaceFirst("^\\[[ xX]\\]\\s?", "");
                item.spans = Inline.parse(b.trim());
                out.add(item);
                continue;
            }
            // a picture on a line of its own
            Block pic = picture(t);
            if (pic != null) { para = close(para, out); out.add(pic); i++; continue; }
            // paragraph: a line stays a line (trailing spaces or a backslash, CommonMark's own mark for that, are dropped)
            if (para == null) para = new StringBuilder();
            else {
                int end = para.length();                                             // in place: a page can be one long paragraph
                if (end > 0 && para.charAt(end - 1) == '\\') end--;
                else while (end > 0 && para.charAt(end - 1) == ' ') end--;
                para.setLength(end);
                para.append('\n');
            }
            para.append(line.replaceAll("^\\s+", ""));
            i++;
        }
        close(para, out);
        return out;
    }

    private static final java.util.regex.Pattern CALLOUT = java.util.regex.Pattern.compile("^>\\s*\\[!([\\w-]+)[^\\]]*\\][+-]?(.*)$");

    private static final int DEEPEST_QUOTE = 9;

    /** What a quote held, one quote deeper. */
    private static void quote(List<Block> held, List<Block> out) {
        int boxes = out.size() + 1;                                                 // its callouts' numbers must not meet ours
        for (Block b : held) {
            if (b.box > 0) {
                b.box += boxes;
                b.outside = Math.min(b.outside + 1, DEEPEST_QUOTE);
            } else if (b.kind == Block.Kind.QUOTE && b.within == 0) b.level = Math.min(b.level + 1, DEEPEST_QUOTE);
            else if (b.kind == Block.Kind.PARAGRAPH) {
                Block q = new Block(Block.Kind.QUOTE);
                q.level = 1;
                q.spans = b.spans;
                b = q;
            } else b.within = Math.min(b.within + 1, DEEPEST_QUOTE);
            out.add(b);
        }
    }

    /** Obsidian's callout: a title (the type's own name when none is typed) and its words, all in one box. */
    private static void callout(String type, String title, String body, List<Block> out, int deep) {
        int box = out.size() + 1;
        String kind = type.toLowerCase(java.util.Locale.ROOT);
        Block head = new Block(Block.Kind.PARAGRAPH);
        head.calloutTitle = true;
        String words = title.isEmpty() ? Character.toUpperCase(kind.charAt(0)) + kind.substring(1) : title;
        for (Span s : Inline.parse(words)) head.spans.add(new Span(s.text, true, s.italic, s.code, s.strike, s.link, s.image, s.mark));
        List<Block> in = parse(body, deep);
        in.add(0, head);
        for (Block b : in) {
            if (b.kind == Block.Kind.QUOTE && b.within == 0) b.level += b.outside;   // a box in this box: one box is drawn, the quotes stay
            else b.within += b.outside;
            b.outside = 0;
            b.box = box;
            b.callout = kind;
        }
        out.addAll(in);
    }

    /** The first line under Obsidian's properties (--- name: value ... --- at the very top), 0 when there are none. */
    private static int afterProperties(String[] raw) {
        if (raw.length < 2 || !raw[0].replace("\uFEFF", "").trim().equals("---")) return 0;
        if (!raw[1].trim().equals("---") && !raw[1].matches("^[^:\\s][^:]*:(\\s.*)?$")) return 0;
        for (int j = 1; j < raw.length; j++) if (raw[j].trim().equals("---") || raw[j].trim().equals("...")) return j + 1;
        return 0;
    }

    /** A line that is one picture and nothing else, as its own block; null for any other line. */
    private static Block picture(String t) {
        if (!t.startsWith("![")) return null;
        List<Span> sp = Inline.parse(t, true);
        if (sp.size() != 1 || !sp.get(0).image) return null;
        Block b = new Block(Block.Kind.PICTURE);
        b.src = sp.get(0).link == null ? "" : sp.get(0).link;
        String words = sp.get(0).text;
        int bar = words.lastIndexOf('|');                                                // ![words|300](file), ![[file|300]]
        String size = bar >= 0 ? words.substring(bar + 1) : words;
        if (Inline.isSize(size)) {
            b.askedWidth = Integer.parseInt(size.split("x")[0]);
            words = bar >= 0 ? words.substring(0, bar) : "";
        }
        b.spans.add(new Span(words.trim().isEmpty() ? Inline.pictureName(b.src) : words, false, false, false, false, b.src, true));
        return b;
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

    /** Cheaply: does this line begin a list item? */
    private static boolean isItem(String t) {
        char c = t.charAt(0);
        if ("-*+".indexOf(c) >= 0) return t.length() == 1 || t.charAt(1) == ' ';
        int d = 0;
        while (d < t.length() && d < 9 && Character.isDigit(t.charAt(d))) d++;
        return d > 0 && d < t.length() && (t.charAt(d) == '.' || t.charAt(d) == ')') && (d + 1 == t.length() || t.charAt(d + 1) == ' ');
    }

    /** How many > a line begins with, and where its own words start. */
    private static int quoted(String t) {
        int d = 0;
        for (int i = 0; i < t.length() && (t.charAt(i) == '>' || Character.isWhitespace(t.charAt(i))); i++) if (t.charAt(i) == '>') d++;
        return d;
    }

    private static String unquoted(String t) {
        int i = 0;
        while (i < t.length() && (t.charAt(i) == '>' || Character.isWhitespace(t.charAt(i)))) i++;
        return t.substring(i);
    }

    /** A closing fence is its marks and nothing after them. */
    private static boolean closes(String t, String fence) {
        return t.startsWith(fence) && count(t, fence.charAt(0)) == t.length();
    }

    /** The marks that open a code block, or null. ```words``` on one line are words in code, not a block that never ends. */
    private static String fenceOf(String t) {
        if (t.startsWith("```")) return t.indexOf('`', count(t, '`')) >= 0 ? null : t.substring(0, count(t, '`'));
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
