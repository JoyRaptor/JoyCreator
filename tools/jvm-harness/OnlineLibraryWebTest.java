package cc.joycreator.web;

import cc.joycreator.library.LibraryAddress;
import cc.joycreator.library.LibraryItem;
import cc.joycreator.library.LibraryList;
import cc.joycreator.library.LibraryTrouble;
import cc.joycreator.library.LibraryWeb;
import cc.joycreator.library.OnlineLibrary;

import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * P121: what "My online library" really asks of a website, through the app's own fetcher, on a server that writes down
 * every request. In this package because only a test may make a fetcher that reaches 127.0.0.1.
 * Run: bash tools/jvm-harness/run-onlinelibrary.sh
 */
public final class OnlineLibraryWebTest {

    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }

    private interface Doing { void run() throws Exception; }

    private static void trouble(String what, LibraryTrouble.Kind want, Doing d) throws Exception {
        try {
            d.run();
            check(what + ": nothing was said", false);
        } catch (LibraryTrouble t) {
            check(what + ": wanted " + want + " got " + t.kind, t.kind == want);
            check(what + ": no address in what is said", !String.valueOf(t.getMessage()).contains("SECRET") && t.getCause() == null);
        }
    }

    public static void main(String[] a) throws Exception {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        List<String> elsewhere = Collections.synchronizedList(new ArrayList<>());
        HttpServer other = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        other.createContext("/", x -> { elsewhere.add(x.getRequestURI().toString()); x.sendResponseHeaders(200, -1); x.close(); });
        other.start();
        HttpServer site = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        byte[] png = Files.readAllBytes(picture());
        site.createContext("/", x -> {
            StringBuilder all = new StringBuilder(x.getRequestMethod() + " " + x.getRequestURI() + "\n");
            x.getRequestHeaders().forEach((k, v) -> all.append(k.toLowerCase(Locale.ROOT)).append(": ").append(String.join(",", v)).append('\n'));
            all.append("body ").append(x.getRequestBody().readAllBytes().length);
            asked.add(all.toString());
            String p = x.getRequestURI().getPath();
            x.getResponseHeaders().add("Set-Cookie", "who=you");
            int code = 200;
            byte[] body = {};
            if (p.endsWith("/joy-library.txt")) body = "a b.png = A\nmoved.png\naway.png\nhome.png\nno.png\ngone.png\nill.png\nhuge.css\nevil.png\n".getBytes(StandardCharsets.UTF_8);
            else if (p.endsWith("/a b.png") || p.endsWith("/new.png")) body = png;
            else if (p.endsWith("/huge.css")) body = new byte[600 * 1024];
            else if (p.endsWith("/no.png")) code = 403;
            else if (p.endsWith("/ill.png")) code = 500;
            else if (p.endsWith("/moved.png")) { code = 302; x.getResponseHeaders().add("Location", "new.png"); }
            else if (p.endsWith("/evil.png")) { code = 302; x.getResponseHeaders().add("Location", "https://www.evil.example/x?token=SECRET"); }
            else if (p.endsWith("/away.png")) { code = 302; x.getResponseHeaders().add("Location", "https://other.example/x"); }
            else if (p.endsWith("/home.png")) { code = 302; x.getResponseHeaders().add("Location", "http://127.0.0.1:" + other.getAddress().getPort() + "/x"); }
            else code = 404;
            x.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
            if (body.length > 0) try { x.getResponseBody().write(body); } catch (java.io.IOException left) { /* it had enough */ }
            x.close();
        });
        site.start();
        int port = site.getAddress().getPort();
        LibraryAddress.standInPort = port;
        SafeFetch fetch = new SafeFetch(() -> true, host -> Arrays.asList(InetAddress.getAllByName(host)), port);
        OnlineLibrary lib = new OnlineLibrary(LibraryAddress.read("127.0.0.1:" + port + "/art/?token=SECRET"), new LibraryWeb(fetch));
        check("nothing is asked before it is opened", asked.isEmpty());

        LibraryList l = lib.open();
        check("the list: one request", asked.size() == 1 && asked.get(0).startsWith("GET /art/joy-library.txt?token=SECRET\n"));
        File slides = Files.createTempDirectory("joylibsecretproject").toFile();
        String card = "<html><head></head><body><div id=\"stage\">my private words</div></body></html>";
        String html = lib.pick(l.items.get(0), slides, card).html;
        check("the picture: one request", asked.size() == 2 && asked.get(1).startsWith("GET /art/a%20b.png?token=SECRET\n"));
        check("it is in the project", html.contains("library/a-b-") && new File(slides, "library").list().length == 1);
        lib.pick(l.items.get(1), slides, card);
        check("sent on within the website is followed", asked.size() == 4 && asked.get(3).startsWith("GET /art/new.png"));
        trouble("sent on to another website", LibraryTrouble.Kind.SENT_ELSEWHERE, () -> lib.pick(l.items.get(2), slides, card));
        trouble("sent on to another door of this phone", LibraryTrouble.Kind.HOME_NETWORK, () -> lib.pick(l.items.get(3), slides, card));
        trouble("the website says no", LibraryTrouble.Kind.REFUSED, () -> lib.pick(l.items.get(4), slides, card));
        trouble("not there any more", LibraryTrouble.Kind.NOT_THERE, () -> lib.pick(l.items.get(5), slides, card));
        trouble("the website is ill", LibraryTrouble.Kind.SITE_ERROR, () -> lib.pick(l.items.get(6), slides, card));
        trouble("too big for a style", LibraryTrouble.Kind.TOO_BIG, () -> lib.pick(l.items.get(7), slides, card));
        try {
            lib.pick(l.items.get(8), slides, card);
            check("a stranger with www. stops it", false);
        } catch (LibraryTrouble t) {
            check("the stranger's name is known, and only its name: " + t.sentTo, t.kind == LibraryTrouble.Kind.SENT_ELSEWHERE && "www.evil.example".equals(t.sentTo));
            check("and it is never offered", LibraryAddress.read("example.com/art?token=SECRET").twin(t.sentTo) == null);
        }
        check("where it was sent on to never heard of it: " + elsewhere, elsewhere.isEmpty());

        TreeSet<String> headers = new TreeSet<>();
        for (String r : asked) {
            check("only a plain GET with nothing in it: " + r, r.startsWith("GET ") && r.endsWith("body 0"));
            check("nothing of the project's or the phone's: " + r, !r.contains("private") && !r.contains("joylibsecretproject")
                    && !r.toLowerCase(Locale.ROOT).contains("cookie") && !r.contains("referer") && !r.contains(System.getProperty("user.name")));
            for (String line : r.split("\n")) if (line.contains(": ")) headers.add(line.substring(0, line.indexOf(':')));
        }
        System.out.println("what every request carries: " + headers);
        check("no header but the plain ones: " + headers, new TreeSet<>(Arrays.asList("accept", "accept-encoding", "connection", "host", "user-agent")).containsAll(headers));

        site.stop(0);
        trouble("nobody answers", LibraryTrouble.Kind.SITE_ERROR, lib::open);
        SafeFetch off = new SafeFetch(() -> false, host -> Arrays.asList(InetAddress.getAllByName(host)), port);
        trouble("no internet", LibraryTrouble.Kind.NO_INTERNET,
                () -> new OnlineLibrary(LibraryAddress.read("127.0.0.1:" + port), new LibraryWeb(off)).open());
        check("a picture may not be larger than the fetcher brings", LibraryItem.Kind.PICTURE.mostBytes <= SafeFetch.MOST_BYTES);
        other.stop(0);
        System.out.println(passed + " passed, " + failed + " failed (against a server)");
        System.exit(failed > 0 ? 1 : 0);
    }

    private static java.nio.file.Path picture() throws Exception {
        File f = File.createTempFile("joylib", ".png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", f);
        return f.toPath();
    }
}
