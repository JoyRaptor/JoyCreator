import cc.joycreator.library.CardParts;
import cc.joycreator.library.LibraryAddress;
import cc.joycreator.library.LibraryCheck;
import cc.joycreator.library.LibraryCopy;
import cc.joycreator.library.LibraryFetch;
import cc.joycreator.library.LibraryItem;
import cc.joycreator.library.LibraryList;
import cc.joycreator.library.LibraryTrouble;
import cc.joycreator.library.OnlineLibrary;
import cc.joycreator.library.StyleCleaner;
import cc.joycreator.library.WayInRule;

import com.fadcam.ui.faditor.slides.SlideContract;
import com.fadcam.ui.faditor.slides.SlideDesigns;
import com.fadcam.ui.faditor.slides.SlideOffline;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * P121, "My online library": the address, the list file, what is let in, the copy in the project and what a card says.
 * Run: bash tools/jvm-harness/run-onlinelibrary.sh
 */
public final class OnlineLibraryTest {

    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }

    private static void same(String what, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        check(what + (ok ? "" : ": wanted <" + want + "> got <" + got + ">"), ok);
    }

    private interface Doing { void run() throws Exception; }

    private static void trouble(String what, LibraryTrouble.Kind want, Doing d) {
        try {
            d.run();
            check(what + ": nothing was said", false);
        } catch (LibraryTrouble t) {
            same(what, want, t.kind);
        } catch (Exception e) {
            check(what + ": threw " + e, false);
        }
    }

    public static void main(String[] a) throws Exception {
        address();
        twins();
        list();
        styles();
        pictures();
        fonts();
        copies();
        cards();
        whole();
        wayIn();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ── the address ──────────────────────────────────────────────────────────

    private static void address() throws Exception {
        LibraryAddress l = LibraryAddress.read("  example.com/art ");
        same("no https typed", "https://example.com/art/joy-library.txt", l.listUrl());
        same("a file beside the list", "https://example.com/art/pictures/cat.png", l.fileUrl("pictures/cat.png"));
        same("http becomes https", "https://example.com/joy-library.txt", LibraryAddress.read("http://example.com").listUrl());
        check("and it is known that http was typed", LibraryAddress.read("HTTP://example.com").typedHttp && !l.typedHttp);
        same("the list itself typed", "https://example.com/art/mine.txt", LibraryAddress.read("https://example.com/art/mine.txt").listUrl());
        same("a file beside a list of another name", "https://example.com/art/a.css", LibraryAddress.read("https://example.com/art/mine.txt").fileUrl("a.css"));
        same("a page in the folder typed", "https://example.com/art/joy-library.txt", LibraryAddress.read("https://example.com/art/index.html").listUrl());
        LibraryAddress t = LibraryAddress.read("https://example.com:8443/art/?token=SECRET#top");
        same("a token goes with the list", "https://example.com:8443/art/joy-library.txt?token=SECRET", t.listUrl());
        same("and with each file", "https://example.com:8443/art/a%20b.css?token=SECRET", t.fileUrl("a b.css"));
        same("signs in a name are not read as part of the address", "https://example.com/art/50%25%3F%23.png", l.fileUrl("50%?#.png"));
        same("other alphabets", "https://example.com/art/%C3%A9t%C3%A9.png", l.fileUrl("\u00e9t\u00e9.png"));
        same("only the website is shown", "example.com", t.place());
        check("printing it never shows the token", !t.toString().contains("SECRET") && !t.toString().contains("/art"));
        same("kept and read again", t.listUrl(), LibraryAddress.read(t.whole()).listUrl());
        for (String home : new String[]{"192.168.1.20/art", "http://10.0.0.4", "172.16.0.1", "172.31.9.9", "169.254.1.1", "127.0.0.1",
                "localhost:8080", "nas", "nas.local", "router.lan", "0.0.0.0", "100.64.0.1", "2130706433", "0x7f.0.0.1", "127.1", "[::1]/a", "[fd00::1]", "a.localhost."}) {
            trouble("home network: " + home, LibraryTrouble.Kind.HOME_NETWORK, () -> LibraryAddress.read(home));
        }
        for (String bad : new String[]{"ftp://example.com", "file:///sdcard/x", "javascript:alert(1)", "https://", "https:///x", "exa mple.com",
                "https://example.com:99999/", "https://example.com:x/", "https://example.com/../../x", "https://example.com/%2E%2e/x", "https://exam_ple.com\\@evil.com/"}) {
            trouble("not an address: " + bad, LibraryTrouble.Kind.BAD_ADDRESS, () -> LibraryAddress.read(bad));
        }
        trouble("nothing typed", LibraryTrouble.Kind.BAD_ADDRESS, () -> LibraryAddress.read("  "));
        trouble("a name and password in it", LibraryTrouble.Kind.HAS_PASSWORD, () -> LibraryAddress.read("https://me:pw@example.com/"));
        check("172.32 is not home", LibraryAddress.read("172.32.0.1") != null);
    }

    /** A website that passes "example.com" on to "www.example.com", or back: the one other name the person may be offered. */
    private static void twins() throws Exception {
        LibraryAddress bare = LibraryAddress.read("http://example.com/art/?token=SECRET");
        LibraryAddress www = LibraryAddress.read("https://www.example.com/art/?token=SECRET");
        same("to www.", www.listUrl(), bare.twin("www.example.com").listUrl());
        same("and back", "https://example.com/art/joy-library.txt?token=SECRET", www.twin("example.com").listUrl());
        same("in capitals", www.listUrl(), bare.twin("WWW.Example.com").listUrl());
        for (String no : new String[]{"www.evil.example", "evil.example", "example.com", "www.www.example.com", "www.example.com.evil.example",
                "www.example.org", "cdn.example.com", "wwwexample.com", "www.example.com@evil.example", "www.example.com/x", "www.", "", "127.0.0.1", "localhost"}) {
            same("never offered: " + no, null, bare.twin(no));
        }
        same("nor from www. to a stranger", null, www.twin("evil.example"));
        same("nor its own www.", null, www.twin("www.www.example.com"));
        same("nor when nothing is known", null, bare.twin(null));
        same("nor for a bare number", null, LibraryAddress.read("93.184.216.34").twin("www.93.184.216.34"));
        same("nor past a door of its own", null, LibraryAddress.read("example.com:8443").twin("www.example.com"));

        List<String> asked = new ArrayList<>();
        OnlineLibrary lib = new OnlineLibrary(bare, (url, most) -> { asked.add(url); throw new LibraryTrouble(LibraryTrouble.Kind.SENT_ELSEWHERE, "www.example.com"); });
        try {
            lib.open();
            check("it stops", false);
        } catch (LibraryTrouble t) {
            same("where it was sent is known", "www.example.com", t.sentTo);
            check("and not said by itself", !String.valueOf(t.getMessage()).contains("example"));
        }
        check("only the typed website was asked", asked.size() == 1 && asked.get(0).startsWith("https://example.com/"));
    }

    // ── the list file ────────────────────────────────────────────────────────

    private static LibraryList parse(String s) throws LibraryTrouble { return LibraryList.read(s.getBytes(StandardCharsets.UTF_8), "joy-library.txt"); }

    private static void list() throws Exception {
        LibraryList l = parse("\uFEFF# mine\r\n\r\nstyles/warm-paper.css = Warm paper\r\npictures/sleepy_cat.PNG\r\nBrush.ttf=My brush\r\n./dog.jpg\r\na=b.png\r\nMy cat \u732b.jpg\r\n");
        same("six things", 6, l.items.size());
        same("a nicer name", "Warm paper", l.items.get(0).label);
        same("its kind", LibraryItem.Kind.STYLE, l.items.get(0).kind);
        same("a folder", "pictures/sleepy_cat.PNG", l.items.get(1).path);
        same("a name made from the file's", "sleepy cat", l.items.get(1).label);
        same("a font, no room round the sign", "My brush", l.items.get(2).label);
        same("a dot in front", "dog.jpg", l.items.get(3).path);
        same("the sign inside a file's name", "a=b.png", l.items.get(4).path);
        same("rooms and another alphabet", "My cat \u732b.jpg", l.items.get(5).path);
        same("nothing left out", 0, l.leftOut);

        String[] never = {"../up.png", "/root.png", "https://other.site/x.png", "//other.site/x.png", "a/../../b.png", "C:\\x.png", "a\\b.png",
                "..%2fup.png", "%2e%2e/up.png", "%2E./up.png", "a%5cb.png", "%2f%2fother.site/x.png", "https%3a//x.y/a.png", "%252e%252e/up.png",
                "a/./b.png", "a//b.png", "a%00.png", "run.js", "page.html"};
        for (String n : never) {
            LibraryList one = parse(n + "\nok.png\n");
            check("never: " + n, one.items.size() == 1 && one.leftOut == 1);
        }
        same("a plain percent sign is only a sign", "50% off.png", parse("50% off.png").items.get(0).path);
        LibraryList again = parse("joy-library.txt\nok.png\nok.png\n");
        check("the list itself and a repeat are no mistake", again.items.size() == 1 && again.leftOut == 0);

        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 620; i++) many.append("p").append(i).append(".png\n");
        LibraryList big = parse(many.toString());
        same("at most 500", LibraryList.MOST_ITEMS, big.items.size());
        same("and how many did not fit", 120, big.tooMany);

        same("PowerShell's own way of writing", "\u00e9t\u00e9", LibraryList.read("\uFEFF\u00e9t\u00e9.png\r\n".getBytes(StandardCharsets.UTF_16LE), "x.txt").items.get(0).label);
        // "dir /b" in a console writes the letters of that computer, and nothing in the file says which.
        LibraryList dir = LibraryList.read("\u00e9t\u00e9.png\r\ncat.png\r\n".getBytes("IBM850"), "x.txt");
        check("letters that can't be read: that line is left out and said, the rest stay", dir.items.size() == 1 && dir.unreadable == 1 && dir.leftOut == 0);
        trouble("all of it unreadable", LibraryTrouble.Kind.UNREADABLE_LIST, () -> LibraryList.read("\u00e9t\u00e9.png".getBytes("IBM850"), "x.txt"));
        same("no tricks in a name", "cat gnp", parse("cat.png = cat\u202E\u0007 gnp").items.get(0).label);
        trouble("a web page where the list should be", LibraryTrouble.Kind.NO_LIST, () -> parse("<!doctype html><title>Not found</title>"));
        trouble("nothing usable in it", LibraryTrouble.Kind.EMPTY_LIST, () -> parse("# later\n"));
    }

    // ── styles ───────────────────────────────────────────────────────────────

    private static void clean(String what, String css, String want, int out) {
        try {
            StyleCleaner.Cleaned c = StyleCleaner.clean(css);
            same(what, want, c.css.trim());
            same(what + ", left out", out, c.leftOut);
        } catch (LibraryTrouble t) {
            check(what + ": refused whole", false);
        }
    }

    private static void styles() throws Exception {
        clean("an ordinary style is untouched", ".t{color:red;content:\"a;b\"}", ".t{color:red;content:\"a;b\"}", 0);
        String rich = "@media (min-width:10px){#stage .t:not(.x)>b::after{background:linear-gradient(to right,rgba(0,0,0,.5) 0%,var(--c,#fff));"
                + "transform:translate(-50%,calc(10px + 2%)) rotate(3deg);filter:drop-shadow(0 0 4px #000)}}"
                + ".sm\\:x{width:clamp(1px,2vw,3px)}";
        clean("nor is a rich one", rich, rich, 0);
        clean("another site's style", "@import url(https://x.y/a.css);.t{color:red}", ".t{color:red}", 1);
        clean("the same with quotes and no url", "@IMPORT \"//x.y/a;b.css\" screen;.t{}", ".t{}", 1);
        clean("a picture from elsewhere", ".t{background:URL( 'https://x.y/a)b.png' ) no-repeat}", ".t{background:none no-repeat}", 1);
        clean("a neighbour", ".t{background:url(a.png)}", ".t{background:none}", 1);
        clean("a font from elsewhere", "@font-face{font-family:A;src:local(\"A\"),url(//x.y/a.woff2) format(\"woff2\")}",
                "@font-face{font-family:A;src:local(\"A\"),none format(\"woff2\")}", 1);
        clean("held inside the file", ".t{background:url(data:image/png;base64,AA==)}", ".t{background:url(data:image/png;base64,AA==)}", 0);
        clean("held inside, in quotes", ".t{background:url( \"data:font/woff2;base64,AA==\" )}", ".t{background:url( \"data:font/woff2;base64,AA==\" )}", 0);
        clean("a page held inside", ".t{background:url(data:text/html,x)}", ".t{background:none}", 1);
        clean("held inside, with something after it", ".t{background:url(\"data:image/png,\" \"https://x.y\")}", ".t{background:none}", 1);
        clean("written in code", ".t{background:\\75 rl(https://x.y/a)}", ".t{background:none}", 1);
        clean("written in code, long", ".t{background:\\000075\\52\\6c(https://x.y/a)}", ".t{background:none}", 1);
        clean("a slash before a letter", "@\\import 'x';.t{background:u\\rl(x)}", ".t{background:none}", 2);
        clean("a picture set", ".t{background:-webkit-image-set(\"https://x.y/a\" 1x, url(b'c) 2x)}", ".t{background:none}", 1);
        clean("a picture set, newer", ".t{background:IMAGE-SET(\"https://x.y/a\" 1x)}", ".t{background:none}", 1);
        clean("something nobody has heard of", ".t{background:fetch-it(\"https://x.y/a\");color:red}", ".t{background:none;color:red}", 1);
        clean("a rule nobody has heard of", "@bring \"//x.y\" {a{b:url(c)}} .t{}", ".t{}", 1);
        clean("a name through a variable", ":root{--a:url(//x.y/b)}.t{background:var(--a)}", ":root{--a:none}.t{background:var(--a)}", 1);
        clean("notes go", "/* https://x.y/?token=S */.t{}", ".t{}", 0);
        clean("a note inside a word is not that word, as in the browser", ".t{background:u/**/rl(https://x.y)}", ".t{background:u none}", 1);
        clean("a note before the bracket", "@import/**/\"//x.y\";.t{}", ".t{}", 1);
        clean("the word inside quotes stays", ".t{content:'url(x)'}", ".t{content:'url(x)'}", 0);
        for (String broken : new String[]{".t{background:url(https://x.y", ".t{content:\"abc\n}.b{background:url(//x.y)}", ".t{}/* never closed",
                ".t{a:b)}", ".t{", ".t{}\\", "}.t{}", ".t{content:'a\fb'}", ".t{background:rgb(1,2}"}) {
            trouble("can't be read, so not taken: " + broken, LibraryTrouble.Kind.NOT_THAT_KIND, () -> StyleCleaner.clean(broken));
        }
        StringBuilder deep = new StringBuilder(".t{a:");
        for (int i = 0; i < 50000; i++) deep.append('(');
        trouble("too deep", LibraryTrouble.Kind.NOT_THAT_KIND, () -> StyleCleaner.clean(deep.toString()));
        check("a style cannot be a page", refused(LibraryItem.Kind.STYLE, "<html>{}</html>".getBytes(StandardCharsets.UTF_8)));
        check("nor any old bytes", refused(LibraryItem.Kind.STYLE, new byte[]{'a', '{', 0, 1, 2, '}'}));
        check("nor plain words", refused(LibraryItem.Kind.STYLE, "hello".getBytes(StandardCharsets.UTF_8)));
    }

    private static boolean refused(LibraryItem.Kind k, byte[] b) {
        try {
            LibraryCheck.check(k, b);
            return false;
        } catch (LibraryTrouble t) {
            return t.kind == LibraryTrouble.Kind.NOT_THAT_KIND || t.kind == LibraryTrouble.Kind.TOO_BIG;
        }
    }

    // ── pictures ─────────────────────────────────────────────────────────────

    static byte[] png(int w, int h) {
        return ByteBuffer.allocate(60).put(new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}).putInt(13).put("IHDR".getBytes()).putInt(w).putInt(h).array();
    }

    private static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script><image href=\"https://x.y/a.png\"/></svg>";

    private static void pictures() throws Exception {
        same("png", "png", LibraryCheck.check(LibraryItem.Kind.PICTURE, png(800, 600)).ending);
        check("too many dots", refused(LibraryItem.Kind.PICTURE, png(30000, 30000)));
        check("a size below nothing", refused(LibraryItem.Kind.PICTURE, png(-1, 5)));
        check("cut short", refused(LibraryItem.Kind.PICTURE, java.util.Arrays.copyOf(png(8, 8), 15)));
        byte[] gif = ByteBuffer.allocate(30).put("GIF89a".getBytes()).put(new byte[]{10, 0, 20, 0}).array();
        same("gif", "gif", LibraryCheck.check(LibraryItem.Kind.PICTURE, gif).ending);
        byte[] jpg = ByteBuffer.allocate(40).put(new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0, 4, 1, 1,
                (byte) 0xff, (byte) 0xc2, 0, 11, 8, 0, 100, 0, (byte) 200}).array();
        same("jpg", "jpg", LibraryCheck.check(LibraryItem.Kind.PICTURE, jpg).ending);
        check("a jpg with no size in it", refused(LibraryItem.Kind.PICTURE, new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0, 0, 0, 0}));
        byte[] webp = ByteBuffer.allocate(40).put("RIFF".getBytes()).putInt(0).put("WEBPVP8X".getBytes()).putInt(0).putInt(0)
                .put(new byte[]{99, 0, 0, 49, 0, 0}).array();
        same("webp", "webp", LibraryCheck.check(LibraryItem.Kind.PICTURE, webp).ending);
        same("svg", "svg", LibraryCheck.check(LibraryItem.Kind.PICTURE, ("<?xml version=\"1.0\"?>\n<!-- a -->" + SVG).getBytes()).ending);
        check("a drawing that unfolds without end", refused(LibraryItem.Kind.PICTURE, "<!DOCTYPE svg [<!ENTITY a \"b\">]><svg/>".getBytes()));
        check("a web page is not a drawing", refused(LibraryItem.Kind.PICTURE, "<html><svg/></html>".getBytes()));
        check("a program is not a picture", refused(LibraryItem.Kind.PICTURE, "MZ this is a program".getBytes()));
        check("nothing at all", refused(LibraryItem.Kind.PICTURE, new byte[0]));

        // The film draws a card moment by moment and a moving picture runs by the clock: on 12-25 a GIF of two halves came out as RBRRBRRBB.
        same("a GIF that stands still", "gif", LibraryCheck.check(LibraryItem.Kind.PICTURE, gif(1)).ending);
        moves("a GIF", gif(2));
        webp[20] = 2;
        moves("a WebP", webp);
        byte[] apng = png(8, 8);
        System.arraycopy(new byte[]{0, 0, 0, 8, 'a', 'c', 'T', 'L'}, 0, apng, 33, 8);
        moves("a PNG", apng);
        moves("a drawing", "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect><animate attributeName=\"x\"/></rect></svg>".getBytes());
        moves("a drawing by its style", "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>@KeyFrames a{}</style></svg>".getBytes());
        LibraryCheck.Good s = LibraryCheck.check(LibraryItem.Kind.STYLE, "@keyframes a{from{top:0}to{top:9px}}.t{color:red;animation:a 1s infinite;transition:all 1s}".getBytes());
        String css = new String(s.body, StandardCharsets.UTF_8);
        check("a style doesn't move by itself either: " + css, !css.contains("keyframes") && css.contains("color:red") && css.endsWith("{transition:none !important}"));
        same("and that is counted", 1, s.leftOut);

        // The same picture held inside the style.
        String still = "data:image/gif;base64," + java.util.Base64.getEncoder().encodeToString(gif(1));
        String moving = "data:image/gif;base64," + java.util.Base64.getEncoder().encodeToString(gif(2));
        check("a still picture held in a style stays", held(still).contains(still));
        check("bare too", !held(moving).contains("data:"));
        check("a moving one goes, in quotes", !held("\"" + moving + "\"").contains("data:"));
        check("whatever it says it is", !held(moving.replace("image/gif", "image/png")).contains("data:"));
        check("partly in code", !held(moving.replace("R0lG", "%520lG")).contains("data:"));
        String wave = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg'%3E%3C%61nimate/%3E%3C/svg%3E";
        check("a moving drawing", !held("\"" + wave + "\"").contains("data:"));
        check("a still drawing stays", held("\"" + wave.replace("%3C%61nimate/%3E", "") + "\"").contains("data:"));
    }

    private static String held(String url) throws Exception {
        return new String(LibraryCheck.check(LibraryItem.Kind.STYLE, (".t{background:url(" + url + ")}").getBytes(StandardCharsets.UTF_8)).body, StandardCharsets.UTF_8);
    }

    private static void moves(String what, byte[] b) {
        trouble(what + " that moves", LibraryTrouble.Kind.MOVES, () -> LibraryCheck.check(LibraryItem.Kind.PICTURE, b));
    }

    /** One dot, in so many pictures one after the other. */
    private static byte[] gif(int pictures) {
        ByteBuffer b = ByteBuffer.allocate(19 + 23 * pictures + 1).put("GIF89a".getBytes())
                .put(new byte[]{1, 0, 1, 0, (byte) 0x80, 0, 0, (byte) 255, 0, 0, 0, 0, (byte) 255});
        for (int i = 0; i < pictures; i++) {
            b.put(new byte[]{0x21, (byte) 0xf9, 4, 0, 50, 0, 0, 0, 0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0});
        }
        return b.put((byte) 0x3b).array();
    }

    // ── fonts ────────────────────────────────────────────────────────────────

    static byte[] ttf(int offset, int length) {
        return ByteBuffer.allocate(120).putInt(0x00010000).putShort((short) 2).putShort((short) 0).putInt(0)
                .put("cmap".getBytes()).putInt(0).putInt(offset).putInt(length)
                .put("head".getBytes()).putInt(0).putInt(60).putInt(54).array();
    }

    private static void fonts() throws Exception {
        same("ttf", "ttf", LibraryCheck.check(LibraryItem.Kind.FONT, ttf(50, 10)).ending);
        check("a font whose pieces lie outside it", refused(LibraryItem.Kind.FONT, ttf(100, 9000)));
        check("or before it", refused(LibraryItem.Kind.FONT, ttf(-5, 10)));
        check("a font cut short", refused(LibraryItem.Kind.FONT, java.util.Arrays.copyOf(ttf(50, 10), 20)));
        byte[] woff2 = ByteBuffer.allocate(64).put("wOF2".getBytes()).putInt(0x00010000).putInt(64).putShort((short) 5).array();
        same("woff2", "woff2", LibraryCheck.check(LibraryItem.Kind.FONT, woff2).ending);
        check("a web font of another length than it says", refused(LibraryItem.Kind.FONT, java.util.Arrays.copyOf(woff2, 63)));
        check("a picture is not a font", refused(LibraryItem.Kind.FONT, png(8, 8)));
    }

    // ── the copy in the project ──────────────────────────────────────────────

    private static void copies() throws Exception {
        File slides = Files.createTempDirectory("joylib").toFile();
        String one = LibraryCopy.put(slides, "pictures/Sleepy Cat!.png", "png", png(8, 8));
        check("in the card's own folder: " + one, one.matches("library/sleepy-cat-[0-9a-f]{12}\\.png"));
        check("it is there", new File(slides, one).isFile());
        same("the same again is the same file", one, LibraryCopy.put(slides, "pictures/Sleepy Cat!.png", "png", png(8, 8)));
        String two = LibraryCopy.put(slides, "pictures/Sleepy Cat!.png", "png", png(9, 9));
        check("changed on the website: a file of its own, so Undo and older cards keep theirs", !one.equals(two) && new File(slides, one).isFile());
        String odd = LibraryCopy.put(slides, "\u732b.png", "png", png(7, 7));
        check("a name with no plain letters: " + odd, odd.matches("library/item-[0-9a-f]{12}\\.png"));
        check("nothing half written stays", new File(slides, "library").list((d, n) -> n.endsWith(".part")).length == 0);
        Files.write(new File(slides, one).toPath(), new byte[]{1});
        LibraryCopy.put(slides, "pictures/Sleepy Cat!.png", "png", png(8, 8));
        same("a damaged copy is mended", 60L, new File(slides, one).length());
        check("a card may read it", SlideOffline.isBeside(new File(slides, one).getCanonicalPath().replace('\\', '/'), slides.getCanonicalPath().replace('\\', '/')));
        File blocked = File.createTempFile("joylib", "file");
        trouble("no room for the copy", LibraryTrouble.Kind.NOT_SAVED, () -> LibraryCopy.put(blocked, "a.png", "png", png(8, 8)));
    }

    // ── what the card says ───────────────────────────────────────────────────

    private static int count(String s, String of) { return (s.length() - s.replace(of, "").length()) / of.length(); }

    private static void cards() throws Exception {
        List<String> all = new ArrayList<>();
        for (String k : SlideDesigns.KINDS) for (String m : SlideDesigns.MOODS) all.add(SlideDesigns.build(1080, 1920, k, m, "One\nTwo", 3000));
        all.add(SlideContract.buildFallbackHtml(1080, 1920, "overlay", "Hello", 3000));
        for (String card : all) {
            String c = CardParts.with(card, LibraryItem.Kind.FONT, "library/a-1.ttf");
            c = CardParts.with(c, LibraryItem.Kind.PICTURE, "library/p-1.png");
            c = CardParts.with(c, LibraryItem.Kind.STYLE, "library/s-1.css");
            same("still a card", null, SlideContract.validate(c));
            check("the style is in the head", c.indexOf("library/s-1.css") > 0 && c.indexOf("library/s-1.css") < c.indexOf("</head>"));
            check("a picked font wins over a picked style, whichever came first", c.indexOf("library/a-1.ttf") > c.indexOf("library/s-1.css"));
            check("the picture is first on the stage", c.indexOf("library/p-1.png") > c.indexOf("id=\"stage\"")
                    && c.indexOf("library/p-1.png") < c.indexOf("</div>", c.indexOf("id=\"stage\"")));
            check("it asks nothing of the internet", !SlideOffline.wantsOutside(c) && SlideOffline.namedIn(c).isEmpty());
            check("the film knows to wait for it", CardParts.uses(c) && !CardParts.uses(card));
            String again = CardParts.with(CardParts.with(CardParts.with(c, LibraryItem.Kind.STYLE, "library/s-2.css"),
                    LibraryItem.Kind.PICTURE, "library/p-2.png"), LibraryItem.Kind.FONT, "library/a-2.ttf");
            check("the second takes the first one's place", !again.contains("-1.") && count(again, "library/s-2.css") == 1
                    && count(again, "library/p-2.png") == 1 && count(again, "library/a-2.ttf") == 1);
            check("the same style again changes nothing", again.equals(CardParts.with(again, LibraryItem.Kind.STYLE, "library/s-2.css")));
            check("nor the same font", again.equals(CardParts.with(again, LibraryItem.Kind.FONT, "library/a-2.ttf")));
            check("nor the same picture", again.equals(CardParts.with(again, LibraryItem.Kind.PICTURE, "library/p-2.png")));
        }
        String bare = "<div id=stage><b>x</b></div><script src=\"gsap.min.js\"></script>";
        String c = CardParts.with(CardParts.with(bare, LibraryItem.Kind.STYLE, "library/s.css"), LibraryItem.Kind.PICTURE, "library/p.png");
        check("a card without a head", c.indexOf("s.css") < c.indexOf("id=stage") && c.indexOf("p.png") > c.indexOf("id=stage") && c.indexOf("p.png") < c.indexOf("<b>"));
        String said = "<!doctype html><html><head><script>var a='<div id=\"stage\">';</script></head><body><div id=\"stage\"><b>x</b></div></body></html>";
        check("a stage a script only talks about", CardParts.with(said, LibraryItem.Kind.PICTURE, "library/p.png").indexOf("p.png") > said.indexOf("<body>"));
    }

    // ── from the address to the card ─────────────────────────────────────────

    private static void whole() throws Exception {
        Map<String, byte[]> site = new HashMap<>();
        List<String> asked = new ArrayList<>();
        LibraryFetch web = (url, most) -> {
            asked.add(url);
            byte[] b = site.get(url);
            if (b == null) throw new LibraryTrouble(LibraryTrouble.Kind.NOT_THERE);
            if (b.length > most) throw new LibraryTrouble(LibraryTrouble.Kind.TOO_BIG);
            return b;
        };
        LibraryAddress at = LibraryAddress.read("https://example.com/art?token=SECRET");
        OnlineLibrary lib = new OnlineLibrary(at, web);
        trouble("no list there", LibraryTrouble.Kind.NO_LIST, lib::open);
        site.put("https://example.com/art/joy-library.txt?token=SECRET", "warm.css = Warm\ncat.png\nb.ttf\nbad.ttf\ngone.png\nart.svg\n".getBytes());
        site.put("https://example.com/art/warm.css?token=SECRET", "@import 'https://fonts.x/y';/* example.com/art?token=SECRET */.t{color:red}".getBytes());
        site.put("https://example.com/art/cat.png?token=SECRET", png(8, 8));
        site.put("https://example.com/art/b.ttf?token=SECRET", ttf(50, 10));
        site.put("https://example.com/art/bad.ttf?token=SECRET", "not a font".getBytes());
        site.put("https://example.com/art/art.svg?token=SECRET", SVG.getBytes());
        asked.clear();
        LibraryList l = lib.open();
        same("opening asks for the list and nothing else", 1, asked.size());
        File slides = Files.createTempDirectory("joylib").toFile();
        String card = SlideDesigns.build(1080, 1920, "title", "clean", "Hello", 3000);
        OnlineLibrary.Picked p = lib.pick(l.items.get(0), slides, card);
        same("what the style went without is counted", 1, p.leftOut);
        p = lib.pick(l.items.get(1), slides, p.html);
        p = lib.pick(l.items.get(2), slides, p.html);
        same("one request for each", 4, asked.size());
        final String full = p.html;
        same("the card still stands", null, SlideContract.validate(full));
        trouble("a broken font", LibraryTrouble.Kind.NOT_THAT_KIND, () -> lib.pick(l.items.get(3), slides, full));
        trouble("a picture that is gone", LibraryTrouble.Kind.NOT_THERE, () -> lib.pick(l.items.get(4), slides, full));
        same("neither left anything behind", 3, new File(slides, "library").list().length);
        String drawn = lib.pick(l.items.get(5), slides, full).html;
        check("a drawing is named as a picture, its words never in the card",
                drawn.matches("(?s).*<img [^>]*src=\"library/art-[0-9a-f]{12}\\.svg\".*") && !drawn.contains("<svg") && !drawn.contains("alert(1)"));
        check("the replaced picture stays for Undo", new File(slides, "library").list((d, n) -> n.startsWith("cat-")).length == 1);
        ByteArrayOutputStream everything = new ByteArrayOutputStream();
        everything.write(drawn.getBytes(StandardCharsets.UTF_8));
        for (File f : new File(slides, "library").listFiles()) {
            everything.write(f.getName().getBytes(StandardCharsets.UTF_8));
            everything.write(Files.readAllBytes(f.toPath()));
        }
        String kept = everything.toString("ISO-8859-1");
        check("the project never holds the address or its token", !kept.contains("SECRET") && !kept.contains("example.com"));
    }

    /** "Style, picture, font" on the card in the preview. */
    private static void wayIn() {
        WayInRule r = new WayInRule();
        r.down(true, 0);
        check("no card, nothing to press", !r.showing(0) && !r.tap(300, 3000) && !r.showing(300));

        r.free(true, 1000, 3000);
        check("it comes with the card", r.showing(1000) && r.left(1000) == 3000);
        r.free(true, 2000, 3000);
        check("the same card said twice doesn't start it again", r.left(2000) == 2000);
        check("it fades", r.showing(3999) && !r.showing(4000) && r.left(4000) == 0);

        r.down(true, 5000);
        check("once faded, a tap where it was opens nothing", !r.tap(5300, 3000));
        check("and only brings it back", r.showing(5300));
        r.down(true, 5400);
        check("now that it is seen, a tap opens the library", r.tap(5700, 3000));

        r.down(false, 6000);
        check("a tap beside it opens nothing", !r.tap(6300, 3000));
        check("and keeps it", r.left(6300) == 3000);

        r.down(true, 9299);
        check("seen when the finger came down, faded when the tap was sure: it opens", !r.showing(9300) && r.tap(9600, 3000));
        r.down(true, 20000);
        r.free(false, 20100, 3000);
        check("the card went away under the finger", !r.tap(20300, 3000) && !r.showing(20300));
        r.free(true, 21000, 3000);
        check("another card brings it again", r.showing(21000));
        check("a tap nobody saw begin opens nothing", !r.tap(21300, 3000));

        check("letters that fit stay the size the person chose", WayInRule.letters(68, 250, 540, 26) == 68);
        check("in a small preview they shrink until the longest word is whole", WayInRule.letters(68, 250, 148, 26) == 40);
        check("nobody can read them smaller: then they stay away", WayInRule.letters(68, 250, 90, 26) == 0);
        check("no room at all", WayInRule.letters(68, 250, 0, 26) == 0 && WayInRule.letters(68, 250, -20, 26) == 0);
    }
}
