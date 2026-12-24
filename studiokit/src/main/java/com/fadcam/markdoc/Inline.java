package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1a: inline Markdown to spans. The subset people actually type: **bold** / __bold__, *italic* / _italic_, `code`,
 * ~~strike~~, [link](target), ![image](source), backslash escapes, and Obsidian's [[note]], [[note|words]], ![[picture.png]],
 * ==marked== and %%hidden%%; from HTML, {@code <br>} and comments. A web address typed as it is (https://..., www....) is a link. An opener with no closer stays as typed (never swallowed).
 * Code is literal: nothing inside it is a mark. Pure Java.
 */
public final class Inline {

    private Inline() {}

    /** Marks inside marks inside marks: past this depth they stay as typed (nobody nests this deep; a broken file can). */
    private static final int DEEPEST = 16;
    /** How far an address may hold brackets of its own before the first closing one is taken to be its end. */
    private static final int ADDRESS = 4096;
    /** Signs no address holds as they are: quotes, and the full stops and brackets of Chinese and Japanese, which stand close to it. */
    private static final String ENDS_ADDRESS = "<>`\"\u201c\u201d\u00ab\u00bb\u3001\u3002\uff0c\uff01\uff1f\uff1b\uff1a\uff08\uff09\u300c\u300d\u300e\u300f\u3010\u3011\u300a\u300b";

    public static List<Span> parse(String s) {
        return parse(s, false);
    }

    /** {@code sizes}: a picture's words keep the "|300" typed after them (the block that draws it reads its width there). */
    static List<Span> parse(String s, boolean sizes) {
        List<Span> out = new ArrayList<>();
        new Reader(s == null ? "" : s, 0, sizes).run(false, false, false, false, null, out);
        return join(out);
    }

    /** A target that names a picture file. */
    static boolean isPicture(String target) {
        String t = target == null ? "" : target.toLowerCase(java.util.Locale.ROOT);
        for (String e : new String[]{".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic"}) if (t.endsWith(e)) return true;
        return false;
    }

    /** Plain text of spans (for search, titles and the text-only preview). */
    public static String text(List<Span> spans) {
        StringBuilder b = new StringBuilder();
        for (Span sp : spans) b.append(sp.text);
        return b.toString();
    }

    /**
     * One stretch of text being read. It remembers what it has already looked for, so a long text full of openers with no
     * closer (a pasted log, 2 MB with no empty line) is still read once, not once for every opener.
     */
    private static final class Reader {
        final String s;
        final int n, depth;
        final boolean sizes;
        /** Where each token was last found from where: {asked from, found at or -1}. */
        private final java.util.Map<String, int[]> seen = new java.util.HashMap<>();
        /** No closing run of this mark from here on: [* or _][how many]. */
        private final boolean[][] none = new boolean[2][4];
        private int[] brackets;

        Reader(String s, int depth, boolean sizes) {
            this.s = s;
            this.n = s.length();
            this.depth = depth;
            this.sizes = sizes;
        }

        void inner(String part, boolean bold, boolean italic, boolean strike, boolean mark, String link, List<Span> out) {
            if (depth >= DEEPEST) out.add(new Span(part, bold, italic, false, strike, link, false, mark));
            else new Reader(part, depth + 1, sizes).run(bold, italic, strike, mark, link, out);
        }

        /** As {@code s.indexOf(token, from)}, for a {@code from} that only grows. */
        int find(String token, int from) {
            int[] f = seen.get(token);
            if (f != null && f[0] <= from && (f[1] < 0 || f[1] >= from)) return f[1];
            int at = s.indexOf(token, from);
            seen.put(token, new int[]{from, at});
            return at;
        }

        void run(boolean bold, boolean italic, boolean strike, boolean mark, String link, List<Span> out) {
            StringBuilder plain = new StringBuilder();
            int i = 0;
            while (i < n) {
                char c = s.charAt(i);
                if (c == '\\' && i + 1 < n && isPunct(s.charAt(i + 1))) {             // \* \_ \` \[ ... stand for themselves
                    plain.append(s.charAt(i + 1));
                    i += 2;
                    continue;
                }
                if (c == '`') {
                    int ticks = count(s, i, '`');
                    int close = find(repeat('`', ticks), i + ticks);
                    if (close > 0) {
                        flush(plain, bold, italic, strike, mark, link, out);
                        String code = s.substring(i + ticks, close);
                        if (code.length() >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.trim().length() > 0)
                            code = code.substring(1, code.length() - 1);
                        out.add(new Span(code, bold, italic, true, strike, link, false, mark));
                        i = close + ticks;
                    } else {
                        plain.append(s, i, i + ticks);
                        i += ticks;
                    }
                    continue;
                }
                if (c == '<') {
                    int br = lineBreak(i);
                    if (br > 0) { plain.append('\n'); i = br; continue; }
                    if (s.startsWith("<!--", i)) {                                      // <!-- a note to self -->: never shown
                        int close = find("-->", i + 4);
                        if (close > 0) { i = close + 3; continue; }
                    }
                }
                if (link == null && (c == '<' || c == 'h' || c == 'H' || c == 'w' || c == 'W')) {   // an address typed as it is, <in signs> or not
                    int at = c == '<' ? i + 1 : i, end = webAddress(at);
                    if (end > 0 && (c != '<' || end < n && s.charAt(end) == '>')) {
                        flush(plain, bold, italic, strike, mark, null, out);
                        String web = s.substring(at, end);
                        out.add(new Span(web, bold, italic, false, strike, web, false, mark));
                        i = c == '<' ? end + 1 : end;
                        continue;
                    }
                }
                boolean embed = c == '!' && s.startsWith("[[", i + 1);
                if (embed || (c == '[' && s.startsWith("[[", i))) {                    // Obsidian: [[note]], [[note|words]], ![[picture]]
                    int from = i + (embed ? 3 : 2), close = from;
                    while (close < n && s.charAt(close) != '[' && s.charAt(close) != '\n' && !s.startsWith("]]", close)) close++;
                    String in = close < n && s.charAt(close) == ']' ? s.substring(from, close) : "";
                    if (!in.trim().isEmpty()) {
                        flush(plain, bold, italic, strike, mark, link, out);
                        int bar = in.indexOf('|');
                        String target = (bar < 0 ? in : in.substring(0, bar)).trim();
                        String words = bar < 0 ? "" : in.substring(bar + 1).trim();
                        boolean picture = embed && isPicture(target);
                        if (picture) words = pictureWords(words, target);
                        if (words.isEmpty()) words = target.startsWith("#") ? target.substring(1) : target.replace("#", " > ");
                        out.add(new Span(words, bold, italic, false, strike, target, picture, mark));
                        i = close + 2;
                        continue;
                    }
                    int all = i + (embed ? 1 : 0) + count(s, i + (embed ? 1 : 0), '[');   // a wall of brackets: all but the last pair as typed
                    if (all - i > 2 + (embed ? 1 : 0)) { plain.append(s, i, all - 2); i = all - 2; continue; }
                }
                if ((c == '!' && i + 1 < n && s.charAt(i + 1) == '[') || c == '[') {
                    boolean img = c == '!';
                    int open = img ? i + 1 : i;
                    int closeB = closing(open);
                    if (closeB > 0 && closeB + 1 < n && s.charAt(closeB + 1) == '(') {
                        int closeP = endOfAddress(closeB + 2);
                        if (closeP > 0) {
                            flush(plain, bold, italic, strike, mark, link, out);
                            String label = s.substring(open + 1, closeB);
                            String target = address(s.substring(closeB + 2, closeP));
                            if (img) out.add(new Span(pictureWords(label, target), bold, italic, false, strike, target, true, mark));
                            else inner(label, bold, italic, strike, mark, target, out);
                            i = closeP + 1;
                            continue;
                        }
                    }
                }
                if (c == '=' && i + 1 < n && s.charAt(i + 1) == '=') {                      // ==marked==
                    int close = find("==", i + 2);
                    if (close > i + 2 && !Character.isWhitespace(s.charAt(i + 2)) && !Character.isWhitespace(s.charAt(close - 1))) {
                        flush(plain, bold, italic, strike, mark, link, out);
                        inner(s.substring(i + 2, close), bold, italic, strike, true, link, out);
                        i = close + 2;
                        continue;
                    }
                }
                if (c == '%' && i + 1 < n && s.charAt(i + 1) == '%') {                      // %%a note to self%%: never shown
                    int close = find("%%", i + 2);
                    if (close > i + 2) { i = close + 2; continue; }
                }
                if (c == '~' && i + 1 < n && s.charAt(i + 1) == '~') {
                    int close = find("~~", i + 2);
                    if (close > i + 2) {
                        flush(plain, bold, italic, strike, mark, link, out);
                        inner(s.substring(i + 2, close), bold, italic, true, mark, link, out);
                        i = close + 2;
                        continue;
                    }
                }
                if (c == '*' || c == '_') {
                    int k = Math.min(count(s, i, c), 3);
                    boolean leftOk = i + k < n && !Character.isWhitespace(s.charAt(i + k));
                    boolean wordInside = c == '_' && i > 0 && Character.isLetterOrDigit(s.charAt(i - 1));   // snake_case stays
                    if (leftOk && !wordInside && !none[c == '*' ? 0 : 1][k]) {
                        int close = findCloser(i + k, c, k);
                        if (close > 0) {
                            flush(plain, bold, italic, strike, mark, link, out);
                            inner(s.substring(i + k, close), bold || k >= 2, italic || k == 1 || k == 3, strike, mark, link, out);
                            i = close + k;
                            continue;
                        }
                        none[c == '*' ? 0 : 1][k] = true;
                    }
                    plain.append(repeat(c, k));                                       // no closer: the marks stay as typed
                    i += k;
                    continue;
                }
                plain.append(c);
                i++;
            }
            flush(plain, bold, italic, strike, mark, link, out);
        }

        /** The closing run of exactly {@code k} marks {@code c}, not preceded by a space; -1 when there is none. */
        private int findCloser(int from, char c, int k) {
            int i = from;
            while (i < n) {
                char x = s.charAt(i);
                if (x == '\\') { i += 2; continue; }
                if (x == '`') {                                                         // a code span inside is skipped whole
                    int t = count(s, i, '`');
                    int close = s.indexOf(repeat('`', t), i + t);
                    if (close <= 0) return findPast(from, c, k);                        // a lone tick: ticks are letters here
                    i = close + t;
                    continue;
                }
                if (x == c) {
                    int at = closes(i, from, c, k), run = count(s, i, c);
                    if (at >= 0) return at;
                    i += run;
                    continue;
                }
                i++;
            }
            return -1;
        }

        /** As {@link #findCloser} where some tick never closes: code spans are not looked for. */
        private int findPast(int from, char c, int k) {
            for (int i = from; i < n; i++) {
                char x = s.charAt(i);
                if (x == '\\') { i++; continue; }
                if (x != c) continue;
                int at = closes(i, from, c, k);
                if (at >= 0) return at;
                i += count(s, i, c) - 1;
            }
            return -1;
        }

        private int closes(int i, int from, char c, int k) {
            int run = count(s, i, c);
            boolean rightOk = i > from && !Character.isWhitespace(s.charAt(i - 1));
            boolean wordAfter = c == '_' && i + run < n && Character.isLetterOrDigit(s.charAt(i + run));
            return run >= k && rightOk && !wordAfter ? i + (run - k) : -1;
        }

        /** The ] that closes the [ at {@code open}, or -1. All of them are paired up the first time one is asked for. */
        private int closing(int open) {
            if (brackets == null) {
                brackets = new int[n];
                int[] stack = new int[16];
                int top = 0;
                for (int i = 0; i < n; i++) {
                    char c = s.charAt(i);
                    if (c == '\\') { i++; continue; }
                    if (c == '[') {
                        if (top == stack.length) stack = java.util.Arrays.copyOf(stack, top * 2);
                        stack[top++] = i;
                    } else if (c == ']' && top > 0) brackets[stack[--top]] = i;
                }
            }
            return brackets[open] == 0 ? -1 : brackets[open];
        }

        /** The ) that ends an address begun at {@code from}, on the same line; its own ( ) are part of it. -1 when there is none. */
        private int endOfAddress(int from) {
            int line = find("\n", from);
            if (line < 0) line = n;
            if (from < line && s.charAt(from) == '<') {                                 // <an address with spaces>
                int end = find(">", from);
                if (end > 0 && end < line) from = end;
            }
            int deep = 1;
            for (int i = from; i < Math.min(line, from + ADDRESS); i++) {
                char c = s.charAt(i);
                if (c == '\\') i++;
                else if (c == '(') deep++;
                else if (c == ')' && --deep == 0) return i;
            }
            int first = find(")", from);
            return first > 0 && first < line ? first : -1;
        }

        /** The end of a web address that begins at {@code i}, or 0. The full stop, comma or bracket of the sentence round it is not part of it. */
        private int webAddress(int i) {
            boolean www = s.regionMatches(true, i, "www.", 0, 4);
            int host = www ? i + 4 : s.regionMatches(true, i, "https://", 0, 8) ? i + 8 : s.regionMatches(true, i, "http://", 0, 7) ? i + 7 : -1;
            if (host < 0 || host >= n || !Character.isLetterOrDigit(s.charAt(host)) && (www || s.charAt(host) != '[')) return 0;
            if (i > 0) {
                char before = s.charAt(i - 1);
                if (before < 128 && Character.isLetterOrDigit(before) || "_@/.-".indexOf(before) >= 0) return 0;   // in the middle of a word
            }
            int end = host, round = 0, square = 0;
            for (; end < n; end++) {
                char c = s.charAt(end);
                if (Character.isWhitespace(c) || Character.isISOControl(c) || ENDS_ADDRESS.indexOf(c) >= 0) break;
                if (c == '(') round++;
                else if (c == ')') round--;
                else if (c == '[') square++;
                else if (c == ']') square--;
            }
            for (; end > host; end--) {
                char c = s.charAt(end - 1);
                if (c == ')' && round < 0) round++;
                else if (c == ']' && square < 0) square++;
                else if (".,!?;:'*_~\u2019\u2026".indexOf(c) < 0) break;
            }
            if (end == host) return 0;
            if (www) {                                                                  // "www.x" is not yet an address
                int dot = s.indexOf('.', host);
                if (dot < 0 || dot + 1 >= end || !Character.isLetterOrDigit(s.charAt(dot + 1)) || s.substring(host, dot).indexOf('/') >= 0) return 0;
            }
            return end;
        }

        /** The end of a &lt;br&gt; at {@code i}, or 0. */
        private int lineBreak(int i) {
            if (!s.regionMatches(true, i, "<br", 0, 3)) return 0;
            int j = i + 3;
            while (j < n && s.charAt(j) == ' ') j++;
            if (j < n && s.charAt(j) == '/') j++;
            return j < n && s.charAt(j) == '>' ? j + 1 : 0;
        }

        /** What a picture that is not there says: its words, else its name; never the size typed after them. */
        private String pictureWords(String words, String target) {
            if (sizes) return words;
            int bar = words.lastIndexOf('|');
            if (isSize(words.substring(bar + 1))) words = bar < 0 ? "" : words.substring(0, bar);
            return words.trim().isEmpty() ? pictureName(target) : words;
        }
    }

    static boolean isSize(String s) {
        return s.matches("\\d{1,5}(x\\d{1,5})?");
    }

    static String pictureName(String target) {
        return target.startsWith("data:") ? "picture" : target;                         // a picture written into the page itself has no name
    }

    /** An address without the title typed after it or the &lt; &gt; round it; a name with spaces is kept whole. */
    private static String address(String in) {
        String t = in.trim();
        if (t.startsWith("<") && t.indexOf('>') > 0) return t.substring(1, t.indexOf('>')).trim();
        char last = t.isEmpty() ? 0 : t.charAt(t.length() - 1);
        char open = last == ')' ? '(' : last;
        if (last != '"' && last != '\'' && last != ')') return t;
        int from = t.length() < 2 ? -1 : t.lastIndexOf(open, t.length() - 2);
        return from > 0 && Character.isWhitespace(t.charAt(from - 1)) ? t.substring(0, from).trim() : t;
    }

    private static void flush(StringBuilder plain, boolean bold, boolean italic, boolean strike, boolean mark, String link, List<Span> out) {
        if (plain.length() == 0) return;
        out.add(new Span(plain.toString(), bold, italic, false, strike, link, false, mark));
        plain.setLength(0);
    }

    private static List<Span> join(List<Span> in) {
        List<Span> out = new ArrayList<>();
        for (Span s : in) {
            if (s.text.isEmpty() && !s.image) continue;
            Span last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.sameMarks(s) && !s.image) {
                out.set(out.size() - 1, new Span(last.text + s.text, s.bold, s.italic, s.code, s.strike, s.link, false, s.mark));
            } else out.add(s);
        }
        return out;
    }

    private static int count(String s, int i, char c) {
        int k = 0;
        while (i + k < s.length() && s.charAt(i + k) == c) k++;
        return k;
    }

    private static String repeat(char c, int k) {
        StringBuilder b = new StringBuilder(k);
        for (int i = 0; i < k; i++) b.append(c);
        return b.toString();
    }

    private static boolean isPunct(char c) {
        return "\\`*_{}[]()#+-.!~|>=%".indexOf(c) >= 0;
    }
}
