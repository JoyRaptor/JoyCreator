import com.fadcam.ui.faditor.slides.SlideContract;
import com.fadcam.ui.faditor.slides.SlideDesigns;
import com.fadcam.ui.faditor.slides.SlideOffline;

/**
 * What a card may ask of the web: no card we ship asks for anything; the person's own words decide the rest. Also what
 * is put in the page before it is drawn, and the note where a picture isn't there. The real WebView is
 * OutsideWorldTest's (cloud emulator).
 * Run: bash tools/jvm-harness/run-slideoffline.sh
 */
public class SlideOfflineTest {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    public static void main(String[] a) throws Exception {
        // ── which addresses are the phone's own
        for (String in : new String[]{"file:///data/user/0/x/slides/a.html", "file:///android_asset/faditor/gsap.min.js",
                "data:image/png;base64,AAAA", "blob:null/1-2", "about:blank", "FILE:///x.png"}) {
            check("inside: " + in, !SlideOffline.isOutside(in), "");
        }
        for (String out : new String[]{"https://example.com/a.png", "http://192.168.1.5/a.png", "http://127.0.0.1:80/a.png",
                "HTTPS://EXAMPLE.COM/a", "ws://example.com", "ftp://example.com/a", "content://media/external/1",
                "file://stranger/share/a.png", "intent://x#Intent;end", ""}) {
            check("outside: " + out, SlideOffline.isOutside(out), "");
        }
        check("outside: no address at all", SlideOffline.isOutside(null), "");

        // ── a slide that wants something from the internet is noticed
        wants("a picture", "<img alt='x' src=\"https://example.com/a.png\">", true);
        wants("a picture, no quotes", "<img src=https://example.com/a.png>", true);
        wants("a picture, no protocol", "<img src='//example.com/a.png'>", true);
        wants("a drawing's picture", "<svg><image xlink:href=\"http://example.com/a.png\"/></svg>", true);
        wants("a background", "<style>#a{background:url( 'https://example.com/a.png')}</style>", true);
        wants("a font sheet", "<link rel=stylesheet href=\"https://fonts.example.com/css\">", true);
        wants("an import", "<style>@import \"https://example.com/a.css\";</style>", true);
        wants("a script's picture", "<script>const i=new Image();i.src = 'https://example.com/a.png'</script>", true);
        wants("a set of sizes", "<img srcset=\"https://example.com/a.png 2x\">", true);
        wants("a drawing's name for itself", "<svg xmlns=\"http://www.w3.org/2000/svg\"><path d='M0 0'/></svg>", false);
        wants("a script making a drawing", "<script>document.createElementNS('http://www.w3.org/2000/svg','g')</script>", false);
        wants("an address in the words", "<div>Find us at https://example.com</div>", false);
        wants("a picture inside the file", "<img src=\"data:image/png;base64,AA//BB==\">", false);
        wants("a picture beside the file", "<img src=\"mine.png\">", false);
        wants("some data", "<script>fetch('https://e.com/a.json').then(r=>r.json())</script>", true);
        wants("some data, the old way", "<script>x.open('GET', \"https://e.com/a.json\")</script>", true);
        wants("a library as a module", "<script type=module>import a from 'https://e.com/a.js'</script>", true);
        check("their own card may fetch data", SlideContract.validate(page("<script>fetch('https://e.com/a.json')</script>")) == null, "");

        // ── a card never reaches the app's insides
        String own = "/data/user/0/app/files/faditor/projects/A/slides";
        check("beside: its own picture", SlideOffline.isBeside(own + "/mine.png", own), "");
        for (String no : new String[]{"/data/user/0/app/files/faditor/projects/B/slides/x.png", "/data/user/0/app/shared_prefs/keys.xml",
                own + "-other/x.png", "/data/user/0/app/files/faditor/projects/A/project.json", own, "/"}) {
            check("not beside: " + no, !SlideOffline.isBeside(no, own), "");
        }
        for (String h : new String[]{"localhost", "LOCALHOST.", "x.localhost", "127.0.0.1", "127.1", "127.8.8.8", "2130706433", "0x7f.1",
                "0.0.0.0", "0", "[::1]", "::1", "[::]", "[::ffff:127.0.0.1]", "", null}) {
            check("this phone's own door: " + h, SlideOffline.isThisPhone(h), "");
        }
        for (String h : new String[]{"example.com", "localhost.example.com", "12.example.com", "10.0.0.4", "1.1.1.1"}) {
            check("somewhere else: " + h, !SlideOffline.isThisPhone(h), "");
        }
        String plain = SlideContract.buildFallbackHtml(1080, 1920, SlideContract.MODE_FULLSCREEN, "Hi https://example.com", 3000);
        check("the built-in slide wants nothing", !SlideOffline.wantsOutside(plain), "");
        for (String kind : SlideDesigns.KINDS) for (String mood : SlideDesigns.MOODS) {
            String h = SlideDesigns.build(1080, 1920, kind, mood, "Hello", 3000, false);
            check("a designed slide wants nothing: " + kind + " " + mood, !SlideOffline.wantsOutside(h), "");
        }

        shippedCards();

        // ── the person's own card: the places they put in, a script's list too
        check("named: each place once, plainly", SlideOffline.namedIn("<img src='https://Example.com:443/a.png'><img src='//example.com/b'>"
                + "<script>var a=['https://b.org/x.png']</script>").toString().equals("[example.com, b.org]"), "");
        check("named: a disguised place by its real name", SlideOffline.namedIn("<img src='https://good.com@bad.org/a.png'>")
                .toString().equals("[bad.org]"), "" + SlideOffline.namedIn("<img src='https://good.com@bad.org/a.png'>"));
        check("named: a drawing's own name is no place", SlideOffline.namedIn("<svg xmlns=\"http://www.w3.org/2000/svg\">").isEmpty(), "");
        check("named: nothing in nothing", SlideOffline.namedIn(null).isEmpty(), "");
        check("their own card may bring a script and a style sheet", SlideContract.validate(page("<script src=\"https://e.com/a.js\"></script>"
                + "<style>@import url(https://e.com/a.css);</style>")) == null, "" + SlideContract.validate(page("")));

        // ── what they asked Joybot for
        asked("use the picture at https://www.example.com/cat.png", "www.example.com", true);
        asked("put the logo from example.com on it", "www.example.com", true);
        asked("find a picture of a cat from the web", "any.org", true);
        asked("use a web picture of a cat", "any.org", true);
        asked("a photo online of the moon", "any.org", true);
        asked("make a slide about cats", "any.org", false);
        asked("make a slide with a picture of a cat", "any.org", false);
        asked("don't use pictures from the web", "any.org", false);
        asked("a picture of a cat, not from the internet", "any.org", false);
        asked("make a slide for my online shop", "any.org", false);
        asked("", "any.org", false);
        asked(null, "any.org", false);

        // ── the copies kept in the project
        String cat = "https://e.com/pictures/cat?w=3";
        check("copy: named for its kind", SlideOffline.copyName(cat, "image/webp").matches("web-[0-9a-f]{24}\\.webp"), SlideOffline.copyName(cat, "image/webp"));
        check("copy: found again by its address", SlideOffline.copyName(cat, "image/png").startsWith(SlideOffline.copyKey(cat) + "."), "");
        check("copy: another address, another copy", !SlideOffline.copyKey(cat).equals(SlideOffline.copyKey(cat + "4")), "");
        check("copy: no kind given, by its name", SlideOffline.copyName("https://e.com/a.woff2?x", "").endsWith(".woff2"), "");
        check("copy: comes back as what it was", SlideOffline.typeOf(SlideOffline.copyName(cat, "image/svg+xml")).equals("image/svg+xml"), "");
        check("copy: something unknown stays plain", SlideOffline.typeOf(SlideOffline.copyName("https://e.com/x", "")).equals("application/octet-stream"), "");

        // ── the page as it is drawn
        String page = "<!doctype html>\n<!-- faditor-slide-contract v1 -->\n<html lang=\"en\"><head><title>x</title></head><body>B</body></html>";
        String g = SlideOffline.guarded(page);
        check("guard: right after the doctype, before anything of the slide's",
                g.startsWith("<!doctype html><meta http-equiv=\"Content-Security-Policy\""), g);
        check("guard: the slide itself is untouched", g.endsWith(page.substring("<!doctype html>".length())), g);
        check("guard: no lines out", !g.contains("ws:") && g.contains("frame-src 'none'") && g.contains("form-action 'none'"), g);
        check("guard: a comment before the doctype keeps the page modern", SlideOffline.guarded("<!-- a --> <!DOCTYPE HTML><p>x")
                .startsWith("<!-- a --> <!DOCTYPE HTML><meta"), SlideOffline.guarded("<!-- a --> <!DOCTYPE HTML><p>x"));
        check("guard: no doctype, first of all", SlideOffline.guarded("<p>x").startsWith("<meta"), "");
        check("guard: a doctype hidden in the words is not the page's", SlideOffline.guarded("<p>x</p><!doctype html>").startsWith("<meta"), "");

        // ── the note
        String n = SlideOffline.note("Picture left out", "It was on the \"internet\" & <far>");
        check("note: a drawing with both lines", n.startsWith("<svg") && n.contains("Picture left out"), n);
        check("note: its words can't break it", n.contains("&amp; &lt;far&gt;") && !n.contains("<far>"), n);
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new java.io.ByteArrayInputStream(n.getBytes("UTF-8")));
        check("note: well-formed", true, "");

        // ── what is a picture (gets the note) and what is just refused
        check("a picture asks as one", SlideOffline.isPicture("image/avif,image/webp,image/svg+xml,image/*,*/*;q=0.8", "https://e.com/x"), "");
        check("a page does not", !SlideOffline.isPicture("text/html,application/xhtml+xml,image/avif,*/*;q=0.8", "https://e.com/x"), "");
        check("a script does not", !SlideOffline.isPicture("*/*", "https://e.com/x.js"), "");
        check("no list, by its name", SlideOffline.isPicture(null, "https://e.com/a.JPG?w=3"), "");

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail > 0 ? 1 : 0);
    }

    /** No card of ours loads anything from outside: every page, style and pack in the app. */
    static void shippedCards() throws Exception {
        int[] seen = new int[1];
        for (String root : new String[]{"app/src/main/assets", "studiokit/src/main/assets"}) {
            java.nio.file.Path top = java.nio.file.Paths.get(root);
            if (!java.nio.file.Files.isDirectory(top)) continue;
            try (java.util.stream.Stream<java.nio.file.Path> all = java.nio.file.Files.walk(top)) {
                for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) all::iterator) {
                    if (!f.toString().matches("(?i).*\\.(html?|css|svg|json|md)")) continue;
                    // A card inside a pack's JSON has its quotes escaped.
                    String text = new String(java.nio.file.Files.readAllBytes(f), "UTF-8").replace("\\\"", "\"").replace("\\/", "/");
                    boolean clean = !SlideOffline.wantsOutside(text);
                    if (f.toString().endsWith(".html") || !clean) check("shipped, asks for nothing outside: " + f, clean, "");
                    seen[0]++;
                }
            }
        }
        check("shipped: there were files to look at (" + seen[0] + ")", seen[0] > 100, "");
    }

    static String page(String more) {
        return "<!doctype html><html><body><div id=\"stage\"><div id=\"a\">HELLO</div></div>" + more + "<script>const tl = gsap.timeline({paused:true});"
                + "tl.to('#a',{x:9,duration:1});Faditor.register(tl, 1000);</script></body></html>";
    }

    static void asked(String said, String place, boolean yes) {
        check((yes ? "asked for: " : "not asked for: ") + said, SlideOffline.askedFor(said, place) == yes, place);
    }

    static void wants(String what, String html, boolean yes) {
        check((yes ? "noticed: " : "left alone: ") + what, SlideOffline.wantsOutside(html) == yes, html);
    }
}
