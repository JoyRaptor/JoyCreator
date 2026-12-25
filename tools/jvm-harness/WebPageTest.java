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
        String[][] tags = {
                {"<link rel=stylesheet href=a.css>", "stays"}, {"<LINK REL='StyleSheet' href=a.css/>", "stays"},
                {"<link rel=\"dns-prefetch\" href=//x>", ""}, {"<link rel=preconnect href=//x>", ""}, {"<link rel='prefetch stylesheet' href=x>", ""},
                {"<link rel=\"stylesheet dns&#45;prefetch\" href=x>", ""}, {"<link rel=stylesheet rel=preload href=x>", ""}, {"<link rel=icon href=x>", ""},
                {"<link href=x>", ""}, {"<meta http-equiv=refresh content='0;url=//x'>", ""}, {"<META HTTP-EQUIV=\"Set-Cookie\" content=a>", ""},
                {"<meta http-equiv=\"Content-Type\" content=\"text/html; charset=big5\">", "stays"}, {"<meta charset=utf-8>", "stays"}, {"<link rel=preload href=x", ""}};
        for (String[] t : tags) {
            String got = new String(WebPageGate.clean(("<p>\u00e9" + t[0] + "z").getBytes(StandardCharsets.ISO_8859_1)), StandardCharsets.ISO_8859_1);
            check(t[0], "<p>\u00e9" + (t[1].isEmpty() ? "" : t[0]) + (t[0].endsWith("x") ? "" : "z"), got);
        }
        String many = String.join("", Collections.nCopies(400_000, "<link "));
        long from = System.nanoTime();
        WebPageGate.clean(many.getBytes(StandardCharsets.ISO_8859_1));
        String trap = "<link rel=dns-prefetch href=//x.example.com><p>\u00e9";
        check("plain letters are left alone", null, WebPageGate.plain(trap.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
        check("nothing said, no mark", null, WebPageGate.plain(trap.getBytes(StandardCharsets.UTF_8), null));
        check("next to nothing", null, WebPageGate.plain(new byte[]{(byte) 0xff}, null));
        for (java.nio.charset.Charset c : new java.nio.charset.Charset[]{StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE}) {
            for (boolean mark : new boolean[]{false, true}) {
                byte[] b = WebPageGate.plain(((mark ? "\ufeff" : "") + trap).getBytes(c), mark ? StandardCharsets.UTF_8 : c);
                check(c + ", its mark " + mark + ": cleaned", "<p>\u00e9", b == null ? null : new String(WebPageGate.clean(b), StandardCharsets.UTF_8));
            }
        }
        check("a page made to be slow is read at once", true, System.nanoTime() - from < 2_000_000_000L);
        check("no scripts", true, WebPageGate.headers(true).get("Content-Security-Policy").contains("script-src 'none'"));
    }
}
