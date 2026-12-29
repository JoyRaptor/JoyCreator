package cc.joycreator.web;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import cc.joycreator.web.SafeFetch.Answer;
import cc.joycreator.web.SafeFetch.Ask;
import cc.joycreator.web.SafeFetch.Got;
import cc.joycreator.web.SafeFetch.Refused;
import okhttp3.HttpUrl;

/** The one web fetcher, against servers this test runs itself. See run-safefetch.sh. */
public final class SafeFetchTest {

    static int pass, fail;

    static void check(String what, boolean ok) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    static void check(String what, Object want, Object got) {
        check(what + (want.equals(got) ? "" : ": wanted " + want + ", got " + got), want.equals(got));
    }

    interface Page { void answer(String path, OutputStream out) throws Exception; }

    /** A small web server that writes down what it is asked. */
    static final class Server {
        final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());

        Server(Page page) throws Exception {
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        Socket s = socket.accept();
                        Thread one = new Thread(() -> serve(s, page));
                        one.setDaemon(true);
                        one.start();
                    } catch (Exception e) { return; }
                }
            });
            t.setDaemon(true);
            t.start();
        }

        void serve(Socket s, Page page) {
            try (Socket open = s) {
                StringBuilder b = new StringBuilder();
                InputStream in = open.getInputStream();
                int c;
                while (b.indexOf("\r\n\r\n") < 0 && (c = in.read()) >= 0) b.append((char) c);
                asked.add(b.toString());
                page.answer(b.toString().split(" ")[1], open.getOutputStream());
                open.getOutputStream().flush();
            } catch (Exception ignored) { }
        }

        String at(String path) { return "http://127.0.0.1:" + socket.getLocalPort() + path; }
    }

    static void say(OutputStream out, String head, byte[] body) throws Exception {
        out.write(("HTTP/1.1 " + head + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(body);
    }

    static byte[] text(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static byte[] ip(String s) throws Exception { return InetAddress.getByName(s).getAddress(); }

    static final String[] WIKI = {"*.wikipedia.org", "commons.wikimedia.org", "upload.wikimedia.org", "thumb.wikimedia.org"};

    static Refused refuse(String from, String at, String... hosts) {
        Ask a = new Ask(at);
        if (hosts.length > 0) a.hosts(hosts);
        return SafeFetch.refuse(from == null ? null : HttpUrl.parse(from), HttpUrl.parse(at), a);
    }

    static Got refused(String from, String at, String... hosts) {
        return SafeFetch.refused(HttpUrl.parse(from), HttpUrl.parse(at), new Ask(at).hosts(hosts));
    }

    public static void main(String[] x) throws Exception {
        addresses();
        fetching();
        sources();
        System.out.println("SafeFetchTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 && pass > 0 ? 0 : 1);
    }

    static void addresses() throws Exception {
        List<HomeNet.Own> none = new ArrayList<>();
        for (String a : new String[]{"127.0.0.1", "127.9.9.9", "0.0.0.0", "10.0.0.1", "172.16.0.1", "172.31.255.255", "192.168.1.1", "169.254.169.254",
                "100.64.0.1", "192.0.0.1", "198.18.0.1", "224.0.0.251", "255.255.255.255", "::", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "fec0::1",
                "ff02::fb", "64:ff9b::192.168.1.1", "64:ff9b::127.0.0.1", "64:ff9b:1::1", "2002:c0a8:0101::1", "2001:0:1::1", "2001:db8::1", "::192.168.1.1"}) {
            check("home: " + a, !HomeNet.isOutside(ip(a), none));
        }
        for (String a : new String[]{"8.8.8.8", "172.15.0.1", "172.32.0.1", "100.128.0.1", "198.35.26.96", "2620:0:861:ed1a::1", "2001:4860:4860::8888",
                "64:ff9b::8.8.8.8", "2002:0808:0808::1"}) {
            check("outside: " + a, HomeNet.isOutside(ip(a), none));
        }
        byte[] mapped = new byte[16];
        mapped[10] = mapped[11] = (byte) 0xff;
        System.arraycopy(ip("192.168.1.1"), 0, mapped, 12, 4);
        check("home: ::ffff:192.168.1.1, all 16 bytes", !HomeNet.isOutside(mapped, none));
        System.arraycopy(ip("8.8.8.8"), 0, mapped, 12, 4);
        check("outside: ::ffff:8.8.8.8, all 16 bytes", HomeNet.isOutside(mapped, none));
        List<HomeNet.Own> own = Arrays.asList(new HomeNet.Own(ip("2a02:1234:5678:9a01::7"), 64), new HomeNet.Own(ip("81.2.69.144"), 28));
        check("home: this phone's own public IPv6", !HomeNet.isOutside(ip("2a02:1234:5678:9a01::7"), own));
        check("home: a neighbour on the Wi-Fi with a public IPv6", !HomeNet.isOutside(ip("2a02:1234:5678:9a01::99"), own));
        check("home: the guest Wi-Fi of the same home", !HomeNet.isOutside(ip("2a02:1234:5678:9aff::99"), own));
        check("outside: another home's IPv6", HomeNet.isOutside(ip("2a02:1234:5679:9a01::99"), own));
        check("home: a neighbour with a public IPv4", !HomeNet.isOutside(ip("81.2.69.150"), own));
        check("outside: beyond those neighbours", HomeNet.isOutside(ip("81.2.69.160"), own));

        for (String ok : new String[]{"en.wikipedia.org", "zh-yue.wikipedia.org", "a.b.wikipedia.org", "EN.Wikipedia.org", "commons.wikimedia.org", "upload.wikimedia.org", "thumb.wikimedia.org"}) {
            check("listed: " + ok, refuse(null, "https://" + ok + "/w", WIKI) == null);
        }
        for (String no : new String[]{"evilwikipedia.org", "wikipedia.org.example.com", "en.wikipedia.org.example.com", "wikipedia.org", "wikimedia.org",
                "evil.commons.wikimedia.org", "xcommons.wikimedia.org", "commons.wikimedia.org.example.com", "en.wikipedia.org.", "example.com"}) {
            check("not listed: " + no, Refused.NOT_LISTED, refuse(null, "https://" + no + "/w", WIKI));
        }
        check("not listed: a listed name put before an @", Refused.SIGN_IN, refuse(null, "https://en.wikipedia.org@example.com/", WIKI));
        check("not listed: a listed name after a backslash", Refused.NOT_LISTED, refuse(null, "https://example.com\\.wikipedia.org/", WIKI));
        check("a list cannot let the phone itself in", Refused.HOME, refuse(null, "https://localhost/", "localhost"));
        check("same site, https down to http", Refused.UNPROTECTED, refuse("https://my.site.org/a", "http://my.site.org/b", "my.site.org"));
        check("same site, https to https", refuse("https://my.site.org/a", "https://my.site.org/b", "my.site.org") == null);
        check("same site, on to another", Refused.NOT_LISTED, refuse("https://my.site.org/a", "https://other.org/b", "my.site.org"));
    }

    static Got get(Ask a, Server s) {
        return new SafeFetch(() -> true, h -> { throw new UnknownHostException(h); }, s == null ? -1 : s.socket.getLocalPort()).get(a);
    }

    static void fetching() throws Exception {
        Server other = new Server((p, out) -> say(out, "200 OK\r\nContent-Type: text/html", text("secret")));
        Server s = new Server((p, out) -> {
            switch (p.split("\\?")[0]) {
                case "/page": say(out, "200 OK\r\nContent-Type: Text/HTML; charset=utf-8\r\nSet-Cookie: who=me", text("<p>Hé</p>")); return;
                case "/on": say(out, "302 Found\r\nSet-Cookie: who=me\r\nLocation: /page", text("")); return;
                case "/round": say(out, "302 Found\r\nLocation: /round", text("")); return;
                case "/to": say(out, "302 Found\r\nLocation: " + java.net.URLDecoder.decode(p.split("\\?")[1], "UTF-8"), text("")); return;
                case "/untyped": say(out, "200 OK", text("x")); return;
                case "/endless":
                    say(out, "200 OK\r\nContent-Type: text/html", text(""));
                    byte[] some = new byte[65536];
                    while (true) out.write(some);
                case "/bomb": {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    try (GZIPOutputStream z = new GZIPOutputStream(b)) { for (int i = 0; i < 64; i++) z.write(new byte[65536]); }
                    say(out, "200 OK\r\nContent-Type: text/html\r\nContent-Encoding: gzip\r\nContent-Length: " + b.size(), b.toByteArray());
                    return;
                }
                case "/drip":
                    say(out, "200 OK\r\nContent-Type: text/html", text(""));
                    while (true) { out.write('.'); out.flush(); Thread.sleep(50); }
                case "/silent": Thread.sleep(30_000); return;
                case "/slowround": Thread.sleep(250); say(out, "302 Found\r\nLocation: /slowround?" + System.nanoTime(), text("")); return;
                case "/cut": say(out, "200 OK\r\nContent-Type: text/html\r\nContent-Length: 1000", text("half")); return;
                case "/429": say(out, "429 Too Many Requests\r\nRetry-After: 120", text("")); return;
                case "/503now": say(out, "503 Service Unavailable\r\nRetry-After: 0", text("")); return;
                case "/503": say(out, "503 Service Unavailable", text("")); return;
                case "/503date": {
                    SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
                    f.setTimeZone(TimeZone.getTimeZone("GMT"));
                    say(out, "503 Service Unavailable\r\nRetry-After: " + f.format(new Date(System.currentTimeMillis() + 90_000)), text(""));
                    return;
                }
                case "/408": say(out, "408 Request Timeout", text("")); return;
                case "/421": say(out, "421 Misdirected Request", text("")); return;
                case "/401": say(out, "401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"x\"", text("")); return;
                default: say(out, "404 Not Found\r\nContent-Type: text/html", text("no"));
            }
        });

        SafeFetch idle = new SafeFetch(() -> true, h -> { throw new UnknownHostException(h); }, s.socket.getLocalPort());
        Ask waiting = new Ask(s.at("/page")).types("text/html");
        Thread.sleep(200);
        check("making one and asking nothing opens nothing", 0, s.asked.size());

        Got g = idle.get(waiting);
        check("a page comes", Answer.OK, g.answer);
        check("its bytes", "<p>Hé</p>", g.bytes == null ? "" : new String(g.bytes, StandardCharsets.UTF_8));
        check("its kind, small letters", "text/html", String.valueOf(g.type));
        check("its letters", StandardCharsets.UTF_8, g.charset == null ? "" : g.charset);
        check("its address", s.at("/page"), String.valueOf(g.url));

        s.asked.clear();
        g = idle.get(new Ask(s.at("/on")).types("text/html"));
        check("a redirect is followed, and the final address told", s.at("/page"), String.valueOf(g.url));
        check("two requests", 2, s.asked.size());
        for (String a : s.asked) {
            TreeSet<String> names = new TreeSet<>();
            for (String line : a.split("\r\n")) if (line.contains(": ")) names.add(line.substring(0, line.indexOf(':')).toLowerCase(Locale.ROOT));
            check("nothing else is sent (no cookie, referrer, language)", "[accept, accept-encoding, connection, host, user-agent]", names.toString());
            check("one plain name", a.contains("\r\nUser-Agent: JoyCreator\r\n"));
            check("gzip is welcome", a.contains("\r\nAccept-Encoding: gzip\r\n"));
        }
        s.asked.clear();
        idle.get(new Ask(s.at("/page")).agent("JoyCreator/4 (https://joycreator.cc)"));
        check("the caller's own name", s.asked.get(0).contains("\r\nUser-Agent: JoyCreator/4 (https://joycreator.cc)\r\n"));
        for (String bad : new String[]{"me@example.com", "a\r\nCookie: b", ""}) {
            boolean threw = false;
            try { new Ask("").agent(bad); } catch (IllegalArgumentException e) { threw = true; }
            check("a name that will not do: " + bad.replaceAll("\\s+", " "), threw);
        }

        for (String u : new String[]{"file:///data/data/x", "content://media/1", "javascript:alert(1)", "ftp://example.com/", "data:text/html,x", "intent://x", "hello", "", "http://"}) {
            check("not a web address: " + u, Refused.NOT_WEB, String.valueOf(get(new Ask(u), s).refused).equals("NOT_WEB") ? Refused.NOT_WEB : "let through");
        }
        String to = s.at("/to?");
        check("sent on to a file", Refused.NOT_WEB, String.valueOf(get(new Ask(to + "file%3A%2F%2F%2Fdata%2Fx"), s).refused).equals("NOT_WEB") ? Refused.NOT_WEB : "let through");
        check("sent on to content:", Answer.REFUSED_ADDRESS, get(new Ask(to + "content%3A%2F%2Fmedia%2F1"), s).answer);
        check("a name and password in the address", String.valueOf(get(new Ask("https://me:pw@example.com/"), s).refused), "SIGN_IN");

        int op = other.socket.getLocalPort();
        for (String h : new String[]{"127.0.0.1", "localhost", "[::1]", "[::ffff:127.0.0.1]", "[::ffff:7f00:1]", "2130706433", "127.1", "0.0.0.0", "10.0.0.1", "192.168.0.1", "[fe80::1]", "a.localhost", "printer.local"}) {
            SafeFetch f = new SafeFetch(() -> true, n -> Arrays.asList(InetAddress.getAllByName(n)), s.socket.getLocalPort());
            check("home, asked: " + h, "HOME", String.valueOf(f.get(new Ask("http://" + h + ":" + op + "/").within(3000)).refused));
            check("home, sent on to: " + h, "HOME", String.valueOf(f.get(new Ask(to + "http%3A%2F%2F" + h.replace("[", "%5B").replace("]", "%5D").replace(":", "%3A") + "%3A" + op + "%2F").within(3000)).refused));
        }
        for (String[] a : new String[][]{{"192.168.1.5"}, {"127.0.0.1"}, {"::1"}, {"fd00::5"}, {"8.8.8.8", "192.168.1.5"}, {"64:ff9b::10.0.0.1"}}) {
            List<InetAddress> all = new ArrayList<>();
            for (String one : a) all.add(InetAddress.getByName(one));
            SafeFetch f = new SafeFetch(() -> true, n -> all, -1);
            check("a public name that leads home: " + String.join(" and ", a), "HOME", String.valueOf(f.get(new Ask("https://looks.example.com/").within(3000)).refused));
        }
        // Android reads 0x7f000001 as 127.0.0.1 where this computer does not: the lookup is played
        SafeFetch hex = new SafeFetch(() -> true, n -> Arrays.asList(InetAddress.getByName("127.0.0.1")), s.socket.getLocalPort());
        check("home, asked: 0x7f000001", "HOME", String.valueOf(hex.get(new Ask("http://0x7f000001:" + op + "/")).refused));
        // The lookup's own check, alone: the connection's check would let this one address and port through
        s.asked.clear();
        SafeFetch named = new SafeFetch(() -> true, n -> Arrays.asList(InetAddress.getByName("127.0.0.1")), s.socket.getLocalPort());
        check("a name that leads to the test's own server", "HOME", String.valueOf(named.get(new Ask("http://looks.example.com:" + s.socket.getLocalPort() + "/page")).refused));
        check("and it was refused at the lookup, not asked", 0, s.asked.size());
        check("the other server was never reached", 0, other.asked.size());
        check("without a test's opening, the test's own server is home too", "HOME", String.valueOf(get(new Ask(s.at("/page")), null).refused));

        List<String> looked = Collections.synchronizedList(new ArrayList<>());
        SafeFetch f = new SafeFetch(() -> true, n -> { looked.add(n); throw new UnknownHostException(n); }, s.socket.getLocalPort());
        check("sent on to a site not listed", "NOT_LISTED", String.valueOf(f.get(new Ask(to + "https%3A%2F%2Fother.example%2F%3Ftoken%3D1").hosts("127.0.0.1")).refused));
        check("and it was not even looked up", 0, looked.size());

        // A library that moved to its www. twin can be offered to the person: the host is told, and never asked
        s.asked.clear();
        String port = "%3A" + op;
        for (String[] a : new String[][]{
                {"its www. twin", "https%3A%2F%2FWWW.Example.org" + port + "%2Fbooks%3Ftoken%3Dhunter2", "www.example.org"},
                {"a stranger's www.", "https%3A%2F%2Fwww.evil.example%2F", "www.evil.example"},
                {"letters that are not plain", "https%3A%2F%2Fwww.b%C3%BCcher.example%2F", "www.xn--bcher-kva.example"},
                {"the phone, by name", "http%3A%2F%2Flocalhost" + port + "%2F", "null"},
                {"the phone, by number", "http%3A%2F%2F127.0.0.2" + port + "%2F", "null"},
                {"the phone, in one number", "http%3A%2F%2F0x7f000001" + port + "%2F", "null"},
                {"the home network", "http%3A%2F%2F192.168.1.5%2F", "null"},
                {"the home network, a dot after it", "http%3A%2F%2F192.168.1.5.%2F", "null"},
                {"the home network, IPv6", "http%3A%2F%2F%5Bfd00%3A%3A5%5D%2F", "null"},
                {"a name only a home has", "http%3A%2F%2Frouter%2F", "null"},
                {"a name and password", "https%3A%2F%2Fme%3Apw%40www.example.org%2F", "null"},
                {"a file", "file%3A%2F%2F%2Fdata%2Fx", "null"}}) {
            g = f.get(new Ask(to + a[1]).hosts("127.0.0.1", "example.org"));
            check("sent on to " + a[0], "REFUSED_ADDRESS " + a[2], g.answer + " " + g.sentToHost);
            check("toString does not show it: " + a[0], "Got REFUSED_ADDRESS " + g.refused, g.toString());
        }
        check("none of them looked up", 0, looked.size());
        check("only the first site was asked, once each", 12, s.asked.size());
        check("none of them reached", 0, other.asked.size());
        g = f.get(new Ask("https://www.example.org/").hosts("example.org"));
        check("the first address not listed: no host told", "NOT_LISTED null", g.refused + " " + g.sentToHost);
        g = refused("https://my.site.org/a", "http://my.site.org/b", "my.site.org");
        check("https down to http: no host told", "UNPROTECTED null", g.refused + " " + g.sentToHost);
        check("a page that came: no host told", "null", String.valueOf(get(new Ask(s.at("/page")), s).sentToHost));

        long t = System.nanoTime();
        g = get(new Ask(s.at("/endless")).atMost(100_000), s);
        check("no end to it: too big", Answer.TOO_BIG, g.answer);
        check("a small gzip that unpacks to 4 MB: too big", Answer.TOO_BIG, get(new Ask(s.at("/bomb")).atMost(1_000_000), s).answer);
        g = get(new Ask(s.at("/bomb")).atMost(5_000_000), s);
        check("the same, with room for it", 4194304, g.bytes == null ? -1 : g.bytes.length);
        check("exactly as big as allowed", Answer.OK, get(new Ask(s.at("/untyped")).atMost(1), s).answer);
        check("one byte over", Answer.TOO_BIG, get(new Ask(s.at("/untyped")).atMost(0), s).answer);
        check("a caller cannot ask for more than the most", SafeFetch.MOST_BYTES, new Ask("").atMost(Long.MAX_VALUE).bytes);

        for (String p : new String[]{"/drip", "/silent", "/slowround"}) {
            t = System.nanoTime();
            check("too slow: " + p, Answer.TOO_SLOW, get(new Ask(s.at(p)).within(700), s).answer);
            check("and it stopped waiting: " + p, (System.nanoTime() - t) / 1_000_000 < 1500);
        }
        t = System.nanoTime();
        f = new SafeFetch(() -> true, n -> { try { Thread.sleep(20_000); } catch (InterruptedException ignored) { } throw new UnknownHostException(n); }, -1);
        check("a name that is never found: too slow", Answer.TOO_SLOW, f.get(new Ask("https://a.example.com/").within(700)).answer);
        check("and it stopped waiting for the name", (System.nanoTime() - t) / 1_000_000 < 1500);

        String[][] codes = {{"/404", "SITE_ERROR", "404", "-1"}, {"/401", "SITE_ERROR", "401", "-1"}, {"/408", "SITE_ERROR", "408", "-1"}, {"/421", "SITE_ERROR", "421", "-1"},
                {"/429", "BUSY", "429", "120"}, {"/503now", "BUSY", "503", "0"}, {"/503", "BUSY", "503", "-1"}};
        for (String[] c : codes) {
            s.asked.clear();
            g = get(new Ask(s.at(c[0])).types("text/html"), s);
            check("the site says " + c[0], c[1] + " " + c[2] + " " + c[3], g.answer + " " + g.status + " " + g.retryAfterSeconds);
            check("asked once: " + c[0], 1, s.asked.size());
        }
        g = get(new Ask(s.at("/503date")), s);
        check("a date to come back at", g.retryAfterSeconds > 80 && g.retryAfterSeconds <= 90);
        check("round and round", Answer.SITE_ERROR, get(new Ask(s.at("/round")), s).answer);
        check("cut off half way is not a page", Answer.SITE_ERROR, get(new Ask(s.at("/cut")), s).answer);

        check("a page is not a picture", Answer.WRONG_TYPE, get(new Ask(s.at("/page")).types("image/*", "font/ttf"), s).answer);
        check("text/* takes it", Answer.OK, get(new Ask(s.at("/page")).types("text/*"), s).answer);
        check("no kind told, one wanted", Answer.WRONG_TYPE, get(new Ask(s.at("/untyped")).types("text/html"), s).answer);
        check("the wrong kind is not read to its end", Answer.WRONG_TYPE, get(new Ask(s.at("/endless")).types("image/png").within(2000), s).answer);

        Ask early = new Ask(s.at("/page"));
        early.stop();
        s.asked.clear();
        check("stopped before it began", Answer.STOPPED, get(early, s).answer);
        check("and nothing was asked", 0, s.asked.size());
        Ask late = new Ask(s.at("/drip")).within(10_000);
        new Thread(() -> { try { Thread.sleep(300); } catch (InterruptedException ignored) { } late.stop(); }).start();
        t = System.nanoTime();
        check("stopped on the way", Answer.STOPPED, get(late, s).answer);
        check("at once", (System.nanoTime() - t) / 1_000_000 < 1000);

        ServerSocket shut = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        int gone = shut.getLocalPort();
        shut.close();
        SafeFetch off = new SafeFetch(() -> false, n -> { throw new UnknownHostException(n); }, gone);
        SafeFetch on = new SafeFetch(() -> true, n -> { throw new UnknownHostException(n); }, gone);
        for (String u : new String[]{"http://127.0.0.1:" + gone + "/", "https://a.example.com/"}) {
            check("no internet: " + u, Answer.NO_INTERNET, off.get(new Ask(u)).answer);
            check("internet, but no such site: " + u, "SITE_ERROR 0", on.get(new Ask(u)).answer + " " + on.get(new Ask(u)).status);
        }

        Ask secret = new Ask(s.at("/page?token=hunter2"));
        check("an Ask says the site's name only", "Ask 127.0.0.1", secret.toString());
        check("a Got does not say the address", !get(secret, s).toString().contains("hunter2") && !get(secret, s).toString().contains("127"));
    }

    /** What a release holds: no opening, and nothing that logs. */
    static void sources() throws Exception {
        String release = Files.readString(Paths.get("app/src/release/java/cc/joycreator/web/WebDoor.java"));
        check("a release's opening is always shut", release.contains("return -1;") && !release.contains("static int standInPort;") && !release.contains("volatile"));
        String debug = Files.readString(Paths.get("app/src/debug/AndroidManifest.xml"));
        int at = debug.indexOf("android:name=\"cc.joycreator.web.WebDoor\"");
        check("only adb may open a debug build's", at > 0 && debug.substring(at, debug.indexOf("/>", at)).contains("android.permission.DUMP"));
        try (Stream<Path> all = Files.walk(Paths.get("app/src/main/java/cc/joycreator/web"))) {
            for (Path p : (Iterable<Path>) all.filter(Files::isRegularFile)::iterator) {
                String code = Files.readString(p);
                check("nothing logs in " + p.getFileName(), !code.contains("Log.") && !code.contains("System.out") && !code.contains("printStackTrace"));
                if (!p.getFileName().toString().equals("SafeFetches.java")) check("nothing opens it in " + p.getFileName(), !code.contains("new SafeFetch(") && !code.contains("WebDoor."));
            }
        }
        check("the app asks WebDoor, and only it", Files.readString(Paths.get("app/src/main/java/cc/joycreator/web/SafeFetches.java")).contains("WebDoor.standInPort())"));
    }
}
