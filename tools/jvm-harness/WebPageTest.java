package cc.joycreator.webpage;

import cc.joycreator.web.SafeFetch;
import cc.joycreator.web.TestWeb;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/** The saved web page without Android: its words, its file (cut off and altered too), its marker, and what the gate lets in. */
public final class WebPageTest {

    static int good, bad;

    static void check(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { good++; return; }
        bad++;
        System.out.println("FAILED " + what + ": wanted " + want + ", got " + got);
    }

    public static void main(String[] a) throws Exception {
        words();
        file();
        marker();
        gate();
        letters();
        hints();
        System.out.println("WebPageTest: " + good + " passed, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }

    static String word(String w, double x, double y, double wide) { return "\"" + w + "\"," + x + "," + y + "," + wide + ",20"; }

    static final String MEASURED = "{\"title\":\" The\\n sea \",\"w\":540,\"h\":3000,\"pw\":false,\"blocks\":["
            + "{\"l\":0,\"p\":[" + word("Dr.", 10, 200, 30) + "," + word(" Lee", 45, 200, 30) + "," + word(" swam.", 80, 200, 50) + ","
            + word(" She", 135, 200, 40) + "," + word(" came", 10, 225, 50) + "," + word(" back.", 65, 225, 50) + "]},"
            + "{\"l\":1,\"p\":[" + word("Title", 10, 100, 80) + "]},"
            + "{\"l\":0,\"p\":[" + word("Gone", 10, 9000, 80) + "]}]}";

    static void words() {
        WebPageText t = WebPageText.read(MEASURED, 1080, 4000);
        check("title on one line", "The sea", t.title);
        check("what is off the picture is left out", 2, t.passages.size());
        check("top to bottom", 1, t.passages.get(0).level);
        WebPageText.Passage p = t.passages.get(1);
        check("text", "Dr. Lee swam. She came back.", p.text);
        check("sentences", 2, p.sentences.size());
        check("a doctor's dot does not end one", "Dr. Lee swam.", p.words(p.sentences.get(0)));
        check("the second", "She came back.", p.words(p.sentences.get(1)));
        check("one line is one box, in picture px", "[20, 400, 240, 40]", Arrays.toString(p.sentences.get(0).boxes.get(0)));
        check("two lines are two", 2, p.sentences.get(1).boxes.size());
        check("the second line", "[20, 450, 210, 40]", Arrays.toString(p.sentences.get(1).boxes.get(1)));
        check("not json", null, WebPageText.read("nonsense", 1080, 4000));
        check("no size", null, WebPageText.read("{\"title\":\"\",\"w\":0,\"h\":5,\"pw\":false,\"blocks\":[]}", 1080, 4000));
        check("Hebrew runs right to left", true, new WebPageText.Passage(0, "\"\u05e9\u05dc\u05d5\u05dd", Collections.emptyList()).rtl());
        check("English does not", false, p.rtl());
        check("Chinese sentences", 2, WebPageText.cuts("\u4f60\u597d\u3002\u518d\u89c1\u3002").size());
        check("a sign-in page", WebPageGate.Problem.SIGN_IN, WebPageGate.problem(WebPageText.read(MEASURED.replace("\"pw\":false", "\"pw\":true"), 1080, 4000)));
        check("a page with next to no words", WebPageGate.Problem.NOTHING_TO_READ, WebPageGate.problem(t));
        check("nothing measured", WebPageGate.Problem.NOTHING_TO_READ, WebPageGate.problem((WebPageText) null));
    }

    static String why(File f) {
        try {
            WebPageFile p = new WebPageFile(f);
            for (int i = 0; i < p.strips(); i++) p.strip(i);
            return "read";
        } catch (WebPageFile.Unreadable e) {
            return e.why.name();
        } catch (Throwable e) {
            return e.toString();
        }
    }

    static byte[] sealed(byte[] all, int at, int value) {
        byte[] b = all.clone();
        int len = ByteBuffer.wrap(b, b.length - 16, 4).getInt(), head = b.length - 16 - len;
        ByteBuffer.wrap(b).putInt(head + at, value);
        CRC32 c = new CRC32();
        c.update(b, head, len);
        ByteBuffer.wrap(b).putInt(b.length - 12, (int) c.getValue());
        return b;
    }

    static void file() throws Exception {
        File dir = Files.createTempDirectory("webpage").toFile(), f = new File(dir, "a.joypage"), g = new File(dir, "b.joypage");
        WebPageText t = WebPageText.read(MEASURED, 1080, 4000);
        String secret = "https://www.example.com/a?token=SECRET";
        try (WebPageFile.Writer w = new WebPageFile.Writer(f)) {
            w.strip(new byte[]{1, 2, 3});
            w.strip(new byte[]{4});
            check("not there before it is whole", false, f.exists());
            w.finish(1500, true, 77L, t.title, secret, t.passages);
        }
        check("nothing else left", 1, dir.list().length);
        {
            WebPageFile p = new WebPageFile(f);
            check("sentences counted from the top", "She came back.", p.words(2));
            check("how many", 3, p.sentences());
            check("no such sentence", null, p.sentence(3));
            check("strips", 2, p.strips());
            check("last strip's height", 476, p.stripHeight(1));
            check("strip bytes", "[1, 2, 3]", Arrays.toString(p.strip(0)));
            check("title", "The sea", p.title);
            check("link kept", secret, p.link);
            check("credit shows the site only", "example.com", p.site());
            check("cut", true, p.cut);
            check("saved at", 77L, p.savedAt);
            check("words", "She came back.", p.passages.get(1).words(p.passages.get(1).sentences.get(1)));
            check("no link in its name", false, p.toString().contains("SECRET"));
        }
        try (WebPageFile.Writer w = new WebPageFile.Writer(g)) { w.strip(new byte[]{1}); }
        check("given up: nothing left", 1, dir.list().length);

        byte[] all = Files.readAllBytes(f.toPath());
        check("not there", "GONE", why(g));
        int wrong = 0;
        for (int n = 0; n < all.length; n++) {
            Files.write(g.toPath(), Arrays.copyOf(all, n));
            if (!why(g).equals("DAMAGED")) wrong++;
        }
        check("cut off anywhere", 0, wrong);
        for (int i = 0; i < all.length; i++) {
            byte[] b = all.clone();
            b[i] ^= 0x15;
            Files.write(g.toPath(), b);
            String y = why(g);
            if (!y.equals("DAMAGED") && !(y.equals("NEWER") && (i == 7 || i == all.length - 1))) wrong++;
        }
        check("any byte altered", 0, wrong);
        Files.write(g.toPath(), Arrays.copyOf(all, all.length + 5));
        check("more behind it", "DAMAGED", why(g));
        byte[] newer = all.clone();
        newer[7] = 2;
        Files.write(g.toPath(), newer);
        check("from a newer app", "NEWER", why(g));

        // altered by someone who also puts the checksum right: every number in turn, to the values that hurt
        int len = ByteBuffer.wrap(all, all.length - 16, 4).getInt();
        String odd = "";
        for (int at = 0; at + 4 <= len; at++) {
            for (int v : new int[]{-1, 0, Integer.MAX_VALUE, Integer.MIN_VALUE, 0x00FFFFFF, 45056, 5000}) {
                Files.write(g.toPath(), sealed(all, at, v));
                String y = why(g);
                if (!y.equals("DAMAGED") && !y.equals("read")) odd = y + " at " + at;
            }
        }
        check("numbers altered with a right checksum", "", odd);
        for (int[] hurt : new int[][]{{0, 0}, {0, -5}, {0, Integer.MAX_VALUE}, {16, Integer.MAX_VALUE}, {16, -1}, {16, 2}, {32, 400_000_000}}) {
            Files.write(g.toPath(), sealed(all, hurt[0], hurt[1]));
            check("number " + hurt[1] + " at " + hurt[0], "DAMAGED", why(g));
        }
        Random r = new Random(5);
        for (int k = 0; k < 3000; k++) {
            byte[] b = new byte[r.nextInt(400) + 24];
            r.nextBytes(b);
            System.arraycopy(all, 0, b, 0, 8);
            System.arraycopy(all, all.length - 8, b, b.length - 8, 8);
            Files.write(g.toPath(), b);
            if (!why(g).equals("DAMAGED")) wrong++;
        }
        check("noise", 0, wrong);
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
    }

    static void marker() {
        List<int[]> two = Arrays.asList(new int[]{100, 50, 200, 40}, new int[]{100, 100, 100, 40});
        check("nothing before it begins", 0, WebPageMark.at(two, false, 1000, 999).size());
        check("one line half way", 1, WebPageMark.at(two, false, 1000, 1350).size());
        check("half of all: 150 px of the first line", 250f, WebPageMark.at(two, false, 1000, 1350).get(0)[2]);
        check("from the right in Hebrew", 150f, WebPageMark.at(two, true, 1000, 1350).get(0)[0]);
        List<float[]> done = WebPageMark.at(two, false, 1000, 1700);
        check("both lines at the end", 2, done.size());
        check("whole", 200f, done.get(1)[2]);
        check("stays", 200f, WebPageMark.at(two, false, 1000, 99_000).get(1)[2]);
        check("a third of the way down", 1000f + 20f - 360f, WebPageMark.scrollTo(1000, 1040, 1000, 9000));
        check("not above the top", 0f, WebPageMark.scrollTo(10, 50, 1000, 9000));
        check("not past the end", 8000f, WebPageMark.scrollTo(8950, 8990, 1000, 9000));
        check("a page shorter than the window", 0f, WebPageMark.scrollTo(300, 340, 1000, 500));
    }

    /** Answers by path; counts who asked. */
    static final class Site implements AutoCloseable {
        final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());

        Site() throws Exception {
            Thread t = new Thread(() -> {
                while (!socket.isClosed()) {
                    try {
                        Socket s = socket.accept();
                        new Thread(() -> answer(s)).start();
                    } catch (Exception e) { return; }
                }
            });
            t.setDaemon(true);
            t.start();
        }

        String at(String path) { return "http://127.0.0.1:" + socket.getLocalPort() + path; }

        void answer(Socket s) {
            try (Socket open = s) {
                ByteArrayOutputStream head = new ByteArrayOutputStream();
                int c;
                while ((c = open.getInputStream().read()) >= 0) {
                    head.write(c);
                    if (head.toString("ISO-8859-1").endsWith("\r\n\r\n")) break;
                }
                String path = head.toString("ISO-8859-1").split(" ")[1];
                asked.add(path);
                String type = path.startsWith("/page") ? "text/html" : path.startsWith("/pic") ? "image/png" : path.startsWith("/style") ? "text/css"
                        : path.startsWith("/font") ? "font/woff2" : path.startsWith("/script") ? "text/javascript" : path.startsWith("/film") ? "video/mp4" : "text/plain";
                int size = path.contains("big") ? 5 << 20 : 100;
                if (path.contains("slow")) Thread.sleep(3000);
                String status = path.startsWith("/login") ? "401 No" : path.startsWith("/busy") ? "429 Wait" : path.startsWith("/gone") ? "404 No" : "200 OK";
                OutputStream o = open.getOutputStream();
                o.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + size + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                o.write(new byte[size]);
                o.flush();
            } catch (Exception ignored) { }
        }

        @Override public void close() throws Exception { socket.close(); }
    }

    static void gate() throws Exception {
        try (Site s = new Site(); Site other = new Site()) {
            WebPageGate.Web web = TestWeb.at(s.socket.getLocalPort());
            check("a page", null, new WebPageGate(web).page(s.at("/page")).problem);
            Object[][] no = {{"/pic", "NOT_A_PAGE"}, {"/login", "SIGN_IN"}, {"/busy", "BUSY"}, {"/gone", "SITE_ERROR"}, {"/pagebig", "TOO_BIG"}};
            for (Object[] n : no) check("page " + n[0], n[1], new WebPageGate(web).page(s.at((String) n[0])).problem);
            for (String l : new String[]{"file:///data/x", "content://a/b", "javascript:alert(1)", "data:text/html,hi", "ftp://a.com/", "intent://a", "about:blank", ""}) {
                check("refused " + l, "NOT_AN_ADDRESS", new WebPageGate(web).page(l).problem);
            }
            check("a name and password", "SIGN_IN", new WebPageGate(web).page("https://me:pw@example.com/").problem);
            check("at home", "AT_HOME", new WebPageGate(web).page(other.at("/page")).problem);
            check("too slow", "TOO_SLOW", new WebPageGate(web, 300).page(s.at("/pageslow")).problem);

            WebPageGate g = new WebPageGate(web);
            check("picture", true, g.piece(s.at("/pic")) != null);
            check("style", true, g.piece(s.at("/style")) != null);
            check("font", true, g.piece(s.at("/font")) != null);
            for (String p : new String[]{"/script", "/film", "/page", "/text", "/gone"}) check("not brought " + p, null, g.piece(s.at(p)));
            for (String u : new String[]{"file:///a.png", "content://a/b", "ftp://a/b", "blob:x", other.at("/pic")}) check("piece refused " + u.split(":")[0], null, g.piece(u));
            check("the other server was never reached", 0, other.asked.size());

            g = new WebPageGate(web);
            int got = 0;
            for (int i = 0; i < 8; i++) if (g.piece(s.at("/picbig" + i)) != null) got++;
            check("30 MB in all: six of 5 MB", 6, got);
            g = new WebPageGate(web);
            s.asked.clear();
            for (int i = 0; i < 155; i++) g.piece(s.at("/pic" + i));
            check("150 pieces and no more asked for", 150, s.asked.size());

            WebPageGate stop = new WebPageGate(web);
            Object[] end = new Object[1];
            Thread t = new Thread(() -> end[0] = stop.page(s.at("/pageslow")).problem);
            t.start();
            Thread.sleep(300);
            check("on its way", false, stop.quiet());
            long from = System.nanoTime();
            stop.stop();
            t.join(2000);
            check("stopped", "STOPPED", end[0]);
            check("at once", true, System.nanoTime() - from < 1_000_000_000L);
            check("quiet after", true, stop.quiet());
            check("nothing after a stop", null, stop.piece(s.at("/pic")));
        }
        check("no scripts", true, WebPageGate.headers(true).get("Content-Security-Policy").contains("script-src 'none'"));
    }

    private static String cleaned(String s) { return WebPageClean.tags(s, false); }

    /** Every way a page can say which letters it is in. The word is one that no wrong reading gives. */
    static void letters() throws Exception {
        String word = "\u0416\u0443\u043a";                                 // Cyrillic: other bytes in each of these
        java.nio.charset.Charset u8 = StandardCharsets.UTF_8, w51 = java.nio.charset.Charset.forName("windows-1251"), koi = java.nio.charset.Charset.forName("KOI8-R"),
                le = StandardCharsets.UTF_16LE, be = StandardCharsets.UTF_16BE;
        String meta = "<meta charset=%s><p>", old = "<meta http-equiv='Content-Type' content='text/html; charset=%s'><p>";
        Object[][] ways = {                                                  // what, the bytes' letters, header, before the word
                {"header", w51, w51, "<p>"}, {"header, utf-8", u8, u8, "<p>"}, {"header, utf-16le", le, le, "<p>"}, {"header, utf-16be", be, be, "<p>"},
                {"header says utf-16 and no more", le, StandardCharsets.UTF_16, "<p>"},
                {"mark, utf-8", u8, null, "\ufeff<p>"}, {"mark, utf-16le", le, null, "\ufeff<p>"}, {"mark, utf-16be", be, null, "\ufeff<p>"},
                {"mark against header", le, w51, "\ufeff<p>"}, {"mark against header and meta", u8, w51, "\ufeff" + String.format(meta, "koi8-r")},
                {"meta", w51, null, String.format(meta, "windows-1251")}, {"meta, quoted", koi, null, String.format(meta, "\" KOI8-R \"")},
                {"old meta", w51, null, String.format(old, "windows-1251")}, {"meta after a comment that names another", w51, null, "<!-- <meta charset=koi8-r> -->" + String.format(meta, "windows-1251")},
                {"header against meta: the header", w51, w51, String.format(meta, "koi8-r")}, {"header against old meta", koi, koi, String.format(old, "utf-8")},
                {"meta says utf-16 in plain bytes", u8, null, String.format(meta, "utf-16")},
                {"an unknown name, then a known one", w51, null, "<meta charset=nonsense-9>" + String.format(meta, "windows-1251")},
                {"an unknown name in utf-8", u8, null, String.format(meta, "nonsense-9")}, {"a name that is no name", u8, null, String.format(meta, "'!! ?'")},
                {"nothing said, utf-8", u8, null, "<p>"}};
        for (Object[] w : ways) {
            byte[] b = (w[3] + "<link rel=dns-prefetch href=//x.example.com>" + word + "</p>").getBytes((java.nio.charset.Charset) w[1]);
            byte[] out = new WebPageClean(b, (java.nio.charset.Charset) w[2], "text/html").bytes;
            String got = new String(out, u8);
            check(w[0] + ": the word", true, got.contains(word));
            check(w[0] + ": the hint", false, got.contains("dns-prefetch"));
            check(w[0] + ": ours is utf-8, with its mark, and names no other letters", true, out[0] == (byte) 0xef && out[1] == (byte) 0xbb && !got.toLowerCase().contains("charset"));
        }
        check("nothing said, not utf-8: western", true, new String(new WebPageClean("<p>caf\u00e9 \u201cyes\u201d".getBytes("windows-1252"), null, "text/html").bytes, u8).contains("caf\u00e9 \u201cyes\u201d"));
        check("the narrow name, the wide letters", true, new String(new WebPageClean("<p>\u201cyes\u201d".getBytes("windows-1252"), StandardCharsets.ISO_8859_1, "text/html").bytes, u8).contains("\u201cyes\u201d"));
        check("an empty page", 3, new WebPageClean(new byte[0], null, "text/html").bytes.length);
        check("one byte", true, new WebPageClean(new byte[]{(byte) 0xff}, null, "text/html").bytes.length > 3);
        WebPageClean x = new WebPageClean(("<?xml version='1.0' encoding='windows-1251'?><html><h:link rel='preload' href='a'/>" + word + "</html>").getBytes(w51), null, "application/xhtml+xml");
        check("strict: its own word for its letters", "\ufeff<html><h:link/>" + word + "</html>", new String(x.bytes, u8));
        check("strict stays strict", "application/xhtml+xml", x.type);
        x = new WebPageClean("<!DOCTYPE html [<!ENTITY a \"&#60;link rel='preload' href='a'/>\">]><html>&a;</html>".getBytes(u8), null, "application/xhtml+xml");
        check("strict with words that stand for tags: read as an ordinary page", "text/html", x.type);
    }

    private static final int I = java.util.regex.Pattern.CASE_INSENSITIVE;
    static final java.util.regex.Pattern ANY = java.util.regex.Pattern.compile("<(?![_!?])(?:[^\\s<>/]*:)?(?:link|meta|script|iframe|frame|object|embed|portal|fencedframe)(?=[\\s/>])", I);
    static final java.util.regex.Pattern OURS = java.util.regex.Pattern.compile("<(?:[^\\s<>/]*:)?(?:link(?: rel=\"stylesheet\" href=\"[^\"<>]*\"(?: media=\"[^\"<>]*\")?(?: type=\"[^\"<>]*\")?)?"
            + "|meta(?: name=\"viewport\"(?: content=\"[^\"<>]*\")?)?|script type=\"none\"|(?:iframe|frame|object|embed|portal|fencedframe)(?: (?:id|class|style|width|height)=\"[^\"<>]*\")*)/?>", I);

    /** Every one of these, wherever it stands, is one that WebPageClean wrote. */
    static String notOurs(String s) {
        java.util.regex.Matcher a = ANY.matcher(s), o = OURS.matcher(s);
        while (a.find()) if (!o.find(a.start()) || o.start() != a.start()) return s.substring(a.start(), Math.min(s.length(), a.start() + 80));
        return null;
    }

    static void hints() {
        String[][] tags = {                                                  // what comes in, what goes out
                {"<link rel=stylesheet href=a.css>", "<link rel=\"stylesheet\" href=\"a.css\">"},
                {"<LINK HREF='a.css?a=1&amp;b=2' REL=' StyleSheet ' media=print title=x crossorigin>", "<LINK rel=\"stylesheet\" href=\"a.css?a=1&amp;b=2\" media=\"print\">"},
                {"<link rel=\"dns-prefetch\" href=//x>", "<link>"}, {"<link rel=preconnect href=//x>", "<link>"}, {"<link rel=prefetch href=//x>", "<link>"},
                {"<link rel=preload as=style href=//x>", "<link>"}, {"<link rel=modulepreload href=//x>", "<link>"}, {"<link rel=prerender href=//x>", "<link>"},
                {"<link rel=icon href=x>", "<link>"}, {"<link rel=manifest href=x>", "<link>"}, {"<link href=x>", "<link>"}, {"<link/rel=preload/href=x>", "<link>"},
                {"<link rel='prefetch stylesheet' href=x>", "<link>"}, {"<link rel=\"stylesheet dns&#45;prefetch\" href=x>", "<link>"},
                {"<link rel=stylesheet rel=preload href=x>", "<link rel=\"stylesheet\" href=\"x\">"}, {"<link rel=preload rel=stylesheet href=x>", "<link>"},
                {"<link title=\"rel=stylesheet >\" rel=dns-prefetch href=//x>", "<link>"}, {"<link rel=\"stylesheet\" href='\"><link rel=preload href=x>'>", "<link rel=\"stylesheet\" href=\"&quot;&gt;&lt;link rel=preload href=x&gt;\">"},
                {"<li<link>nk rel=dns-prefetch href=//x>", "<li&lt;link>nk rel=dns-prefetch href=//x>"}, {"<<!-- -->link rel=preload href=x>", "<<!---->link rel=preload href=x>"},
                {"<svg:link rel=preload href=x />", "<svg:link/>"}, {"<!-- <link rel=preload href=x> -->", "<!---->"},
                {"<p title='<link rel=preload href=x>'>", "<p title='&lt;link rel=preload href=x>'>"}, {"<svg><style><link rel=preload href=x></style></svg>", "<svg><style><_link rel=preload href=x></style></svg>"},
                {"<meta http-equiv=refresh content='0;url=//x'>", "<meta>"}, {"<META HTTP-EQUIV=\"Set-Cookie\" content=a>", "<META>"}, {"<meta http-equiv=x-dns-prefetch-control content=on>", "<meta>"},
                {"<meta name=viewport content='width=device-width'>", "<meta name=\"viewport\" content=\"width=device-width\">"}, {"<meta name=viewport http-equiv=refresh content='0;url=//x'>", "<meta>"},
                {"<meta charset=big5>", "<meta>"}, {"<meta name=referrer content=unsafe-url>", "<meta>"},
                {"<script src=//x></script>", "<script type=\"none\"></script>"}, {"<script type=speculationrules>{\"prefetch\":[{\"urls\":[\"//x\"]}]}</script>", "<script type=\"none\"></script>"},
                {"<script>document.write('<link rel=preload href=x>')</script>", "<script type=\"none\"></script>"},
                {"<iframe srcdoc=\"&lt;link rel=dns-prefetch href=//x&gt;\" src=//x width=300 loading=lazy>old</iframe>", "<iframe width=\"300\"></iframe>"},
                {"<object data=//x width=9>words</object>", "<object width=\"9\">words</object>"}, {"<embed src=//x>", "<embed>"}, {"<frame src=//x>", "<frame>"},
                {"<body class='a b' onload=\"go('x')\" ONPAGESHOW=go()>", "<body class=\"a b\">"}, {"<img src=a.png/onerror=go()>", "<img src=a.png/onerror=go()>"}, {"<img src='a.png'/onerror=go()>", "<img src=\"a.png\">"},
                {"<p class=one two=\"on='x'\">", "<p class=one two=\"on='x'\">"},
                {"<style>a{background:url('data:image/svg+xml,<svg></svg>')}</style>", "<style>a{background:url('data:image/svg+xml,<svg></svg>')}</style>"},
                {"<p>1 < 2 and a <b class='x>y'>word</b></p>", "<p>1 < 2 and a <b class='x>y'>word</b></p>"}};
        for (String[] t : tags) {
            String got = cleaned("<p>\u00e9" + t[0] + "z");
            check(t[0], "<p>\u00e9" + t[1] + "z", got);
            check("again changes nothing: " + t[0], got, cleaned(got));
        }
        check("strict: any beginning of a name", "<_a:link/><\u00e9:link/>", WebPageClean.tags("<_a:link rel='preload' href='x'/><\u00e9:link rel='preload' href='x'/>", true));
        check("a page that ends inside a hint", "<p>", cleaned("<p><link rel=preload href=x"));
        check("a page that ends inside a quote", "<p>", cleaned("<p><link rel=preload href=\"x>"));

        // the tricks above, whole and in pieces, in every order
        List<String> parts = new ArrayList<>(Arrays.asList("<", ">", "/", "\"", "'", "=", " ", "\n", "\f", "link", "LiNk", "meta", "script", "iframe", "frame", "object", "style", "title", "svg", "a", "x:", "</", "<!--", "-->",
                "--!>", "--", "!", "<![CDATA[", "]]>", " rel=", "stylesheet", "preload", "dns-prefetch", " href=", "//x", " name=viewport", " http-equiv=refresh", " content=", " srcdoc=", " onload=", " onerror=go()", "<link ",
                "<meta ", "<script>", "</script>", "<style>", "</style>", "<textarea>", "</textarea>", "<noscript>", "&lt;", "\u0000"));
        for (String[] t : tags) parts.add(t[0]);
        java.util.Random r = new java.util.Random(120);
        String wrong = null, acts = null;
        int kept = 0;
        for (int i = 0; i < 300_000 && wrong == null && acts == null; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = r.nextInt(12); k >= 0; k--) b.append(parts.get(r.nextInt(parts.size())));
            for (boolean xml : new boolean[]{false, true}) {
                String out = WebPageClean.tags(b.toString(), xml), no = notOurs(out);
                if (out.contains("rel=\"stylesheet\" href=")) kept++;
                if (no != null) wrong = no + " from " + b;
                // read once more from the start, there is nothing left to take out, no handler either
                if (!out.equals(WebPageClean.tags(out, xml))) acts = out + " from " + b;
            }
        }
        check("300,000 pages of the tricks mixed: no link, meta, script, frame or embedded thing but ours", null, wrong);
        check("and a second reading finds no handler or anything else to take out", null, acts);
        check("style sheets were among them: " + kept, true, kept > 1000);
        check("the check itself can fail", true, notOurs("<p><link rel=\"preload\" href=\"x\">") != null && notOurs("<iframe src=\"x\">") != null);

        for (String one : new String[]{"<link ", "<link>", "<!---->", "<!--", "<style>", "<script>", "</", "<a<", "<a title='", "<a title='x'>", "--", "<x:", "<a onx=1>", " on=", "<a on"}) {
            long from = System.nanoTime();
            cleaned(String.join("", Collections.nCopies((4 << 20) / one.length(), one)));
            check("4 MB of " + one + " read at once", true, System.nanoTime() - from < 3_000_000_000L);
        }
        for (boolean page : new boolean[]{true, false}) {
            java.util.Map<String, String> h = WebPageGate.headers(page);
            check("no names looked up ahead", "off", h.get("X-DNS-Prefetch-Control"));
            check("nothing kept", "no-store", h.get("Cache-Control"));
            check("no Link, no cookie, no refresh", false, h.containsKey("Link") || h.containsKey("Set-Cookie") || h.containsKey("Refresh"));
        }
    }
}
