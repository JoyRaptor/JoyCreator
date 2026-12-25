package cc.joycreator.webpage;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A page as it is handed to the WebView: first read into letters, the way a browser would, then written anew in UTF-8.
 *
 * <p>The real protection is elsewhere: the WebView's own network is blocked, its page scripts are off by
 * {@link WebPageGate#RULES}, sent with the page, and all it asks for goes through {@link WebPageGate}. Those must hold even
 * for a page that never came through here. This is the second one, for what a WebView may do without asking anybody.</p>
 *
 * <p>Tags are not cut out of the text (what stood round one could then join into another) but written anew: every link,
 * meta, script, frame and embedded thing in what comes out was written here, and of them only a plain style sheet and the
 * viewport keep anything. So no hint to look ahead (dns-prefetch, preconnect, prefetch, preload, modulepreload,
 * speculation rules), no refresh, no cookie, no script and no handler ({@code onload} and its kind) is left. No Android.</p>
 */
final class WebPageClean {

    /** The page in UTF-8, behind the mark that counts for more than anything a page says about its letters. */
    final byte[] bytes;
    final String type;

    WebPageClean(byte[] html, Charset said, String type) {
        boolean strict = "application/xhtml+xml".equals(type);
        String s = read(html, said, strict);
        if (strict && s.contains("<!ENTITY")) strict = false;                // words that stand for tags: only the strict reading has them
        if (strict) s = XML_FIRST.matcher(s).replaceFirst("");               // it names the old letters
        this.type = strict ? type : "text/html";
        bytes = (MARK + tags(s, strict)).getBytes(StandardCharsets.UTF_8);
    }

    // ---- letters

    private static final char MARK = '\ufeff';
    private static final int LOOKED = 1024;                                  // how far a browser looks for the letters' name
    private static final Pattern XML_FIRST = Pattern.compile("^\\s*<\\?xml[^>]*>");
    private static final Pattern XML_SAYS = Pattern.compile("^\\s*<\\?xml[^>]*?encoding\\s*=\\s*[\"']([^\"'>]+)[\"']");
    private static final Pattern IN_CONTENT = Pattern.compile("charset\\s*=\\s*[\"']?\\s*([^\\s;\"']+)", Pattern.CASE_INSENSITIVE);

    /** Its mark, then what the site said, then what the page says, then UTF-8 if it is that, then what most old pages are in. */
    static String read(byte[] b, Charset said, boolean xml) {
        int a0 = b.length > 0 ? b[0] & 0xff : -1, a1 = b.length > 1 ? b[1] & 0xff : -1, a2 = b.length > 2 ? b[2] & 0xff : -1;
        if (a0 == 0xef && a1 == 0xbb && a2 == 0xbf) return in(b, 3, StandardCharsets.UTF_8);
        if (a0 == 0xff && a1 == 0xfe) return in(b, 2, StandardCharsets.UTF_16LE);
        if (a0 == 0xfe && a1 == 0xff) return in(b, 2, StandardCharsets.UTF_16BE);
        if (said != null) return in(b, 0, usual(said));
        Charset own = named(new String(b, 0, Math.min(LOOKED, b.length), StandardCharsets.ISO_8859_1), xml);
        if (own != null) return in(b, 0, own);
        return in(b, 0, xml || isUtf8(b) ? StandardCharsets.UTF_8 : known("windows-1252", StandardCharsets.ISO_8859_1));
    }

    private static String in(byte[] b, int from, Charset c) {
        return c.decode(ByteBuffer.wrap(b, from, b.length - from)).toString();
    }

    /** What the page's own beginning says, or null; a name nobody knows counts as nothing said. */
    private static Charset named(String start, boolean xml) {
        if (xml) {
            Matcher x = XML_SAYS.matcher(start);
            return x.find() ? own(x.group(1)) : null;
        }
        for (int at = start.indexOf('<'); at >= 0; at = start.indexOf('<', at)) {
            if (start.startsWith("<!--", at)) {
                at = commentEnd(start, at);
                continue;
            }
            int n = nameEnd(start, at + 1);
            if (!start.substring(at + 1, n).equalsIgnoreCase("meta")) { at++; continue; }
            Tag t = new Tag(start, n);
            String name = t.has.get("charset");
            if (name == null && t.is("http-equiv", "content-type") && t.has.get("content") != null) {
                Matcher m = IN_CONTENT.matcher(t.has.get("content"));
                if (m.find()) name = m.group(1);
            }
            Charset c = name == null ? null : own(name);
            if (c != null) return c;
            at = t.end;
        }
        return null;
    }

    /** The page's own word for its letters, read as plain bytes, so UTF-16 cannot be true. */
    private static Charset own(String name) {
        try {
            Charset c = usual(Charset.forName(name.trim()));
            return c.name().startsWith("UTF-16") ? StandardCharsets.UTF_8 : c;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Pages say the narrow name and use the wide letters; browsers read them so. */
    private static Charset usual(Charset c) {
        switch (c.name().toUpperCase(Locale.ROOT)) {
            case "ISO-8859-1": case "US-ASCII": return known("windows-1252", c);
            case "ISO-8859-9": return known("windows-1254", c);
            case "ISO-8859-11": case "TIS-620": return known("windows-874", known("x-windows-874", c));
            case "SHIFT_JIS": return known("windows-31j", c);
            case "EUC-KR": return known("x-windows-949", known("windows-949", c));
            case "GB2312": case "GBK": return known("GB18030", c);
            case "BIG5": return known("Big5-HKSCS", c);
            case "UTF-16": return StandardCharsets.UTF_16LE;
            default: return c;
        }
    }

    private static Charset known(String name, Charset or) {
        try { return Charset.forName(name); } catch (IllegalArgumentException e) { return or; }
    }

    private static boolean isUtf8(byte[] b) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    // ---- tags

    /** One tag's own words, read as a browser reads them: quotes hold a {@code >}, the first of two equal names counts. */
    private static final class Tag {
        final Map<String, String> has = new LinkedHashMap<>();
        final int end;                                                       // just past its '>', or the page's end
        final boolean closed, self;
        boolean handler;                                                     // it has an onload or the like

        Tag(String s, int i) {
            int n = s.length();
            boolean slash = false, shut = false;
            while (i < n) {
                char c = s.charAt(i);
                if (c == '>') { i++; shut = true; break; }
                if (c == '/' || space(c)) { slash = c == '/'; i++; continue; }
                slash = false;
                int from = i++;
                while (i < n && !space(c = s.charAt(i)) && c != '/' && c != '>' && c != '=') i++;
                String name = s.substring(from, i).toLowerCase(Locale.ROOT), value = "";
                int k = i;
                while (k < n && space(s.charAt(k))) k++;
                if (k < n && s.charAt(k) == '=') {
                    i = k + 1;
                    while (i < n && space(s.charAt(i))) i++;
                    if (i < n && (s.charAt(i) == '"' || s.charAt(i) == '\'')) {
                        int to = s.indexOf(s.charAt(i), i + 1);
                        if (to < 0) { i = n; break; }
                        value = s.substring(i + 1, to);
                        i = to + 1;
                    } else {
                        from = i;
                        while (i < n && !space(c = s.charAt(i)) && c != '>') i++;
                        value = s.substring(from, i);
                    }
                }
                if (!has.containsKey(name)) has.put(name, value);
                handler |= name.startsWith("on");
            }
            end = i;
            closed = shut;
            self = slash;
        }

        boolean is(String name, String value) {
            String v = has.get(name);
            return v != null && v.trim().equalsIgnoreCase(value);
        }
    }

    private static boolean space(char c) { return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f'; }

    private static int nameEnd(String s, int i) {
        while (i < s.length() && !space(s.charAt(i)) && s.charAt(i) != '/' && s.charAt(i) != '>') i++;
        return i;
    }

    /** "svg:link" is a link too. */
    private static String bare(String name) { return name.substring(name.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT); }

    /** One of these inside another tag's words, or where only words stand: it must be none, however it is read. */
    private static final Pattern LOOSE = Pattern.compile("<(?!_)(?=(?:[^\\s<>/]{1,40}:)?(?:link|meta|script|iframe|frame|object|embed|portal|fencedframe))", Pattern.CASE_INSENSITIVE);

    private static final Pattern PLAIN_NAME = Pattern.compile("[a-z_:][a-z0-9_:.-]*");

    static String tags(String s, boolean xml) {
        StringBuilder out = new StringBuilder(s.length() + 256);
        int from = 0;                                                        // what is before it is written
        for (int at = s.indexOf('<'); at >= 0; at = s.indexOf('<', at)) {
            char c = at + 1 < s.length() ? s.charAt(at + 1) : ' ';
            boolean comment = s.startsWith("<!--", at);
            boolean tag = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || xml && !space(c) && "!?/<>".indexOf(c) < 0;   // a strict name may begin otherwise
            if (!comment && !tag) {
                at++;
                continue;
            }
            out.append(s, from, at);
            if (comment) {
                out.append("<!---->");                                       // something stays, so that what stood round it is not joined
                from = at = commentEnd(s, at);
                continue;
            }
            int n = nameEnd(s, at + 1);
            String full = s.substring(at + 1, n), name = bare(full), shut;
            Tag t = new Tag(s, n);
            if (!t.closed) { from = s.length(); break; }                     // the page ends inside it: a browser shows nothing of it
            shut = t.self ? "/>" : ">";
            from = at = t.end;
            switch (name) {
                case "link":
                    out.append('<').append(full);
                    if (t.is("rel", "stylesheet") && t.has.containsKey("href") && !t.has.containsKey("disabled")) {
                        out.append(" rel=\"stylesheet\"");
                        put(out, t, "href", "media", "type");
                    }
                    out.append(shut);
                    break;
                case "meta":
                    out.append('<').append(full);
                    if (t.is("name", "viewport") && !t.has.containsKey("http-equiv")) {
                        out.append(" name=\"viewport\"");
                        put(out, t, "content");
                    }
                    out.append(shut);
                    break;
                case "script":
                case "iframe":
                    out.append('<').append(full);
                    if (name.equals("script")) out.append(" type=\"none\"");
                    else put(out, t, "id", "class", "style", "width", "height");
                    out.append(shut);
                    if (!xml || !t.self) from = at = contentEnd(s, at, name);  // what is in it is left out
                    break;
                case "frame": case "object": case "embed": case "portal": case "fencedframe":
                    out.append('<').append(full);
                    put(out, t, "id", "class", "style", "width", "height");
                    out.append(shut);                                        // an object's words for when it cannot be shown stay
                    break;
                default:
                    if (t.handler) {
                        out.append('<').append(LOOSE.matcher(full).replaceAll("&lt;"));
                        for (String a : t.has.keySet()) if (!a.startsWith("on") && PLAIN_NAME.matcher(a).matches()) put(out, t, a);
                        out.append(shut);
                    } else {
                        out.append('<').append(LOOSE.matcher(s.substring(n - full.length(), t.end)).replaceAll("&lt;"));
                    }
                    if (!xml && wordsOnly(name)) {
                        int end = contentEnd(s, at, name);
                        out.append(LOOSE.matcher(s.substring(at, end)).replaceAll("<_"));
                        from = at = end;
                    }
            }
        }
        return out.append(s, from, s.length()).toString();
    }

    private static boolean wordsOnly(String name) {
        switch (name) {
            case "style": case "textarea": case "title": case "xmp": case "noscript": case "noembed": case "noframes": return true;
            default: return false;
        }
    }

    private static void put(StringBuilder out, Tag t, String... names) {
        for (String a : names) {
            String v = t.has.get(a);
            if (v != null) out.append(' ').append(a).append("=\"").append(v.replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")).append('"');
        }
    }

    /** Just past the comment that begins at {@code at}, or the page's end. */
    private static int commentEnd(String s, int at) {
        if (s.startsWith("<!-->", at)) return at + 5;
        if (s.startsWith("<!--->", at)) return at + 6;
        for (int i = s.indexOf("--", at + 4); i >= 0; i = s.indexOf("--", i + 1)) {
            if (s.startsWith(">", i + 2)) return i + 3;
            if (s.startsWith("!>", i + 2)) return i + 4;
        }
        return s.length();
    }

    /** Where {@code </name} begins, or the page's end. */
    private static int contentEnd(String s, int from, String name) {
        for (int i = s.indexOf("</", from); i >= 0; i = s.indexOf("</", i + 2)) {
            if (bare(s.substring(i + 2, nameEnd(s, i + 2))).equals(name)) return i;
        }
        return s.length();
    }
}
