package cc.joycreator.cards;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An HTML file somebody picked, as text for a card: its letters are right whatever program wrote it, and what it says about
 * its own letters agrees with how cards are saved (UTF-8). Or why it can't be used.
 */
public final class HtmlFile {

    public enum Trouble { EMPTY, TOO_BIG, NOT_TEXT, UNREADABLE }

    /** The box with a card's code gets slow with more, and a paste never brings more. */
    public static final int BOX_LIMIT = 1024 * 1024;
    /** A card of its own may hold large pictures; past this it is a film picked by mistake, and reading it would end the app. */
    public static final int CARD_LIMIT = 32 * 1024 * 1024;

    /** The names an old file can call its letters by that mean another set than Java's of the same name. */
    private static final String[][] MEANT = {
            {"iso-8859-1", "windows-1252"}, {"iso8859-1", "windows-1252"}, {"latin1", "windows-1252"}, {"us-ascii", "windows-1252"}, {"ascii", "windows-1252"},
            {"iso-8859-9", "windows-1254"}, {"shift_jis", "windows-31j"}, {"shift-jis", "windows-31j"}, {"sjis", "windows-31j"}, {"x-sjis", "windows-31j"},
            {"gb2312", "gb18030"}, {"gbk", "gb18030"}, {"euc-kr", "x-windows-949"}, {"ks_c_5601-1987", "x-windows-949"}};

    /** Where a page names its letters; a comment is stepped over. */
    private static final Pattern NAMED = Pattern.compile(
            "<!--.*?-->|<meta\\b[^>]*?\\bcharset\\s*=\\s*[\"']?\\s*([a-z0-9_:.\\-]+)|<\\?xml\\b[^>]*?\\bencoding\\s*=\\s*[\"']([a-z0-9_:.\\-]+)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern HEAD_ENDS = Pattern.compile("</head\\b|<body\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern[] OPENINGS = {Pattern.compile("<head(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE),
            Pattern.compile("<html(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE), Pattern.compile("<!doctype[^>]*>", Pattern.CASE_INSENSITIVE)};

    /** Null when there is trouble. */
    @Nullable public final String text;
    @Nullable public final Trouble trouble;

    private HtmlFile(@Nullable String text, @Nullable Trouble trouble) {
        this.text = text;
        this.trouble = trouble;
    }

    /**
     * What the phone's file chooser is asked for. Some file managers call an .html file something else, or nothing at all, so
     * every file can be chosen; what is in it decides.
     */
    @NonNull
    public static String[] types() { return new String[]{"text/html", "text/plain", "application/octet-stream", "*/*"}; }

    /** @param limit in bytes; no more than that is ever read */
    @NonNull
    public static HtmlFile read(@Nullable InputStream in, int limit) {
        if (in == null) return new HtmlFile(null, Trouble.UNREADABLE);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try {
            byte[] some = new byte[16 * 1024];
            for (int n; (n = in.read(some)) != -1; ) {
                if (all.size() + n > limit) return new HtmlFile(null, Trouble.TOO_BIG);
                all.write(some, 0, n);
            }
        } catch (IOException | RuntimeException e) {   // whoever keeps the file may throw anything
            return new HtmlFile(null, Trouble.UNREADABLE);
        }
        return of(all.toByteArray());
    }

    @NonNull
    static HtmlFile of(@NonNull byte[] b) {
        String s = decoded(b);
        if (s == null) return new HtmlFile(null, Trouble.NOT_TEXT);
        if (!s.isEmpty() && s.charAt(0) == '\uFEFF') s = s.substring(1);
        if (s.trim().isEmpty()) return new HtmlFile(null, Trouble.EMPTY);
        int odd = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 0) return new HtmlFile(null, Trouble.NOT_TEXT);
            if (c < ' ' && c != '\n' && c != '\r' && c != '\t' && c != '\f') odd++;
        }
        if (odd > s.length() / 100) return new HtmlFile(null, Trouble.NOT_TEXT);
        return new HtmlFile(saysUtf8(s.replace("\r\n", "\n").replace('\r', '\n')), null);
    }

    @Nullable
    private static String decoded(byte[] b) {
        int a = at(b, 0), c = at(b, 1);
        if (a == 0xef && c == 0xbb && at(b, 2) == 0xbf) return new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        if (a == 0xff && c == 0xfe) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        if (a == 0xfe && c == 0xff) return new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        // Two bytes a letter with nothing at the front to say so: every plain letter of the markup has an empty half.
        int look = Math.min(b.length, 1024) & ~1, first = 0, second = 0;
        for (int i = 0; i < look; i += 2) {
            if (b[i] == 0) first++;
            if (b[i + 1] == 0) second++;
        }
        if (second > look / 4 && first == 0) return new String(b, StandardCharsets.UTF_16LE);
        if (first > look / 4 && second == 0) return new String(b, StandardCharsets.UTF_16BE);
        if (first + second > 0) return null;

        Charset old = old(named(new String(b, StandardCharsets.ISO_8859_1)));
        if (old != null) return new String(b, old);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();   // this one throws at a wrong letter
        } catch (CharacterCodingException e) {
            return new String(b, charset("windows-1252", StandardCharsets.ISO_8859_1));   // what Windows writes when nobody chose
        }
    }

    private static int at(byte[] b, int i) { return i < b.length ? b[i] & 255 : -1; }

    /** The set an old file names; null for UTF-8, for none, and for a name nobody knows. */
    @Nullable
    private static Charset old(@Nullable String name) {
        if (name == null || name.startsWith("utf")) return null;   // a page that can be read as plain letters isn't UTF-16, whatever it says
        for (String[] m : MEANT) if (m[0].equals(name)) return charset(m[1], charset(name, null));
        return charset(name, null);
    }

    @Nullable
    private static Charset charset(String name, @Nullable Charset otherwise) {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException e) {
            return otherwise;
        }
    }

    @Nullable
    private static String named(String s) {
        Matcher m = NAMED.matcher(top(s));
        while (m.find()) {
            String n = m.group(1) != null ? m.group(1) : m.group(2);
            if (n != null) return n.toLowerCase(Locale.ROOT);
        }
        return null;
    }

    /** As far as a page can still say what its letters are. */
    private static String top(String s) {
        Matcher m = HEAD_ENDS.matcher(s);
        return m.find() ? s.substring(0, m.start()) : s.substring(0, Math.min(s.length(), 64 * 1024));
    }

    /** A card is saved as UTF-8, so the page must not name anything else. */
    private static String saysUtf8(String s) {
        String top = top(s);
        StringBuilder out = new StringBuilder(s.length() + 32);
        Matcher m = NAMED.matcher(top);
        int from = 0;
        boolean said = false;
        while (m.find()) {
            int g = m.group(1) != null ? 1 : m.group(2) != null ? 2 : 0;
            if (g == 0) continue;
            said |= g == 1;
            if (m.group(g).equalsIgnoreCase("utf-8")) continue;
            out.append(s, from, m.start(g)).append("utf-8");
            from = m.end(g);
        }
        s = out.append(s, from, s.length()).toString();
        if (said || plain(s)) return s;
        for (Pattern p : OPENINGS) {
            Matcher o = p.matcher(s);
            if (o.find()) return s.substring(0, o.end()) + "<meta charset=\"utf-8\">" + s.substring(o.end());
        }
        return "<meta charset=\"utf-8\">" + s;
    }

    private static boolean plain(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 126) return false;
        return true;
    }
}
