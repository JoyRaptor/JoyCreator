package cc.joycreator.library;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * A style as the project keeps it: nothing in it can ask for anything outside the file. It is read the way a browser
 * reads it (CSS Syntax 3), and only what is known to load nothing stays: the functions and rules listed here, and
 * pictures and fonts held inside the style itself. Anything else is left out, and a style with a quote or bracket that
 * doesn't close isn't taken at all, since what follows could be read two ways. Notes go: an address could stand in one.
 * {@code @keyframes} goes too: what moves by the clock flickers in a film, which is drawn moment by moment (SlideContract).
 */
public final class StyleCleaner {

    public static final class Cleaned {
        @NonNull public final String css;
        /** How many things were left out. */
        public final int leftOut;

        Cleaned(@NonNull String css, int leftOut) {
            this.css = css;
            this.leftOut = leftOut;
        }
    }

    private static final Set<String> RULES = set("media", "supports", "font-face", "layer",
            "container", "property", "font-feature-values", "page", "counter-style");

    private static final Set<String> FUNCTIONS = set(
            // choosing what the style is for
            "not", "is", "where", "has", "nth-child", "nth-last-child", "nth-of-type", "nth-last-of-type", "lang", "dir", "-webkit-any",
            // sums and values
            "calc", "min", "max", "clamp", "var", "env", "attr", "counter", "counters", "round", "mod", "rem", "abs", "sign", "sin", "cos",
            "tan", "asin", "acos", "atan", "atan2", "pow", "sqrt", "hypot", "log", "exp", "minmax", "repeat", "fit-content",
            // colours
            "rgb", "rgba", "hsl", "hsla", "hwb", "lab", "lch", "oklab", "oklch", "color", "color-mix", "light-dark",
            "linear-gradient", "radial-gradient", "conic-gradient", "repeating-linear-gradient", "repeating-radial-gradient",
            "repeating-conic-gradient", "-webkit-linear-gradient", "-webkit-radial-gradient", "-webkit-gradient", "from", "to", "color-stop",
            // moving and bending
            "matrix", "matrix3d", "perspective", "rotate", "rotate3d", "rotatex", "rotatey", "rotatez", "scale", "scale3d", "scalex",
            "scaley", "scalez", "skew", "skewx", "skewy", "translate", "translate3d", "translatex", "translatey", "translatez",
            "cubic-bezier", "steps", "linear", "path", "circle", "ellipse", "inset", "polygon", "rect", "xywh", "ray",
            // filters
            "blur", "brightness", "contrast", "drop-shadow", "grayscale", "hue-rotate", "invert", "opacity", "saturate", "sepia",
            // fonts
            "format", "local", "tech", "stylistic", "styleset", "character-variant", "swash", "ornaments", "annotation");

    private static final int DEEPEST = 60;

    private final String in;
    private final StringBuilder out = new StringBuilder();
    private int at, leftOut;

    private StyleCleaner(@NonNull String css) { in = css; }

    @NonNull
    private static Set<String> set(@NonNull String... s) { return new HashSet<>(Arrays.asList(s)); }

    @NonNull
    public static Cleaned clean(@NonNull String css) throws LibraryTrouble {
        // As a browser does before it reads: one kind of line end.
        StyleCleaner c = new StyleCleaner(css.replace("\r\n", "\n").replace('\r', '\n').replace('\f', '\n'));
        if (css.indexOf('\0') >= 0) throw broken();
        while (c.at < c.in.length()) c.one(0);
        return new Cleaned(c.out.toString(), c.leftOut);
    }

    @NonNull
    private static LibraryTrouble broken() { return new LibraryTrouble(LibraryTrouble.Kind.NOT_THAT_KIND); }

    /** The next piece: a word, a quoted piece, a bracket with all that is in it, or one sign. */
    private void one(int deep) throws LibraryTrouble {
        char c = in.charAt(at);
        if (in.startsWith("/*", at)) {
            int end = in.indexOf("*/", at + 2);
            if (end < 0) throw broken();
            at = end + 2;
            out.append(' ');   // a note parts two words
        } else if (c == '"' || c == '\'') {
            quoted();
        } else if (c == '@') {
            rule(deep);
        } else if (isWord(c) || c == '\\') {
            word(deep);
        } else if (c == '(' || c == '[' || c == '{') {
            bracket(deep);
        } else if (c == ')' || c == ']' || c == '}') {
            throw broken();
        } else {
            out.append(c);
            at++;
        }
    }

    private void bracket(int deep) throws LibraryTrouble {
        if (deep >= DEEPEST) throw broken();
        char open = in.charAt(at++), close = open == '(' ? ')' : open == '[' ? ']' : '}';
        out.append(open);
        while (true) {
            if (at >= in.length()) throw broken();
            if (in.charAt(at) == close) break;
            one(deep + 1);
        }
        out.append(close);
        at++;
    }

    private void rule(int deep) throws LibraryTrouble {
        int from = at++, kept = out.length(), left = leftOut;
        String name = name();
        if (RULES.contains(name)) {
            out.append(in, from, at);
            return;
        }
        // Not one of ours: all of it goes, up to its ";" or the end of its block. It is still read, so its end is the true one.
        while (at < in.length() && in.charAt(at) != ';' && in.charAt(at) != '}') {
            boolean block = in.charAt(at) == '{';
            one(deep + 1);
            if (block) break;
        }
        if (at < in.length() && in.charAt(at) == ';') at++;
        out.setLength(kept);
        leftOut = left + (name.equals("charset") ? 0 : 1);   // the copy is always UTF-8
    }

    private void word(int deep) throws LibraryTrouble {
        int from = at;
        String name = name();
        if (at >= in.length() || in.charAt(at) != '(') {
            out.append(in, from, at);
            return;
        }
        int kept = out.length(), left = leftOut;
        boolean stays;
        if (name.equals("url")) {
            stays = address(deep);
        } else {
            bracket(deep);
            stays = FUNCTIONS.contains(name);
        }
        if (stays) {
            out.insert(kept, name);   // in plain letters
        } else {
            out.setLength(kept);
            out.append("none");
            leftOut = left + 1;
        }
    }

    /** What stands in {@code url(...)}; whether it is held inside the style itself. */
    private boolean address(int deep) throws LibraryTrouble {
        int first = at + 1;
        while (first < in.length() && isSpace(in.charAt(first))) first++;
        if (first >= in.length()) throw broken();
        char q = in.charAt(first);
        int from = at;
        if (q == '"' || q == '\'') {
            bracket(deep);
            int end = in.indexOf(q, first + 1);
            String held = in.substring(first + 1, end);
            return isHeld(held) && held.indexOf('\\') < 0 && in.substring(end + 1, at - 1).trim().isEmpty();
        }
        // Bare: it ends at the first bracket, whatever else stands in it.
        at = first;
        while (true) {
            if (at >= in.length()) throw broken();
            char c = in.charAt(at);
            if (c == ')') break;
            at += c == '\\' ? 2 : 1;
        }
        String held = in.substring(first, at).trim();
        at++;
        out.append(in, from, at);
        return isHeld(held) && held.matches("[^\\s\"'(\\\\]*");
    }

    private static boolean isHeld(@NonNull String url) {
        return url.toLowerCase(Locale.ROOT).matches("(?s)data:(?:image/|font/|application/(?:x-)?font|application/octet-stream).*")
                && !LibraryCheck.moves(inside(url));
    }

    /** What a data: address holds. */
    @NonNull
    private static byte[] inside(@NonNull String url) {
        int comma = url.indexOf(',');
        if (comma < 0) return new byte[0];
        java.io.ByteArrayOutputStream plain = new java.io.ByteArrayOutputStream(), out = new java.io.ByteArrayOutputStream();
        for (int i = comma + 1; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '%' && i + 2 < url.length() && isHex(url.charAt(i + 1)) && isHex(url.charAt(i + 2))) {
                plain.write(Integer.parseInt(url.substring(i + 1, i + 3), 16));
                i += 2;
            } else {
                plain.write(c < 0x80 ? c : '?');
            }
        }
        if (!url.substring(0, comma).toLowerCase(Locale.ROOT).trim().endsWith("base64")) return plain.toByteArray();
        int bits = 0, n = 0;   // by hand: Android has java.util.Base64 only since 8
        for (byte b : plain.toByteArray()) {
            int v = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".indexOf(b);
            if (v < 0) continue;
            bits = bits << 6 | v;
            n += 6;
            if (n >= 8) out.write(bits >> (n -= 8));
        }
        return out.toByteArray();
    }

    /** The word here, as the browser reads it: small letters, those written in code too. */
    @NonNull
    private String name() throws LibraryTrouble {
        StringBuilder w = new StringBuilder();
        while (at < in.length()) {
            char c = in.charAt(at);
            if (isWord(c)) { w.append(c); at++; }
            else if (c == '\\') w.appendCodePoint(coded());
            else break;
        }
        return w.toString().toLowerCase(Locale.ROOT);
    }

    private int coded() throws LibraryTrouble {
        at++;
        if (at >= in.length() || in.charAt(at) == '\n') throw broken();
        int from = at;
        while (at < in.length() && at - from < 6 && isHex(in.charAt(at))) at++;
        if (at == from) {
            int c = in.codePointAt(at);
            at += Character.charCount(c);
            return c;
        }
        int c = Integer.parseInt(in.substring(from, at), 16);
        if (at < in.length() && isSpace(in.charAt(at))) at++;
        return c == 0 || !Character.isValidCodePoint(c) ? 0xfffd : c;
    }

    private void quoted() throws LibraryTrouble {
        int from = at;
        char q = in.charAt(at++);
        while (true) {
            if (at >= in.length() || in.charAt(at) == '\n') throw broken();
            char c = in.charAt(at);
            at += c == '\\' ? 2 : 1;
            if (c == q) break;
        }
        out.append(in, from, at);
    }

    private static boolean isSpace(char c) { return c == ' ' || c == '\t' || c == '\n'; }

    private static boolean isHex(char c) { return c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F'; }

    /** As CSS has it: plain letters and numbers, "-", "_", and everything past them. */
    private static boolean isWord(char c) {
        return c == '-' || c == '_' || c >= 0x80 || c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }
}
