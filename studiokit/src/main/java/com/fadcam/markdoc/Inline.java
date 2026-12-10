package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.List;

/**
 * DOC-1a: inline Markdown to spans. The subset people actually type: **bold** / __bold__, *italic* / _italic_, `code`,
 * ~~strike~~, [link](target), ![image](source), and backslash escapes. An opener with no closer stays as typed (never swallowed).
 * Code is literal: nothing inside it is a mark. Pure Java.
 */
public final class Inline {

    private Inline() {}

    public static List<Span> parse(String s) {
        List<Span> out = new ArrayList<>();
        run(s == null ? "" : s, false, false, false, null, out);
        return join(out);
    }

    /** Plain text of spans (for search, titles and the text-only preview). */
    public static String text(List<Span> spans) {
        StringBuilder b = new StringBuilder();
        for (Span sp : spans) b.append(sp.text);
        return b.toString();
    }

    private static void run(String s, boolean bold, boolean italic, boolean strike, String link, List<Span> out) {
        StringBuilder plain = new StringBuilder();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < n && isPunct(s.charAt(i + 1))) {             // \* \_ \` \[ ... stand for themselves
                plain.append(s.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '`') {
                int ticks = count(s, i, '`');
                int close = s.indexOf(repeat('`', ticks), i + ticks);
                if (close > 0) {
                    flush(plain, bold, italic, strike, link, out);
                    String code = s.substring(i + ticks, close);
                    if (code.length() >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.trim().length() > 0)
                        code = code.substring(1, code.length() - 1);
                    out.add(new Span(code, bold, italic, true, strike, link, false));
                    i = close + ticks;
                    continue;
                }
            }
            if ((c == '!' && i + 1 < n && s.charAt(i + 1) == '[') || c == '[') {
                boolean img = c == '!';
                int open = img ? i + 1 : i;
                int closeB = matchBracket(s, open);
                if (closeB > 0 && closeB + 1 < n && s.charAt(closeB + 1) == '(') {
                    int closeP = s.indexOf(')', closeB + 2);
                    if (closeP > 0) {
                        flush(plain, bold, italic, strike, link, out);
                        String label = s.substring(open + 1, closeB);
                        String target = s.substring(closeB + 2, closeP).trim();
                        int sp = target.indexOf(' ');                                  // [t](url "title"): the title is dropped
                        if (sp > 0) target = target.substring(0, sp);
                        if (img) out.add(new Span(label, bold, italic, false, strike, target, true));
                        else run(label, bold, italic, strike, target, out);
                        i = closeP + 1;
                        continue;
                    }
                }
            }
            if (c == '~' && i + 1 < n && s.charAt(i + 1) == '~') {
                int close = s.indexOf("~~", i + 2);
                if (close > i + 2) {
                    flush(plain, bold, italic, strike, link, out);
                    run(s.substring(i + 2, close), bold, italic, true, link, out);
                    i = close + 2;
                    continue;
                }
            }
            if (c == '*' || c == '_') {
                int k = Math.min(count(s, i, c), 3);
                boolean leftOk = i + k < n && !Character.isWhitespace(s.charAt(i + k));
                boolean wordInside = c == '_' && i > 0 && Character.isLetterOrDigit(s.charAt(i - 1));   // snake_case stays
                if (leftOk && !wordInside) {
                    int close = findCloser(s, i + k, c, k);
                    if (close > 0) {
                        flush(plain, bold, italic, strike, link, out);
                        String inner = s.substring(i + k, close);
                        run(inner, bold || k >= 2, italic || k == 1 || k == 3, strike, link, out);
                        i = close + k;
                        continue;
                    }
                }
                plain.append(repeat(c, k));                                       // no closer: the marks stay as typed
                i += k;
                continue;
            }
            plain.append(c);
            i++;
        }
        flush(plain, bold, italic, strike, link, out);
    }

    /** The closing run of exactly {@code k} marks {@code c}, not preceded by a space; -1 when there is none. */
    private static int findCloser(String s, int from, char c, int k) {
        int i = from, n = s.length();
        while (i < n) {
            char x = s.charAt(i);
            if (x == '\\') { i += 2; continue; }
            if (x == '`') {                                                         // a code span inside is skipped whole
                int t = count(s, i, '`');
                int close = s.indexOf(repeat('`', t), i + t);
                if (close > 0) { i = close + t; continue; }
            }
            if (x == c) {
                int run = count(s, i, c);
                boolean rightOk = i > from && !Character.isWhitespace(s.charAt(i - 1));
                boolean wordAfter = c == '_' && i + run < n && Character.isLetterOrDigit(s.charAt(i + run));
                if (run >= k && rightOk && !wordAfter) return i + (run - k);
                i += run;
                continue;
            }
            i++;
        }
        return -1;
    }

    private static int matchBracket(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') { i++; continue; }
            if (c == '[') depth++;
            else if (c == ']' && --depth == 0) return i;
        }
        return -1;
    }

    private static void flush(StringBuilder plain, boolean bold, boolean italic, boolean strike, String link, List<Span> out) {
        if (plain.length() == 0) return;
        out.add(new Span(plain.toString(), bold, italic, false, strike, link, false));
        plain.setLength(0);
    }

    private static List<Span> join(List<Span> in) {
        List<Span> out = new ArrayList<>();
        for (Span s : in) {
            if (s.text.isEmpty() && !s.image) continue;
            Span last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.sameMarks(s) && !s.image) {
                out.set(out.size() - 1, new Span(last.text + s.text, s.bold, s.italic, s.code, s.strike, s.link, false));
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
        return "\\`*_{}[]()#+-.!~|>".indexOf(c) >= 0;
    }
}
