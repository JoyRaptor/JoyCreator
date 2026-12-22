import cc.joycreator.updates.Fetcher;
import cc.joycreator.updates.HttpReply;
import cc.joycreator.updates.NotesBlock;
import cc.joycreator.updates.NotesParser;
import cc.joycreator.updates.NotesSpan;
import cc.joycreator.updates.OnlineNotes;
import cc.joycreator.updates.ReadProgress;
import cc.joycreator.updates.ReleaseVersion;
import cc.joycreator.updates.UpdateAnswer;
import cc.joycreator.updates.UpdateChecker;
import cc.joycreator.updates.WebLinks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The pure half of "What's New" and the update prompt: version order, the release feed, the checker, the notes. */
public class UpdatesTest {

    private static int passed = 0, failed = 0;

    private static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name); }
    }

    private static void eq(String name, Object want, Object got) {
        boolean ok = Objects.equals(want, got);
        check(ok ? name : name + "  (want " + want + ", got " + got + ")", ok);
    }

    private interface Body { void run() throws Exception; }

    private static void group(String name, Body body) {
        try { body.run(); }
        catch (Throwable t) { check(name + " threw " + t, false); }
    }

    /** A fetcher that answers from memory and remembers what it was asked. */
    private static final class Fake implements Fetcher {
        int status = 200;
        String body = "";
        IOException error;
        RuntimeException crash;
        final List<String> asked = new ArrayList<>();

        @Override public HttpReply get(String url) throws IOException {
            asked.add(url);
            if (error != null) throw error;
            if (crash != null) throw crash;
            return new HttpReply(status, body);
        }
    }

    private static String entry(String tag) {
        return "  <entry>\n    <id>tag:github.com,2008:Repository/1/" + tag + "</id>\n"
                + "    <title>" + tag + "</title>\n  </entry>\n";
    }

    private static String feed(String... tags) {
        StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n"
                + "  <id>tag:github.com,2008:https://github.com/JoyRaptor/JoyCreator/releases</id>\n"
                + "  <title>Release notes</title>\n");
        for (String t : tags) b.append(entry(t));
        return b.append("</feed>\n").toString();
    }

    private static final String PAGE = "https://github.com/JoyRaptor/JoyCreator/releases/tag/";

    private static void versions() {
        check("patch is newer", ReleaseVersion.isNewer("4.0.0", "4.0.1"));
        check("minor is numeric, not text", ReleaseVersion.isNewer("4.9.0", "4.10.0"));
        check("major wins", ReleaseVersion.isNewer("4.9.9", "5.0.0"));
        check("older is not newer", !ReleaseVersion.isNewer("4.0.1", "4.0.0"));
        check("same is not newer", !ReleaseVersion.isNewer("4.0.0", "4.0.0"));
        check("final is newer than its beta", ReleaseVersion.isNewer("4.0.0-beta10", "4.0.0"));
        check("beta is not newer than final", !ReleaseVersion.isNewer("4.0.0", "4.0.0-beta10"));
        check("beta 10 is newer than beta 9", ReleaseVersion.isNewer("4.0.0-beta9", "4.0.0-beta10"));
        check("beta without number is beta 1", ReleaseVersion.isNewer("4.0.0-beta", "4.0.0-beta2"));
        check("beta equals beta1", !ReleaseVersion.isNewer("4.0.0-beta", "4.0.0-beta1")
                && !ReleaseVersion.isNewer("4.0.0-beta1", "4.0.0-beta"));
        check("beta is case-insensitive", ReleaseVersion.isNewer("4.0.0-BETA2", "4.0.0-Beta3"));
        check("next beta beats older final", ReleaseVersion.isNewer("4.0.0", "4.0.1-beta1"));
        check("other suffix counts as final", ReleaseVersion.isNewer("4.0.0-beta3", "4.0.0-rc1")
                && !ReleaseVersion.isNewer("4.0.0", "4.0.0-rc1"));
        check("garbage counts as 0.0.0", ReleaseVersion.isNewer("nonsense", "0.0.1")
                && !ReleaseVersion.isNewer("0.0.0", "nonsense"));
        check("two numbers only is 0.0.0", !ReleaseVersion.isNewer("1.0.0", "9.9"));
        check("huge numbers do not crash", ReleaseVersion.isNewer("4.0.0", "99999999999999999999.0.0"));
        check("null is never newer", !ReleaseVersion.isNewer(null, "9.0.0") && !ReleaseVersion.isNewer("1.0.0", null));
    }

    private static void feeds() {
        Fake f = new Fake();
        f.body = feed("nightly-7", "v4.2.0-beta2", "v4.1.0", "v4.2.0-beta1", "v4.0.0");
        UpdateChecker c = new UpdateChecker(f, false);
        check("no answer before the first check", c.lastAnswer() == null);
        UpdateAnswer a = c.check("4.0.0");
        eq("asks the release feed", "https://github.com/JoyRaptor/JoyCreator/releases.atom", f.asked.get(0));
        eq("first stable", "4.1.0", a.stableVersion);
        eq("stable page", PAGE + "v4.1.0", a.stableUrl);
        eq("first beta", "4.2.0-beta2", a.betaVersion);
        eq("beta page", PAGE + "v4.2.0-beta2", a.betaUrl);
        check("both newer", a.hasStable && a.hasBeta && a.hasAnyUpdate() && !a.failed);
        check("answer is remembered", c.lastAnswer() == a);

        a = c.check("4.1.0");
        check("running the stable: only the beta is news", !a.hasStable && a.hasBeta && a.hasAnyUpdate());
        eq("stable still reported", "4.1.0", a.stableVersion);
        a = c.check("4.2.0");
        check("running ahead: nothing", !a.hasStable && !a.hasBeta && !a.hasAnyUpdate() && !a.failed);

        f.body = feed("nightly", "release-9.0.0");
        a = c.check("4.0.0");
        check("non-v tags and the feed id are not releases",
                a.stableVersion == null && a.betaVersion == null && a.stableUrl == null && a.betaUrl == null
                        && !a.hasAnyUpdate() && !a.failed);
        f.body = "<feed><id>tag:github.com,2008:https://github.com/x/y/v9.9.9</id></feed>";
        check("a feed-level id that looks like a tag is ignored", c.check("1.0.0").stableVersion == null);
        f.body = feed();
        a = c.check("4.0.0");
        check("empty feed is not a failure", !a.failed && !a.hasAnyUpdate());
        f.body = feed("v5.0.0-BETA");
        a = c.check("4.0.0");
        check("upper-case beta is a beta", a.stableVersion == null && "5.0.0-BETA".equals(a.betaVersion));
    }

    private static void failures() {
        Fake f = new Fake();
        f.body = feed("v9.0.0");
        UpdateChecker c = new UpdateChecker(f, false);
        UpdateAnswer good = c.check("4.0.0");
        f.status = 503;
        UpdateAnswer a = c.check("4.0.0");
        check("status other than 200 is a failure", a.failed && !a.hasAnyUpdate() && a.stableVersion == null);
        check("a failure keeps the last good answer", c.lastAnswer() == good);
        f.status = 200;
        f.error = new IOException("offline");
        check("network error is a failure", c.check("4.0.0").failed);
        f.error = null;
        f.crash = new SecurityException("no permission");
        check("a crashing fetch is a failure, not a crash", c.check("4.0.0").failed);
        UpdateChecker fresh = new UpdateChecker(f, false);
        fresh.check("4.0.0");
        check("only failures: nothing remembered", fresh.lastAnswer() == null);
    }

    private static void playBuild() {
        Fake f = new Fake();
        f.body = feed("v9.0.0", "v9.1.0-beta1");
        UpdateAnswer a = new UpdateChecker(f, true).check("1.0.0");
        check("Play build offers nothing and is not a failure", !a.failed && !a.hasAnyUpdate()
                && a.stableVersion == null && a.betaVersion == null);
        check("Play build never fetches the feed", f.asked.isEmpty());
        check("Play build has no online notes", OnlineNotes.fetch(f, true) == null);
        check("Play build never fetches the notes", f.asked.isEmpty());
    }

    private static void onlineNotes() {
        Fake f = new Fake();
        f.body = "# Hi";
        eq("online notes", "# Hi", OnlineNotes.fetch(f, false));
        eq("online notes address",
                "https://raw.githubusercontent.com/JoyRaptor/JoyCreator/joy-creator/CHANGELOG.md", f.asked.get(0));
        f.status = 404;
        check("not 200: no notes", OnlineNotes.fetch(f, false) == null);
        f.status = 200;
        f.error = new IOException("offline");
        check("network error: no notes", OnlineNotes.fetch(f, false) == null);
    }

    private static String kinds(List<NotesBlock> blocks) {
        StringBuilder b = new StringBuilder();
        for (NotesBlock x : blocks) {
            if (b.length() > 0) b.append(' ');
            b.append(x.kind);
            if (x.kind == NotesBlock.Kind.HEADING) b.append(x.level);
        }
        return b.toString();
    }

    private static void notes() {
        List<NotesBlock> n = NotesParser.parse("<!--\n# hidden\n- hidden\n-->\n# One\r\n## Two\n### Three\n"
                + "- point\n---\n![a demo](demo.png)\n\nfirst line\nsame paragraph\n\nnext 🎉\n#### four");
        eq("block kinds", "HEADING1 HEADING2 HEADING3 BULLET DIVIDER PICTURE PARAGRAPH PARAGRAPH", kinds(n));
        eq("heading text", "One", n.get(0).text());
        eq("bullet text", "point", n.get(3).text());
        eq("picture file", "demo.png", n.get(5).picture);
        eq("picture words", "a demo", n.get(5).alt);
        eq("lines join into a paragraph", "first line same paragraph", n.get(6).text());
        eq("emoji pass through; four hashes is plain", "next 🎉 #### four", n.get(7).text());
        eq("inline comment hidden", "ab", NotesParser.parse("a<!-- x -->b").get(0).text());
        eq("unclosed comment hides the rest", 1, NotesParser.parse("seen\n\n<!-- never\n# closed").size());
        check("empty and null give no blocks", NotesParser.parse("").isEmpty() && NotesParser.parse(null).isEmpty());
        check("a picture outside the notes folder is dropped", NotesParser.parse(
                "![x](../secret.png)\n![x](/etc/p.png)\n![x](http://host/p.png)").isEmpty());

        List<NotesSpan> s = NotesParser.parse("see **the [site](https://example.org/a_(b))** now").get(0).spans;
        StringBuilder shape = new StringBuilder();
        for (NotesSpan x : s) shape.append('[').append(x.text).append('|').append(x.bold).append('|').append(x.url).append(']');
        eq("bold and link", "[see |false|null][the |true|null][site|true|https://example.org/a_(b)][ now|false|null]",
                shape.toString());
        eq("a lone ** stays", "2 ** 3", NotesParser.parse("2 ** 3").get(0).text());
        NotesBlock js = NotesParser.parse("[tap](javascript:alert(1))").get(0);
        check("non-web link stays plain text", js.text().equals("[tap](javascript:alert(1))")
                && js.spans.size() == 1 && js.spans.get(0).url == null);

        String hostile = "<script>alert('x')</script> <b>no</b> &amp;";
        NotesBlock h = NotesParser.parse(hostile).get(0);
        check("hostile markup stays plain text", h.kind == NotesBlock.Kind.PARAGRAPH && h.text().equals(hostile)
                && h.spans.size() == 1 && !h.spans.get(0).bold && h.spans.get(0).url == null);
    }

    private static void realChangelog() throws IOException {
        String md = new String(Files.readAllBytes(Paths.get("app/src/main/assets/changelog/main.md")),
                StandardCharsets.UTF_8);
        List<NotesBlock> n = NotesParser.parse(md);
        check("real notes parse", n.size() > 3);
        check("real notes open with a heading", n.get(0).kind == NotesBlock.Kind.HEADING && n.get(0).level == 1);
        boolean leaked = false, bullet = false;
        for (NotesBlock b : n) {
            String t = b.text();
            leaked |= t.contains("<!--") || t.contains("-->") || t.contains("CHANGELOG FORMAT");
            bullet |= b.kind == NotesBlock.Kind.BULLET;
        }
        check("the format guide comment is hidden", !leaked);
        check("real notes have bullets", bullet);
        // SH2-m: the first Play release's What's New names every room by its final name, and no old one.
        String all = md.substring(md.indexOf("-->") + 3);
        for (String room : new String[]{"JoyBrush", "Studio", "MusicScape", "TitleScreen", "Avatar", "Sprite Lab",
                "Capture", "Library", "Joybot"}) {
            check("real notes name " + room, all.contains(room));
        }
        for (String old : new String[]{"VisLab", "TextLab", "FadCam"}) {
            check("real notes never say " + old, !all.contains(old));
        }
    }

    private static void smallRules() {
        check("http and https are web links", WebLinks.isWeb("http://a.b") && WebLinks.isWeb("HTTPS://a.b"));
        check("other schemes are not", !WebLinks.isWeb("file:///x") && !WebLinks.isWeb("intent://x")
                && !WebLinks.isWeb(null) && !WebLinks.isWeb(""));
        eq("bad address falls back", "https://d", WebLinks.orElse(null, "https://d"));
        eq("good address kept", "https://a", WebLinks.orElse("https://a", "https://d"));
        check("short notes count as read", ReadProgress.fraction(0, 500, 300) == 1f);
        check("nothing laid out yet reads as zero", ReadProgress.fraction(0, 0, 0) == 0f);
        check("top of long notes shows the visible share", ReadProgress.fraction(0, 250, 1000) == 0.25f);
        check("bottom is complete", ReadProgress.fraction(750, 250, 1000) == 1f);
        check("overscroll is clamped", ReadProgress.fraction(900, 250, 1000) == 1f);
    }

    public static void main(String[] args) {
        group("version order", UpdatesTest::versions);
        group("feed parsing", UpdatesTest::feeds);
        group("failed fetch", UpdatesTest::failures);
        group("Play build", UpdatesTest::playBuild);
        group("online notes", UpdatesTest::onlineNotes);
        group("notes parser", UpdatesTest::notes);
        group("real changelog", UpdatesTest::realChangelog);
        group("small rules", UpdatesTest::smallRules);
        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
