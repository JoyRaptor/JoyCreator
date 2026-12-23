import com.fadcam.ui.faditor.slides.SlideContract;
import com.fadcam.ui.faditor.slides.SlideDesigns;
import com.fadcam.ui.faditor.slides.SlideOffline;

/**
 * A slide stays on the phone: what counts as outside, what is put in the page before it is drawn, and the
 * note where a picture was left out. The real WebView is OutsideWorldTest's (cloud emulator).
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
        String plain = SlideContract.buildFallbackHtml(1080, 1920, SlideContract.MODE_FULLSCREEN, "Hi https://example.com", 3000);
        check("the built-in slide wants nothing", !SlideOffline.wantsOutside(plain), "");
        for (String kind : SlideDesigns.KINDS) for (String mood : SlideDesigns.MOODS) {
            String h = SlideDesigns.build(1080, 1920, kind, mood, "Hello", 3000, false);
            check("a designed slide wants nothing: " + kind + " " + mood, !SlideOffline.wantsOutside(h), "");
        }

        // ── the page as it is drawn
        String page = "<!doctype html>\n<!-- faditor-slide-contract v1 -->\n<html lang=\"en\"><head><title>x</title></head><body>B</body></html>";
        String g = SlideOffline.guarded(page);
        check("guard: right after the doctype, before anything of the slide's",
                g.startsWith("<!doctype html><meta http-equiv=\"Content-Security-Policy\""), g);
        check("guard: the slide itself is untouched", g.endsWith(page.substring("<!doctype html>".length())), g);
        check("guard: no lines out", g.contains("connect-src 'none'") && g.contains("frame-src 'none'"), g);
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

    static void wants(String what, String html, boolean yes) {
        check((yes ? "noticed: " : "left alone: ") + what, SlideOffline.wantsOutside(html) == yes, html);
    }
}
