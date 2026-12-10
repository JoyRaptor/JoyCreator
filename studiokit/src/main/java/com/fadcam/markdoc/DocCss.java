package com.fadcam.markdoc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DOC-1 E1: an imported Obsidian theme file read into a {@link DocLook} (owner, 12-10: style sheets are imported Obsidian
 * theme files only). Only a safe subset is mapped: theme variables ({@code --text-normal}, {@code --background-primary},
 * {@code --h1-size}, {@code --font-text}...) on {@code :root}, {@code body}, {@code .theme-dark} / {@code .theme-light} and
 * the reading view, plus colour, size, weight and family on h1-h6, p, a, code, pre, blockquote, hr, table, th, td, also
 * inside {@code @media} / {@code @supports}. Nothing is ever loaded: {@code @import}, {@code @font-face} and any
 * {@code url(...)} are dropped and reported. Unknown rules are ignored; the reader never throws. Pure Java.
 */
public final class DocCss {

    private DocCss() {}

    public static final class Result {
        public final DocLook look;
        /** What was refused (at-rules that load things, declarations with url()), for the shelf to show. */
        public final List<String> refused;
        /** Rules for selectors outside the subset. */
        public final int ignored;

        Result(DocLook look, List<String> refused, int ignored) {
            this.look = look;
            this.refused = refused;
            this.ignored = ignored;
        }
    }

    /** Read {@code css} over {@code base} (copied, never changed); {@code dark} picks {@code .theme-dark} or {@code .theme-light}. */
    public static Result parse(String css, DocLook base, String id, String name, boolean dark) {
        DocLook st = base.copy(id, name);
        List<String> refused = new ArrayList<>();
        int ignored = 0;
        try {
            Map<String, String> vars = new LinkedHashMap<>();
            Map<String, Map<String, String>> elem = new LinkedHashMap<>();
            for (Rule rule : rules(stripComments(css == null ? "" : css), refused, 0)) {
                List<String[]> decls = declarations(rule.body, refused);
                for (String sel : rule.selectors) {
                    String s = sel.trim().toLowerCase(Locale.ROOT);
                    if (s.contains(".theme-dark") && !dark) continue;
                    if (s.contains(".theme-light") && dark) continue;
                    boolean isRoot = s.equals(":root") || s.equals("body") || s.equals("html") || s.equals(".theme-dark")
                            || s.equals(".theme-light") || s.endsWith(".markdown-preview-view") || s.endsWith(".markdown-rendered")
                            || s.equals("body.theme-dark") || s.equals("body.theme-light");
                    String tag = s.substring(s.lastIndexOf(' ') + 1);
                    tag = tag.substring(tag.lastIndexOf('>') + 1).trim();
                    if (!isRoot && !TAGS.contains(tag)) { ignored++; continue; }
                    for (String[] d : decls) {
                        if (d[0].startsWith("--")) vars.put(d[0], d[1]);
                        else {
                            String key = isRoot ? "body" : tag;
                            Map<String, String> m = elem.get(key);
                            if (m == null) elem.put(key, m = new LinkedHashMap<>());
                            m.put(d[0], d[1]);
                        }
                    }
                }
            }
            apply(st, vars, elem);
        } catch (RuntimeException e) {                                                    // a reader never throws: keep the base
            st = base.copy(id, name);
        }
        return new Result(st, refused, ignored);
    }

    /** Read over Clean dark, dark half. */
    public static Result parse(String css) {
        return parse(css, DocLooks.cleanDark(), "css", "Theme", true);
    }

    private static void apply(DocLook st, Map<String, String> vars, Map<String, Map<String, String>> elem) {
        Values v = new Values(vars, elem);
        // body size first: em sizes below are relative to it
        Float bodyPx = length(v.first(v.var("--font-text-size"), v.el("body", "font-size"), v.el("p", "font-size")), 16f, 16f);
        float em = 16f;
        if (bodyPx != null && bodyPx >= 6f && bodyPx <= 96f) { st.bodyScale = bodyPx / 16f; em = bodyPx; }

        Integer c;
        if ((c = col(v.var("--background-primary"), v.el("body", "background-color"), v.el("body", "background"))) != null) st.background = c;
        if ((c = col(v.var("--text-normal"), v.el("body", "color"), v.el("p", "color"))) != null) { st.text = c; st.codeText = c; }
        if ((c = col(v.var("--text-muted"))) != null) { st.muted = c; st.checkbox = c; }
        if ((c = col(v.el("a", "color"), v.var("--link-color"), v.var("--text-accent"), v.var("--interactive-accent"))) != null) {
            st.link = c; st.checkboxOn = c; st.quoteBar = c;
        }
        if ((c = col(v.var("--h1-color"), v.var("--text-title-h1"), v.el("h1", "color"), v.var("--text-normal"))) != null) st.heading = c;
        if ((c = col(v.var("--code-background"), v.el("code", "background-color"), v.el("code", "background"),
                v.el("pre", "background-color"), v.el("pre", "background"))) != null) st.codeBg = c;
        if ((c = col(v.var("--code-normal"), v.el("code", "color"))) != null) st.codeText = c;
        if ((c = col(v.var("--blockquote-border-color"), v.el("blockquote", "border-left-color"), border(v.el("blockquote", "border-left")))) != null) st.quoteBar = c;
        if ((c = col(v.var("--blockquote-color"), v.el("blockquote", "color"))) != null) st.quoteText = c;
        if ((c = col(v.var("--hr-color"), v.el("hr", "border-color"), v.el("hr", "border-top-color"), border(v.el("hr", "border-top")),
                border(v.el("hr", "border")))) != null) st.rule = c;
        if ((c = col(v.var("--table-border-color"), v.el("table", "border-color"), v.el("td", "border-color"), v.el("th", "border-color"),
                border(v.el("td", "border")))) != null) st.tableLine = c;
        if ((c = col(v.var("--table-header-background"), v.el("th", "background-color"), v.el("th", "background"))) != null) st.tableHeaderBg = c;
        if ((c = col(v.var("--checkbox-color"))) != null) st.checkboxOn = c;

        for (int n = 1; n <= 6; n++) {
            Float px = length(v.first(v.var("--h" + n + "-size"), v.el("h" + n, "font-size")), em, 16f);
            if (px != null && px >= 4f && px <= 400f) st.headingScale[n - 1] = px / em;
        }
        Boolean w = weight(v.first(v.var("--h1-weight"), v.el("h1", "font-weight")));
        if (w != null) st.headingBold = w;
        Float lh = lineHeight(v.first(v.var("--line-height-normal"), v.el("body", "line-height"), v.el("p", "line-height")), em);
        if (lh != null && lh >= 0.9f && lh <= 3f) st.lineSpacing = lh / 1.17f;           // CSS line-height is over the em box; ours over ascent+descent (~1.17 em)
        String bodyFont = v.first(v.var("--font-text"), v.var("--font-text-theme"), v.el("body", "font-family"), v.el("p", "font-family"));
        if (bodyFont != null) st.bodyFace = family(bodyFont);
        String headFont = v.first(v.var("--h1-font"), v.el("h1", "font-family"));       // headings follow the text unless named
        if (headFont != null) st.headingFace = family(headFont);
        else if (bodyFont != null) st.headingFace = st.bodyFace;
    }

    private static final class Values {
        final Map<String, String> vars;
        final Map<String, Map<String, String>> elem;

        Values(Map<String, String> vars, Map<String, Map<String, String>> elem) {
            this.vars = vars;
            this.elem = elem;
        }

        String var(String name) {
            String raw = vars.get(name);
            return raw == null ? null : resolve(raw, vars, 0);
        }

        String el(String tag, String prop) {
            Map<String, String> m = elem.get(tag);
            String raw = m == null ? null : m.get(prop);
            return raw == null ? null : resolve(raw, vars, 0);
        }

        String first(String... tries) {
            for (String t : tries) if (t != null) return t;
            return null;
        }
    }

    private static final java.util.Set<String> TAGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "h1", "h2", "h3", "h4", "h5", "h6", "p", "a", "code", "pre", "blockquote", "hr", "table", "th", "td", "body"));

    private static final class Rule {
        final String[] selectors;
        final String body;

        Rule(String[] selectors, String body) {
            this.selectors = selectors;
            this.body = body;
        }
    }

    private static String stripComments(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", " ");
    }

    /** Top-level rules; at-rules are dropped and reported, except @media / @supports whose rules are read too. */
    private static List<Rule> rules(String src, List<String> refused, int depth) {
        List<Rule> out = new ArrayList<>();
        if (depth > 8) return out;
        int i = 0;
        while (i < src.length()) {
            int brace = src.indexOf('{', i);
            int semi = src.indexOf(';', i);
            if (semi >= i && semi < (brace < 0 ? src.length() : brace)) {               // a statement: @import, @charset, @namespace
                String stmt = src.substring(i, semi).trim();
                if (stmt.startsWith("@")) refused.add(cut(stmt, 80));
                i = semi + 1;
                continue;
            }
            if (brace < 0) break;
            String head = src.substring(i, brace).trim();
            int close = matching(src, brace);
            String body = src.substring(brace + 1, close < 0 ? src.length() : close);
            i = close < 0 ? src.length() : close + 1;
            String low = head.toLowerCase(Locale.ROOT);
            if (low.startsWith("@font-face")) refused.add("@font-face");
            else if (low.startsWith("@media") || low.startsWith("@supports")) out.addAll(rules(body, refused, depth + 1));
            else if (head.startsWith("@")) refused.add(cut(head, 80));
            else if (!head.isEmpty()) out.add(new Rule(head.split(","), body));
        }
        return out;
    }

    private static int matching(String s, int open) {
        int depth = 0;
        for (int k = open; k < s.length(); k++) {
            char ch = s.charAt(k);
            if (ch == '{') depth++;
            if (ch == '}' && --depth == 0) return k;
        }
        return -1;
    }

    private static final Pattern URL = Pattern.compile("url\\s*\\(", Pattern.CASE_INSENSITIVE);

    private static List<String[]> declarations(String body, List<String> refused) {
        List<String[]> out = new ArrayList<>();
        for (String d : body.split(";")) {
            int c = d.indexOf(':');
            if (c <= 0) continue;
            String k = d.substring(0, c).trim().toLowerCase(Locale.ROOT);
            String v = d.substring(c + 1).trim();
            if (v.endsWith("!important")) v = v.substring(0, v.length() - "!important".length()).trim();
            if (k.isEmpty() || v.isEmpty() || k.contains("{")) continue;
            if (URL.matcher(v).find() || v.toLowerCase(Locale.ROOT).contains("expression(")) {
                refused.add(k + ": " + cut(v, 60));
                continue;
            }
            out.add(new String[]{k, v});
        }
        return out;
    }

    private static final Pattern VAR = Pattern.compile("var\\(\\s*(--[A-Za-z0-9_-]+)\\s*(?:,\\s*([^)]*))?\\)");

    /** var(--x, fallback), a few levels deep (a loop resolves to nothing). */
    private static String resolve(String v, Map<String, String> vars, int depth) {
        if (depth > 8) return null;
        Matcher m = VAR.matcher(v);
        if (!m.find()) return v;
        String sub = null;
        String named = vars.get(m.group(1));
        if (named != null) sub = resolve(named, vars, depth + 1);
        if (sub == null && m.group(2) != null && !m.group(2).trim().isEmpty()) sub = resolve(m.group(2), vars, depth + 1);
        if (sub == null) return null;
        return resolve(v.substring(0, m.start()) + sub + v.substring(m.end()), vars, depth + 1);
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }

    // ── values ───────────────────────────────────────────────────────────────

    private static final Map<String, Integer> NAMED = new HashMap<>();
    static {
        Object[] kv = {"black", 0xFF000000, "white", 0xFFFFFFFF, "transparent", 0x00000000, "red", 0xFFFF0000, "green", 0xFF008000,
                "blue", 0xFF0000FF, "gray", 0xFF808080, "grey", 0xFF808080, "silver", 0xFFC0C0C0, "navy", 0xFF000080, "teal", 0xFF008080,
                "purple", 0xFF800080, "orange", 0xFFFFA500, "yellow", 0xFFFFFF00, "cyan", 0xFF00FFFF, "magenta", 0xFFFF00FF,
                "ivory", 0xFFFFFFF0, "beige", 0xFFF5F5DC, "wheat", 0xFFF5DEB3};
        for (int i = 0; i < kv.length; i += 2) NAMED.put((String) kv[i], (Integer) kv[i + 1]);
    }

    private static Integer col(String... tries) {
        for (String t : tries) {
            if (t == null) continue;
            Integer c = colour(t);
            if (c != null) return c;
        }
        return null;
    }

    private static final Pattern FN = Pattern.compile("^(rgba?|hsla?)\\(([^)]*)\\)$");

    /** #rgb, #rgba, #rrggbb, #rrggbbaa, rgb(a)(), hsl(a)(), the plain colour names; null for anything else. */
    public static Integer colour(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        Integer named = NAMED.get(s);
        if (named != null) return named;
        if (s.startsWith("#")) {
            String h = s.substring(1);
            if (!h.matches("[0-9a-f]+")) return null;
            switch (h.length()) {
                case 3: return argb(255, hx2(h.charAt(0)), hx2(h.charAt(1)), hx2(h.charAt(2)));
                case 4: return argb(hx2(h.charAt(3)), hx2(h.charAt(0)), hx2(h.charAt(1)), hx2(h.charAt(2)));
                case 6: return argb(255, hx(h, 0), hx(h, 2), hx(h, 4));
                case 8: return argb(hx(h, 6), hx(h, 0), hx(h, 2), hx(h, 4));
                default: return null;
            }
        }
        Matcher fn = FN.matcher(s);
        if (!fn.find()) return null;
        List<String> parts = new ArrayList<>();
        for (String p : fn.group(2).split("[,/\\s]+")) if (!p.isEmpty()) parts.add(p);
        if (parts.size() < 3) return null;
        Float a = parts.size() > 3 ? num(parts.get(3), 1f) : Float.valueOf(1f);
        if (a == null) return null;
        float alpha = Math.max(0f, Math.min(1f, a));
        if (fn.group(1).startsWith("rgb")) {
            Float r = num(parts.get(0), 255f), g = num(parts.get(1), 255f), b = num(parts.get(2), 255f);
            if (r == null || g == null || b == null) return null;
            return argb((int) (alpha * 255 + 0.5f), clamp255((int) (float) r), clamp255((int) (float) g), clamp255((int) (float) b));
        }
        String hs = parts.get(0).endsWith("deg") ? parts.get(0).substring(0, parts.get(0).length() - 3) : parts.get(0);
        Float hue = flt(hs), sat = num(parts.get(1), 1f), lig = num(parts.get(2), 1f);
        if (hue == null || sat == null || lig == null) return null;
        return hsl(hue, Math.max(0f, Math.min(1f, sat)), Math.max(0f, Math.min(1f, lig)), alpha);
    }

    private static int hx(String h, int at) { return Integer.parseInt(h.substring(at, at + 2), 16); }
    private static int hx2(char c) { return Integer.parseInt("" + c + c, 16); }
    private static int clamp255(int v) { return Math.max(0, Math.min(255, v)); }
    private static int argb(int a, int r, int g, int b) { return (a << 24) | (r << 16) | (g << 8) | b; }

    private static Float flt(String t) {
        try { return Float.parseFloat(t); } catch (NumberFormatException e) { return null; }
    }

    private static Float num(String t, float full) {
        if (t.endsWith("%")) {
            Float f = flt(t.substring(0, t.length() - 1));
            return f == null ? null : f / 100f * full;
        }
        return flt(t);
    }

    private static int hsl(float h, float s, float l, float a) {
        float c = (1 - Math.abs(2 * l - 1)) * s;
        float hp = ((h % 360 + 360) % 360) / 60f;
        float x = c * (1 - Math.abs(hp % 2 - 1));
        float r1, g1, b1;
        if (hp < 1) { r1 = c; g1 = x; b1 = 0; }
        else if (hp < 2) { r1 = x; g1 = c; b1 = 0; }
        else if (hp < 3) { r1 = 0; g1 = c; b1 = x; }
        else if (hp < 4) { r1 = 0; g1 = x; b1 = c; }
        else if (hp < 5) { r1 = x; g1 = 0; b1 = c; }
        else { r1 = c; g1 = 0; b1 = x; }
        float m = l - c / 2;
        return argb((int) (a * 255 + 0.5f), ch(r1 + m), ch(g1 + m), ch(b1 + m));
    }

    private static int ch(float v) { return clamp255((int) (v * 255 + 0.5f)); }

    private static String border(String shorthand) {
        if (shorthand == null) return null;
        for (String t : shorthand.trim().split("\\s+")) if (colour(t) != null) return t;
        return null;
    }

    private static final Pattern LEN = Pattern.compile("^(-?[0-9]*\\.?[0-9]+)(px|em|rem|%|pt)?$");

    /** px, em, rem, %, pt; {@code em} is the body size, {@code rem} the root's. */
    private static Float length(String raw, float em, float rem) {
        if (raw == null) return null;
        Matcher m = LEN.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if (!m.find()) return null;
        Float n = flt(m.group(1));
        if (n == null) return null;
        String u = m.group(2) == null ? "" : m.group(2);
        switch (u) {
            case "": case "px": return n;
            case "em": return n * em;
            case "rem": return n * rem;
            case "%": return n / 100f * em;
            case "pt": return n * 4f / 3f;
            default: return null;
        }
    }

    /** Line height as a multiple of the em: unitless, %, em or px. */
    private static Float lineHeight(String raw, float em) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("normal")) return 1.2f;
        Float plain = flt(s);
        if (plain != null) return plain;
        Float px = length(s, em, 16f);
        return px == null ? null : px / em;
    }

    private static Boolean weight(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.equals("bold") || s.equals("bolder")) return true;
        if (s.equals("normal") || s.equals("lighter")) return false;
        Float n = flt(s);
        return n == null ? null : n >= 600;
    }

    private static TextMeasurer.Face family(String raw) {
        for (String part : raw.toLowerCase(Locale.ROOT).split(",")) {
            String f = part.trim().replace("\"", "").replace("'", "");
            if (f.equals("monospace") || f.contains("mono") || f.contains("code") || f.contains("courier") || f.contains("consol")
                    || f.contains("menlo")) return TextMeasurer.Face.MONO;
            if (f.equals("serif") || f.contains("georgia") || f.contains("times") || f.contains("garamond") || f.contains("merriweather")
                    || f.contains("lora") || f.contains("baskerville") || f.contains("palatino") || (f.contains("serif") && !f.contains("sans")))
                return TextMeasurer.Face.SERIF;
            if (f.equals("sans-serif") || f.contains("sans") || f.contains("inter") || f.contains("helvetica") || f.contains("arial")
                    || f.contains("roboto") || f.contains("system-ui") || f.contains("-apple-system")) return TextMeasurer.Face.SANS;
        }
        return TextMeasurer.Face.SANS;
    }
}
