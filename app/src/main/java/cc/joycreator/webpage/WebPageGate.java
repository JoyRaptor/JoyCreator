package cc.joycreator.webpage;

import cc.joycreator.web.SafeFetch;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Everything a page being saved gets from the web goes through here, and from here through {@link SafeFetch}: the page
 * itself, then the pictures, styles and fonts it asks for, all within one allowance of bytes, pieces and time. Scripts,
 * frames, films, forms and the rest are never brought. One gate for one page. No Android.
 */
final class WebPageGate {

    static final long PAGE_BYTES = 4L << 20, PIECE_BYTES = 6L << 20, ALL_BYTES = 30L << 20;
    static final int MOST_PIECES = 150;
    static final long MOST_MS = 45_000L, PIECE_MS = 15_000L;

    /** Why a page was not saved. */
    enum Problem {
        NO_INTERNET, NOT_AN_ADDRESS, AT_HOME, UNPROTECTED, SIGN_IN, TOO_BIG, TOO_SLOW, SITE_ERROR, BUSY, NOT_A_PAGE,
        NOTHING_TO_READ, CRASHED, NO_ROOM, STOPPED
    }

    /** What the page's own rules may not loosen: no script, frame, form, film or connection; only looks. */
    static final String RULES = "default-src 'none'; img-src * data:; style-src * data: 'unsafe-inline'; font-src * data:; "
            + "script-src 'none'; connect-src 'none'; frame-src 'none'; object-src 'none'; media-src 'none'; worker-src 'none'; "
            + "manifest-src 'none'; form-action 'none'";

    private static final String[] PAGE = {"text/html", "application/xhtml+xml"};
    private static final String[] PIECES = {"image/*", "text/css", "font/*", "application/font-woff", "application/font-woff2",
            "application/x-font-woff", "application/x-font-ttf", "application/x-font-opentype", "application/vnd.ms-fontobject",
            "application/octet-stream"};

    /** The page, or why not. */
    static final class Page {
        final Problem problem;
        final String url, type;
        final Charset charset;
        final byte[] html;

        private Page(Problem problem, SafeFetch.Got g) {
            this.problem = problem;
            url = g == null ? null : g.url;
            type = g == null ? null : g.type;
            byte[] plain = g == null ? null : plain(g.bytes, g.charset);
            charset = plain != null ? StandardCharsets.UTF_8 : g == null ? null : g.charset;
            html = g == null ? null : clean(plain != null ? plain : g.bytes);
        }
    }

    static final class Piece {
        final String type;
        final Charset charset;
        final byte[] bytes;

        private Piece(SafeFetch.Got g) {
            type = g.type;
            charset = g.charset;
            bytes = g.bytes;
        }
    }

    interface Web { SafeFetch.Got get(SafeFetch.Ask ask); }

    private final Web web;
    private final long until;
    private final Set<SafeFetch.Ask> going = new HashSet<>();
    private long left = ALL_BYTES;
    private int pieces;
    private boolean stopped;

    WebPageGate(Web web) { this(web, MOST_MS); }

    WebPageGate(Web web, long ms) {
        this.web = web;
        until = System.nanoTime() + ms * 1_000_000L;
    }

    /** The page behind {@code link}. "example.com/a" without a beginning is taken as https. Waits. */
    Page page(String link) {
        String l = link.trim();
        if (!l.matches("(?s)[A-Za-z][A-Za-z0-9+.-]*:.*") || l.matches("(?s)[^/:]+\\.[^/:]+:\\d+(/.*)?")) l = "https://" + l;
        SafeFetch.Got g = bring(new SafeFetch.Ask(l).types(PAGE), PAGE_BYTES, MOST_MS);
        Problem p = problem(g);
        return new Page(p, p == null ? g : null);
    }

    /** A picture, style or font the page asks for; null when it may not have it or it is not there. Any thread; waits. */
    Piece piece(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        if (!u.startsWith("https:") && !u.startsWith("http:")) return null;
        synchronized (this) {
            if (++pieces > MOST_PIECES) return null;
        }
        SafeFetch.Got g = bring(new SafeFetch.Ask(url).types(PIECES), PIECE_BYTES, PIECE_MS);
        return g != null && g.answer == SafeFetch.Answer.OK ? new Piece(g) : null;
    }

    /** Null: the allowance is used up, or it was stopped. */
    private SafeFetch.Got bring(SafeFetch.Ask ask, long most, long ms) {
        synchronized (this) {
            long time = Math.min(ms, (until - System.nanoTime()) / 1_000_000L);
            if (stopped || time <= 0 || left <= 0) return null;
            ask.atMost(Math.min(most, left)).within(time);
            going.add(ask);
        }
        SafeFetch.Got g = web.get(ask);
        synchronized (this) {
            going.remove(ask);
            if (stopped) return null;
            if (g.answer != SafeFetch.Answer.OK) return g;
            if (g.bytes.length > left) return null;                          // others came in meanwhile
            left -= g.bytes.length;
            return g;
        }
    }

    /** Nothing on its way now. */
    synchronized boolean quiet() { return going.isEmpty(); }

    boolean outOfTime() { return System.nanoTime() >= until; }

    /** Ends what is on its way and brings nothing more. */
    void stop() {
        SafeFetch.Ask[] all;
        synchronized (this) {
            stopped = true;
            all = going.toArray(new SafeFetch.Ask[0]);
        }
        for (SafeFetch.Ask a : all) a.stop();
    }

    private Problem problem(SafeFetch.Got g) {
        if (g == null) {
            synchronized (this) { return stopped ? Problem.STOPPED : Problem.TOO_SLOW; }
        }
        switch (g.answer) {
            case OK: return null;
            case NO_INTERNET: return Problem.NO_INTERNET;
            case TOO_BIG: return Problem.TOO_BIG;
            case TOO_SLOW: return Problem.TOO_SLOW;
            case BUSY: return Problem.BUSY;
            case WRONG_TYPE: return Problem.NOT_A_PAGE;
            case STOPPED: return Problem.STOPPED;
            case REFUSED_ADDRESS:
                switch (g.refused) {
                    case HOME: return Problem.AT_HOME;
                    case SIGN_IN: return Problem.SIGN_IN;
                    case UNPROTECTED: return Problem.UNPROTECTED;
                    default: return Problem.NOT_AN_ADDRESS;
                }
            default: return g.status == 401 || g.status == 407 ? Problem.SIGN_IN : Problem.SITE_ERROR;
        }
    }

    /** What stands in the way once the page is laid out, or null. */
    static Problem problem(WebPageText t) {
        if (t == null) return Problem.NOTHING_TO_READ;
        int letters = t.letters();
        if (t.asksPassword && letters < 1200) return Problem.SIGN_IN;
        return letters < 40 ? Problem.NOTHING_TO_READ : null;
    }

    /** Sent with the page and every piece: no name looked up ahead of time; a font from another site may be used. */
    static Map<String, String> headers(boolean page) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("X-DNS-Prefetch-Control", "off");
        h.put("Referrer-Policy", "no-referrer");
        h.put("X-Content-Type-Options", "nosniff");
        if (page) h.put("Content-Security-Policy", RULES);
        else h.put("Access-Control-Allow-Origin", "*");
        return h;
    }

    private static final Pattern REL = Pattern.compile("[\\s\"'/]rel\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LETTERS_USED = Pattern.compile("http-equiv\\s*=\\s*[\"']?content-type[\"'\\s/>]", Pattern.CASE_INSENSITIVE);

    /**
     * The page without what reaches ahead or leads away: every {@code <link>} but plain style sheets, and every
     * {@code <meta http-equiv>} (a refresh, a cookie) but the one that says the letters used. Works on bytes, whatever the
     * letters are (UTF-16 through {@link #plain} first). {@link #RULES} and the WebView's closed network must hold even where this misses one.
     */
    static byte[] clean(byte[] html) {
        String s = new String(html, StandardCharsets.ISO_8859_1);
        StringBuilder out = new StringBuilder(s.length());
        int from = 0;
        for (int at = s.indexOf('<'); at >= 0; at = s.indexOf('<', at + 1)) {
            boolean link = s.regionMatches(true, at + 1, "link", 0, 4);
            if (!link && !s.regionMatches(true, at + 1, "meta", 0, 4)) continue;
            int end = s.indexOf('>', at);
            if (end < 0) end = s.length() - 1;
            String tag = s.substring(at, end + 1);
            boolean keep = link ? plainStyle(tag)
                    : !tag.toLowerCase(Locale.ROOT).contains("http-equiv") || LETTERS_USED.matcher(tag).find();
            if (!keep) {
                out.append(s, from, at);
                from = end + 1;
            }
            at = end;                                                        // a long tag is not looked through twice
        }
        return out.append(s, from, s.length()).toString().getBytes(StandardCharsets.ISO_8859_1);
    }

    /** A page in UTF-16, where {@link #clean} would see no tag, in UTF-8 instead; null for every other: their tags are plain bytes. */
    static byte[] plain(byte[] html, Charset said) {
        int a = html.length < 2 ? 0 : html[0] & 0xff, b = html.length < 2 ? 0 : html[1] & 0xff;
        boolean little = a == 0xff && b == 0xfe, big = a == 0xfe && b == 0xff;    // this mark counts for more than what the site says
        String name = said == null ? "" : said.name();
        if (!little && !big && !name.startsWith("UTF-16") && !name.startsWith("X-UTF-16") && !name.startsWith("x-UTF-16")) return null;
        int skip = little || big ? 2 : 0;
        return new String(html, skip, html.length - skip, big || !little && name.endsWith("BE") ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE)
                .getBytes(StandardCharsets.UTF_8);
    }

    /** One rel, and it says only "stylesheet". */
    private static boolean plainStyle(String tag) {
        Matcher m = REL.matcher(tag);
        if (!m.find()) return false;
        String rel = m.group(1).replaceAll("[\"']", "").replaceAll("/$", "").trim();
        return rel.equalsIgnoreCase("stylesheet") && !m.find();
    }
}
