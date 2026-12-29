import cc.joycreator.wiki.CardCredit;
import cc.joycreator.wiki.CardPlace;
import cc.joycreator.wiki.ExplainerCard;
import cc.joycreator.wiki.WikiApi;
import cc.joycreator.wiki.WikiFinder;
import cc.joycreator.wiki.WikiFinder.NoPicture;
import cc.joycreator.wiki.WikiFinder.Trouble;
import cc.joycreator.wiki.WikiNet;
import cc.joycreator.wiki.WikiSource;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LayerSplit;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** P122, off device: a card from a Wikipedia article, from recorded answers. See run-wikicard.sh. */
public class WikiCardTest extends WorkLossStorageTest {

    static final File FIXTURES = new File("tools/jvm-harness/fixtures/wiki");

    /** Answers by a piece of the address; anything else is a fault of the test. Also keeps what was asked. */
    static final class Recorded implements WikiNet {
        final Map<String, Answer> answers = new LinkedHashMap<>();
        final List<String> asked = new ArrayList<>();

        Recorded with(String piece, String file) throws Exception {
            answers.put(piece, Answer.ok(Files.readAllBytes(new File(FIXTURES, file).toPath())));
            return this;
        }

        Recorded with(String piece, Answer a) { answers.put(piece, a); return this; }

        @Override public Answer get(String address, boolean picture) {
            asked.add(address);
            for (Map.Entry<String, Answer> e : answers.entrySet()) if (address.contains(e.getKey())) return e.getValue();
            throw new AssertionError("asked for something not recorded: " + address);
        }

        @Override public void stop() { }
    }

    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    static final CardCredit.Words WORDS = new CardCredit.Words() {
        @Override public String text(String title) { return "Adapted and shortened from \u201c" + title + "\u201d by Wikipedia contributors"; }
        @Override public String picture(String name, String author) { return "Picture: " + name + " by " + author; }
        @Override public String pictureChanged() { return "changed"; }
    };

    /** Letters half as wide as high, Chinese and Japanese ones square; lines break at spaces only, as in TextBoxRenderer. */
    static final ExplainerCard.Measure RULER = (o, h, out) -> size(o, h, 1f, out);

    /** @param wider the preview and the film draw at other sizes than the one measured, and each letter is rounded to whole pixels */
    static int size(TextOverlayItem o, float h, float wider, float[] out) {
        float em = o.getSizeFraction() * h, wrap = o.getWrapEm() > 0 ? o.getWrapEm() : Float.MAX_VALUE, widest = 0;
        int lines = 0;
        for (String line : o.getText().split("\n", -1)) {
            float x = 0;
            lines++;
            for (String word : line.split(" ", -1)) {
                float w = em(word) * wider;
                if (x > 0 && x + 0.5f + w > wrap + 0.001f) { lines++; x = w; } else x += (x > 0 ? 0.5f : 0) + w;
                widest = Math.max(widest, x);
            }
        }
        out[0] = (widest + 0.7f) * em;
        out[1] = (lines * 1.25f + 0.7f) * em;
        return lines;
    }

    static float em(String s) {
        float n = 0;
        for (int i = 0; i < s.length(); i++) n += s.charAt(i) >= 0x2E80 && s.charAt(i) < 0xFF61 ? 1f : 0.5f;
        return n;
    }

    static byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static Recorded article(String file, String picture) throws Exception {
        Recorded r = new Recorded().with("prop=extracts", file);
        if (picture != null) r.with("prop=imageinfo", picture);
        return r.with("wikimedia.org/wikipedia/commons", WikiNet.Answer.ok(JPEG));
    }

    static WikiFinder.Article open(String lang, String file, String picture) throws Exception {
        return new WikiFinder(article(file, picture)).open(lang, "X").article;
    }

    static WikiSource source(WikiFinder.Article a) {
        return new WikiSource("card-1", WikiSource.CREDIT, a.source, a.picture == null ? null : a.pictureSource("p1.jpg"));
    }

    static List<TextOverlayItem> card(WikiFinder.Article a, float w, float h, float aspect) {
        WikiSource s = source(a);
        return new ExplainerCard(w, h, RULER).build(s, a.points, a.rightToLeft, "file:///panel.png",
                a.picture == null ? null : "file:///project/assets/p1.jpg", aspect, CardCredit.of(s, false, WORDS));
    }

    static TextOverlayItem role(List<TextOverlayItem> all, String role) {
        for (TextOverlayItem o : all) if (o.getWikiSource() != null && role.equals(o.getWikiSource().role)) return o;
        return null;
    }

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("wiki-card").toFile();
        searching();
        reading();
        points();
        pictures();
        troubles();
        layout();
        longWords();
        shortenedRightToLeft();
        ordinaryTitles();
        hyphens();
        credit();
        placing();
        saving();
        stamping();
        zipping();
        if (args.length > 0) forOlderApp(new File(args[0]));
        System.out.println("WikiCardTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    static void searching() throws Exception {
        Recorded r = new Recorded().with("generator=search", "search_en.json");
        WikiFinder.Found f = new WikiFinder(r).search("en", " axolotl & co ");
        check(f.choices.size() == 10 && f.choices.get(0).title.equals("Axolotl") && f.choices.get(1).title.equals("Axolotl (disambiguation)"),
                "search: in the search's own order, best first");
        check(f.choices.get(0).about.equals("Species of salamander") && !f.choices.get(0).manyMeanings && f.choices.get(1).manyMeanings,
                "search: each with its line, a page of several meanings marked");
        check(r.asked.size() == 1 && r.asked.get(0).startsWith("https://en.wikipedia.org/w/api.php?") && r.asked.get(0).endsWith("gsrsearch=axolotl+%26+co"),
                "search: one question, the words safely packed: " + r.asked);
        check(new WikiFinder(new Recorded().with("generator=search", "search_none.json")).search("en", "zzxq").trouble == Trouble.NOTHING_FOUND,
                "search: nothing found is said so");
        check(new WikiFinder(new Recorded()).search("en", "  ").trouble == Trouble.NOTHING_FOUND, "search: no words, no question asked");
        boolean refused = false;
        try { new WikiFinder(new Recorded()).search("evil.example/", "x"); } catch (IllegalArgumentException e) { refused = true; }
        check(refused, "search: only a language code gets into the address");
        check(WikiApi.userAgent("1.2").equals("JoyCreator/1.2 (https://github.com/JoyRaptor/JoyCreator)"), "the app names itself as Wikimedia asks");
    }

    static void reading() throws Exception {
        WikiFinder.Article a = open("en", "article_en.json", "picture_axolotl.json");
        check(a.source.title.equals("Axolotl") && a.source.revision == 1392282753L && a.source.link().equals("en.wikipedia.org/?oldid=1392282753"),
                "article: its title and the very version read");
        check(a.source.licence.equals("CC BY-SA 4.0") && a.source.licenceUrl.equals("creativecommons.org/licenses/by-sa/4.0"),
                "article: the licence is the one the site states");
        check(a.noPicture == NoPicture.HAS_ONE && a.extension.equals("jpg") && a.picture == JPEG, "article: with its picture");
        check(open("ar", "article_ar.json", "picture_local.json").rightToLeft && !a.rightToLeft, "article: right to left is known");

        String other = new String(Files.readAllBytes(new File(FIXTURES, "article_en.json").toPath()), StandardCharsets.UTF_8)
                .replace("licenses/by-sa/4.0", "licenses/by-nc/4.0");
        check(new WikiFinder(new Recorded().with("prop=extracts", WikiNet.Answer.ok(bytes(other)))).open("en", "X").trouble == Trouble.LICENCE,
                "article: under a licence the card does not know, there is no card");

        Recorded m = new Recorded().with("generator=links", "meanings_mercury.json").with("prop=extracts", "article_mercury.json");
        WikiFinder.Found f = new WikiFinder(m).open("en", "Mercury");
        check(f.article == null && f.choices.size() == 40, "several meanings: a list to choose from, not a card");
        check(f.choices.get(0).title.equals("Mercury (planet)") && f.choices.get(0).about.equals("the closest planet to the Sun")
                        && f.choices.get(1).title.equals("Mercury (element)") && f.choices.get(2).title.equals("Mercury (mythology)"),
                "several meanings: in the page's order, with its words: " + f.choices.get(0).title + " / " + f.choices.get(0).about);
    }

    static void points() throws Exception {
        String en = new String(Files.readAllBytes(new File(FIXTURES, "article_en.json").toPath()), StandardCharsets.UTF_8);
        List<String> p = open("en", "article_en.json", "picture_axolotl.json").points;
        check(p.size() == 4 && p.get(0).startsWith("The axolotl (from Classical Nahuatl") && p.get(0).endsWith("is a species of mole salamander."),
                "points: the opening sentence first, whole: " + p.get(0));
        check(p.get(1).startsWith("The term \"axolotl\" is") && p.get(2).startsWith("A sexually mature adult axolotl"),
                "points: then the first sentence of each section");
        String words = JsonParser.parseString(en).getAsJsonObject().getAsJsonObject("query").getAsJsonArray("pages").get(0)
                .getAsJsonObject().get("extract").getAsString();
        for (int i = 1; i < p.size(); i++) check(words.contains(p.get(i)), "points: word for word from the article: " + p.get(i));

        List<String> ar = open("ar", "article_ar.json", "picture_local.json").points;
        check(ar.size() == 4 && ar.get(0).endsWith("\u0627\u0644\u0645\u0637\u062d\u0648\u0646\u0629."), "points: Arabic sentences end where they end: " + ar);
        List<String> ja = open("ja", "article_ja.json", "picture_fuji.json").points;
        check(ja.size() >= 3 && ja.get(0).endsWith("\u6d3b\u706b\u5c71\u3067\u3042\u308b\u3002"), "points: Japanese sentences too: " + ja);

        List<String> s = cc.joycreator.wiki.MainPoints.of("Dr. A. B. Smith (b. 3.5 miles from St. Ives) was a painter of the sea. Second one is here for good measure.\n\n"
                + "== See also ==\nThis sentence is about the article and never belongs on a card.\n\n== Works ==\nNor does anything that stands after it, whatever it says.");
        check(s.size() == 2 && s.get(0).endsWith("painter of the sea.") && s.get(1).startsWith("Second one"),
                "points: a stop in a name, a number or brackets ends nothing; the back matter is left out: " + s);
        s = cc.joycreator.wiki.MainPoints.of("The house (built in 1900. Nobody knows by whom) stands on the hill. It is empty.");
        check(s.get(0).endsWith("on the hill."), "points: a whole sentence inside brackets does not end the one around it: " + s);
        StringBuilder endless = new StringBuilder("It");
        for (int i = 0; i < 200; i++) endless.append(" goes on");
        s = cc.joycreator.wiki.MainPoints.of(endless + ".");
        check(s.size() == 1 && s.get(0).length() <= 360 && s.get(0).matches(".* (goes|on)\u2026"), "points: only an endless opening is cut, at a word, with a sign of it");
        check(cc.joycreator.wiki.MainPoints.of("").isEmpty(), "points: none from nothing");
    }

    static void pictures() throws Exception {
        WikiSource.Picture p = open("en", "article_en.json", "picture_axolotl.json").pictureSource("p1.jpg");
        check(p.name.equals("Axolotl ganz") && p.author.equals("LoKiLeCh") && p.licence.equals("CC BY-SA 3.0")
                        && p.licenceUrl.equals("creativecommons.org/licenses/by-sa/3.0") && p.link.equals("commons.wikimedia.org/?curid=3513307"),
                "picture: name, author, licence, its address and the file's page");
        Recorded r = article("article_en.json", "picture_axolotl.json");
        new WikiFinder(r).open("en", "Axolotl");
        check(r.asked.size() == 3 && r.asked.get(2).startsWith("https://thumb.wikimedia.org/") && r.asked.get(2).contains("/1280px-"),
                "picture: a size Wikimedia keeps ready, asked for last");
        check(open("en", "article_en.json", "picture_fuji.json").pictureSource("f").licence.equals("CC0"), "picture: CC0 may be used");
        check(open("en", "article_en.json", "picture_cover.json").pictureSource("f").author.equals("Espen Franck-Nielsen"), "picture: a small original may be used");

        r = article("article_en.json", "picture_local.json");
        WikiFinder.Article a = new WikiFinder(r).open("en", "X").article;
        check(a.picture == null && a.noPicture == NoPicture.NOT_REUSABLE && a.pictureSource("f") == null && r.asked.size() == 2,
                "picture: one under fair use is never loaded, the card is made without it, and it says why");
        check(open("en", "article_en.json", "picture_logo.json").noPicture == NoPicture.NOT_REUSABLE, "picture: a trademark is not used");
        String ok = new String(Files.readAllBytes(new File(FIXTURES, "picture_axolotl.json").toPath()), StandardCharsets.UTF_8);
        String[][] no = {{"cc-by-sa-3.0", "cc-by-nc-3.0", "for non-commercial use only"}, {"cc-by-sa-3.0", "cc-by-nd-3.0", "never to be changed"},
                {"cc-by-sa-3.0", "gfdl", "a licence that wants its whole text along"}, {"LoKiLeCh", "", "with no author"},
                {"LoKiLeCh", "Unknown author", "whose author is not known"}, {"http://creativecommons.org/licenses/by-sa/3.0/", "", "whose licence has no address"},
                {"\"shared\"", "\"local\"", "kept by one wiki alone"}};
        for (String[] n : no) {
            Recorded one = new Recorded().with("prop=extracts", "article_en.json").with("prop=imageinfo", WikiNet.Answer.ok(bytes(ok.replace(n[0], n[1]))));
            check(new WikiFinder(one).open("en", "X").article.noPicture == NoPicture.NOT_REUSABLE, "picture: no to one " + n[2]);
        }
        String none = new String(Files.readAllBytes(new File(FIXTURES, "article_en.json").toPath()), StandardCharsets.UTF_8).replace("\"pageimage\"", "\"x\"");
        check(new WikiFinder(new Recorded().with("prop=extracts", WikiNet.Answer.ok(bytes(none)))).open("en", "X").article.noPicture == NoPicture.NONE_FREE,
                "picture: an article without one still makes a card");
    }

    static void troubles() throws Exception {
        Object[][] all = {{WikiNet.How.NO_INTERNET, Trouble.NO_INTERNET}, {WikiNet.How.TOO_SLOW, Trouble.TOO_SLOW}, {WikiNet.How.BUSY, Trouble.BUSY},
                {WikiNet.How.STOPPED, Trouble.STOPPED}, {WikiNet.How.SITE_ERROR, Trouble.SITE}, {WikiNet.How.WRONG_KIND, Trouble.SITE}};
        for (Object[] t : all) {
            Recorded r = new Recorded().with("api.php", WikiNet.Answer.failed((WikiNet.How) t[0]));
            check(new WikiFinder(r).search("en", "x").trouble == t[1] && new WikiFinder(r).open("en", "x").trouble == t[1], "trouble: " + t[0]);
        }
        check(new WikiFinder(new Recorded().with("prop=extracts", "article_missing.json")).open("en", "x").trouble == Trouble.NOTHING_FOUND,
                "trouble: no such article");
        for (String junk : new String[]{"<html>", "[]", "{\"error\":{\"code\":\"x\"}}", ""}) {
            Recorded r = new Recorded().with("api.php", WikiNet.Answer.ok(bytes(junk)));
            check(new WikiFinder(r).search("en", "x").trouble == Trouble.SITE && new WikiFinder(r).open("en", "x").trouble == Trouble.SITE,
                    "trouble: an answer that is none: " + junk);
        }
        Recorded r = new Recorded().with("prop=extracts", "article_en.json").with("prop=imageinfo", "picture_axolotl.json")
                .with("thumb.wikimedia.org", WikiNet.Answer.failed(WikiNet.How.TOO_SLOW));
        WikiFinder.Article a = new WikiFinder(r).open("en", "x").article;
        check(a != null && a.noPicture == NoPicture.NOT_LOADED && a.pictureSource("f") == null, "trouble: only the picture fails: a card without it");
        r.with("thumb.wikimedia.org", WikiNet.Answer.ok(bytes("<html>Not a picture at all</html>")));
        check(new WikiFinder(r).open("en", "x").article.noPicture == NoPicture.NOT_LOADED, "trouble: a page that calls itself a picture is not one");
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 0};
        r.with("thumb.wikimedia.org", WikiNet.Answer.ok(png));
        check(new WikiFinder(r).open("en", "x").article.extension.equals("png"), "picture: named for what its bytes are, not for its address");
        r.with("thumb.wikimedia.org", WikiNet.Answer.failed(WikiNet.How.STOPPED));
        check(new WikiFinder(r).open("en", "x").trouble == Trouble.STOPPED, "trouble: stopped while the picture loads is stopped");
    }

    static void layout() throws Exception {
        WikiFinder.Article en = open("en", "article_en.json", "picture_axolotl.json");
        String all = new String(Files.readAllBytes(new File(FIXTURES, "article_en.json").toPath()), StandardCharsets.UTF_8);
        StringBuilder title = new StringBuilder();
        for (int i = 0; i < 30; i++) title.append("Extraordinarily long ");
        WikiFinder.Article longest = new WikiFinder(new Recorded().with("prop=imageinfo", "picture_axolotl.json")
                .with("thumb.wikimedia.org", WikiNet.Answer.ok(JPEG))
                .with("prop=extracts", WikiNet.Answer.ok(bytes(all.replace("\"title\": \"Axolotl\"", "\"title\": \"" + title.toString().trim() + "\""))))).open("en", "x").article;
        check(longest.source.title.length() > 500, "layout: (the long title is long)");
        Object[][] cards = {{"English", en}, {"no picture", open("en", "article_en.json", "picture_local.json")}, {"Arabic", open("ar", "article_ar.json", "picture_fuji.json")},
                {"Japanese", open("ja", "article_ja.json", "picture_fuji.json")}, {"long title", longest}};
        float[][] frames = {{1920, 1080}, {1080, 1920}, {1080, 1080}, {1080, 1350}, {2520, 1080}};
        for (Object[] c : cards) for (float[] f : frames) for (float aspect : new float[]{1.79f, 0.5f}) {
            WikiFinder.Article a = (WikiFinder.Article) c[1];
            List<TextOverlayItem> card = card(a, f[0], f[1], aspect);
            String what = c[0] + " " + (int) f[0] + "x" + (int) f[1] + " picture " + aspect;
            check(role(card, WikiSource.TITLE) != null && role(card, WikiSource.POINTS) != null && role(card, WikiSource.CREDIT) != null
                    && (role(card, WikiSource.PICTURE) != null) == (a.picture != null), "layout: every part is there: " + what);
            check(card.get(0).getWikiSource() == null && card.get(0).isImage(), "layout: the panel is behind it all: " + what);
            TextOverlayItem points = role(card, WikiSource.POINTS);
            if (c[0].equals("Japanese")) check(size(points, f[1], 1f, new float[2]) == size(points, f[1], 1.03f, new float[2]),
                    "layout: no bullet left alone on its line when letters are drawn a little wider: " + what);
            for (float wider : new float[]{1f, 1.03f, 0.985f, 0.97f}) for (int i = 1; i < card.size(); i++) {
                float[] r = box(card.get(i), f, wider);
                steady("layout: " + what + " x" + wider, card.get(i), f, wider);
                check(inside(card.get(i), r, f), "layout: inside the frame: " + what + " " + card.get(i).getWikiSource().role + Arrays.toString(r));
                for (int k = 1; k < i; k++) {
                    float[] q = box(card.get(k), f, wider);
                    check(r[0] >= q[2] - 1 || q[0] >= r[2] - 1 || r[1] >= q[3] - 1 || q[1] >= r[3] - 1,
                            "layout: nothing lies on anything: " + what + (wider == 1f ? "" : ", letters drawn x" + wider) + " " + card.get(i).getWikiSource().role + " / " + card.get(k).getWikiSource().role);
                }
            }
        }
        List<TextOverlayItem> ar = card(open("ar", "article_ar.json", "picture_fuji.json"), 1920, 1080, 1.5f), left = card(en, 1920, 1080, 1.5f);
        check(role(ar, WikiSource.PICTURE).getCenterX() < 0.5f && role(left, WikiSource.PICTURE).getCenterX() > 0.5f, "layout: a right-to-left card is mirrored");
        check(TextOverlayItem.ALIGN_RIGHT.equals(role(ar, WikiSource.POINTS).getTextAlign()), "layout: and its words stand on the right");
        List<TextOverlayItem> ja = card(open("ja", "article_ja.json", "picture_fuji.json"), 1080, 1920, 1.5f);
        check(role(ja, WikiSource.POINTS).getText().replaceAll("\\s", "").contains("\u65e5\u672c\u306e\u6d3b\u706b\u5c71\u3067\u3042\u308b\u3002"),
                "layout: line breaks change no letter");
        check(ExplainerCard.readingMs(en.points) >= 6000 && ExplainerCard.readingMs(en.points) <= 30000, "layout: on screen as long as it takes to read");
    }

    /** Long titles and long points in three languages, in every shape of frame: nothing touches, no bullet alone, cut only after a word. */
    static void longWords() {
        String ja = "\u5bcc\u58eb\u5c71\u306f\u72ec\u7acb\u5cf0\u3067\u3088\u304f\u76ee\u7acb\u3061\u3001\u65e5\u672c\u306e\u6700\u9ad8\u5cf0\u3067\u3042\u308b\u3053\u3068\u304b\u3089\u305d\u306e\u9ad8\u3055\u304c\u6ce8\u76ee\u3055\u308c\u3066\u304d\u305f\u3002";
        String de = "Die Rindfleischetikettierungs\u00fcberwachungsaufgaben\u00fcbertragungsgesetzgebung und das Donaudampfschifffahrtsgesellschaftskapit\u00e4nspatent geh\u00f6ren zu den l\u00e4ngsten W\u00f6rtern der Sprache ";
        String ar = "\u0641\u064a \u0627\u0644\u0644\u063a\u0629 \u0627\u0644\u0639\u0631\u0628\u064a\u0629 \u062a\u062e\u0628\u0631\u0646\u0627 \u0627\u0644\u0642\u0648\u0627\u0645\u064a\u0633 \u0648\u0627\u0644\u0645\u0639\u0627\u062c\u0645 \u0628\u0623\u0646 \u0644\u0641\u0638 \u0627\u0644\u0642\u0647\u0648\u0629 \u0645\u0634\u062a\u0642 \u0645\u0646 \u0627\u0644\u0641\u0639\u0644 ";
        String[][] langs = {{"ja", ja}, {"de", de}, {"ar", ar}};
        float[][] frames = {{1920, 1080}, {1080, 1920}, {720, 1280}, {1080, 1080}, {1080, 1350}, {2520, 1080}, {1080, 2520}};
        for (String[] l : langs) for (int titleTimes : new int[]{1, 4}) for (int times : new int[]{2, 5}) for (float[] f : frames) for (float aspect : new float[]{0f, 1.79f, 0.5f}) {
            String title = again(l[1], titleTimes), point = again(l[1], times);
            WikiSource s = new WikiSource("c", WikiSource.CREDIT, new WikiSource.Article(l[0], title, 1, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0"),
                    aspect == 0f ? null : new WikiSource.Picture("Name", "Author", "CC BY 4.0", "creativecommons.org/licenses/by/4.0", "commons.wikimedia.org/?curid=1", "p1.jpg"));
            List<TextOverlayItem> card = new ExplainerCard(f[0], f[1], RULER).build(s, Arrays.asList(point, point, point, point), l[0].equals("ar"), "file:///panel.png",
                    aspect == 0f ? null : "file:///p1.jpg", aspect, CardCredit.of(s, false, WORDS));
            String what = l[0] + " title x" + titleTimes + " points x" + times + " " + (int) f[0] + "x" + (int) f[1] + " picture " + aspect;
            TextOverlayItem points = role(card, WikiSource.POINTS), head = role(card, WikiSource.TITLE);
            check(points != null && head != null, "long words: title and at least one point are there: " + what);
            if (points == null || head == null) continue;
            for (float wider : new float[]{1f, 1.03f, 0.985f, 0.97f}) {
                for (int i = 1; i < card.size(); i++) {
                    float[] r = box(card.get(i), f, wider);
                    steady("long words: " + what + " x" + wider, card.get(i), f, wider);
                    check(inside(card.get(i), r, f),
                            "long words: inside the frame: " + what + " " + card.get(i).getWikiSource().role + Arrays.toString(r));
                    for (int k = 1; k < i; k++) {
                        float[] q = box(card.get(k), f, wider);
                        check(r[0] >= q[2] - 1 || q[0] >= r[2] - 1 || r[1] >= q[3] - 1 || q[1] >= r[3] - 1,
                                "long words: nothing lies on anything: " + what + " x" + wider + " " + card.get(i).getWikiSource().role + " / " + card.get(k).getWikiSource().role);
                    }
                }
                check(!bulletAlone(points, wider), "long words: a bullet stands with its words: " + what + " x" + wider);
            }
            String said = points.getText().split("\n\n")[0].replace("-\n", "").replace("\n", "");
            check(said.length() >= Math.min(point.length(), 40), "long words: a point still says something: " + what + " [" + said + "]");
            check(head.getText().replace("\n", "").length() >= Math.min(title.length(), 30), "long words: so does the title: " + what + " [" + head.getText() + "]");
            check(points.getSizeFraction() * 1.15f <= head.getSizeFraction(),
                    "long words: the title is a clear step larger than the points: " + what + " " + points.getSizeFraction() + " / " + head.getSizeFraction());
            for (String p : points.getText().split("\n\n")) {
                check(cutAfterAWord(p.substring(2), point, l[0]), "long words: whole, or cut at the end of a word: " + what + " [" + p + "]");
            }
            check(cutAfterAWord(head.getText(), title, l[0]), "long words: the title too: " + what + " [" + head.getText() + "]");
        }
    }

    /** Real, ordinary titles: whole, never split, and large enough that the points keep their full size. */
    static void ordinaryTitles() {
        String[][] all = {
                {"de", "Kaffee", "Wiener Kaffeehaus", "Donaudampfschifffahrt", "Kaffee ist ein koffeinhaltiges Getr\u00e4nk aus ger\u00f6steten und gemahlenen Kaffeebohnen."},
                {"ja", "\u5bcc\u58eb\u5c71", "\u6771\u4eac\u30b9\u30ab\u30a4\u30c4\u30ea\u30fc", "\u65e5\u672c\u306e\u9244\u9053", "\u5bcc\u58eb\u5c71\u306f\u3001\u65e5\u672c\u306e\u6d3b\u706b\u5c71\u3067\u3042\u308b\u3002"},
                {"ar", "\u0642\u0647\u0648\u0629", "\u062a\u0627\u0631\u064a\u062e \u0645\u0635\u0631", "\u0627\u0644\u0642\u0647\u0648\u0629 \u0627\u0644\u0639\u0631\u0628\u064a\u0629", "\u0627\u0644\u0642\u0647\u0648\u0629 \u0645\u0634\u0631\u0648\u0628 \u064a\u062d\u0636\u0631 \u0639\u0646 \u0637\u0631\u064a\u0642 \u0646\u0642\u0639 \u062d\u0628\u0648\u0628 \u0627\u0644\u0628\u0646 \u0627\u0644\u0645\u062d\u0645\u0635\u0629 \u0648\u0627\u0644\u0645\u0637\u062d\u0648\u0646\u0629."}};
        float sizes = 0f;
        for (String[] l : all) for (int i = 1; i <= 3; i++) for (float[] f : new float[][]{{1920, 1080}, {1080, 1920}, {720, 1280}, {1080, 1080}}) for (float aspect : new float[]{0f, 1.5f}) {
            WikiSource s = new WikiSource("c", WikiSource.CREDIT, new WikiSource.Article(l[0], l[i], 1, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0"), null);
            List<TextOverlayItem> card = new ExplainerCard(f[0], f[1], RULER).build(s, Arrays.asList(l[4], l[4], l[4]), l[0].equals("ar"), "file:///panel.png",
                    aspect == 0f ? null : "file:///p1.jpg", aspect, CardCredit.of(s, false, WORDS));
            String what = l[0] + " " + i + " " + (int) f[0] + "x" + (int) f[1] + " picture " + aspect;
            TextOverlayItem head = role(card, WikiSource.TITLE), points = role(card, WikiSource.POINTS);
            float side = Math.min(f[0], f[1]) / f[1];
            check(head.getText().equals(l[i]), "ordinary title: whole and on one line: " + what + " [" + head.getText() + "]");
            check(head.getSizeFraction() >= 1.2f * 0.046f * side, "ordinary title: large: " + what + " " + head.getSizeFraction() / side);
            check(points.getSizeFraction() * 1.15f <= head.getSizeFraction(), "ordinary title: a clear step larger than the points: " + what);
            // Three do not fit under a picture in a square, not even at the smallest readable size.
            int wanted = f[0] == f[1] && aspect > 0f ? 2 : 3;
            check(points.getText().split("\n\n").length >= wanted && !points.getText().contains("-\n"), "ordinary title: its points are there, unsplit: " + what);
            float large = points.getSizeFraction() / side;
            check(large >= 0.06f || !larger(points, l[4], points.getText().split("\n\n").length, box(role(card, WikiSource.CREDIT), f)[1] - 0.03f * side * f[1] - box(points, f)[1], f),
                    "ordinary title: the points grow into the room there is: " + what + ", size " + large);
            check(large <= 0.0626f, "ordinary title: but no larger than sensible: " + what + ", size " + large);
            sizes += head.getSizeFraction() / side + points.getSizeFraction() / side;
        }
        System.out.println("ordinary cards: sizes of titles and points added up: " + sizes);
    }

    /** Whether this point, so many times, would also fit in that height a small step larger, with the room kept for letters drawn wider. */
    static boolean larger(TextOverlayItem now, String point, int times, float room, float[] f) {
        float px = now.getSizeFraction() * f[1], next = px * 1.04f, wrap = ((now.getWrapEm() + 0.7f) * px / next - 0.7f) * 0.95f;
        int lines;
        if (point.indexOf(' ') < 0) lines = (int) Math.ceil(em("\u2022 " + point) / wrap);
        else {
            TextOverlayItem o = new TextOverlayItem("\u2022 " + point, 0, 0.5f, 0.5f, next / f[1], 0f);
            o.setWrapEm(wrap);
            lines = size(o, f[1], 1f, new float[2]);
        }
        return ((lines * times + times - 1) * 1.25f + 0.7f) * next <= room;
    }

    /** A word wider than the card takes the hyphen the phone's rules give, or is split plainly where they give none; no address gets a hyphen. */
    static void hyphens() {
        String word = "Donaudampfschifffahrtsgesellschaftskapitaenspatentinhaberversammlungsprotokoll";
        for (boolean rules : new boolean[]{true, false}) {
            ExplainerCard.Measure m = new ExplainerCard.Measure() {
                @Override public void size(TextOverlayItem o, float h, float[] out) { RULER.size(o, h, out); }
                @Override public int hyphenAt(String w, TextOverlayItem like, float h, float room, java.util.Locale locale) {
                    if (!rules || !locale.getLanguage().equals("de")) return 0;
                    int n = 0;   // here: only after an "s"
                    for (int k = 1; k < w.length(); k++) if (w.charAt(k - 1) == 's' && em(w.substring(0, k) + "-") * like.getSizeFraction() * h <= room) n = k;
                    return n;
                }
            };
            WikiSource s = new WikiSource("c", WikiSource.CREDIT, new WikiSource.Article("de", word, 1, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0"), null);
            List<TextOverlayItem> card = new ExplainerCard(1080, 1920, m).build(s, Arrays.asList("Das " + word + " ist lang."), false, "file:///panel.png", null, 0f, CardCredit.of(s, false, WORDS));
            String head = role(card, WikiSource.TITLE).getText();
            check(head.replace("-\n", "").replace("\n", "").equals(word) && head.contains("\n"), "split: every letter of the word is there: " + head);
            check(head.contains("s-\n") == rules && head.contains("-") == rules, "split: with a hyphen exactly where the rules give one: " + head);
            String credit = role(card, WikiSource.CREDIT).getText();
            check(credit.contains("creativecommons.org/licenses/by-sa/4.0") && credit.contains("de.wikipedia.org/?oldid=1"), "split: addresses stay whole: " + credit);
        }
    }

    /** Inside the credit's left-to-right line a sign after Arabic words would stand at their beginning; a direction mark keeps it at the end. */
    static void shortenedRightToLeft() {
        String ar = "\u0641\u064a \u0627\u0644\u0644\u063a\u0629 \u0627\u0644\u0639\u0631\u0628\u064a\u0629 ";
        WikiSource.Article long1 = new WikiSource.Article("ar", again(ar, 9), 1, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0");
        WikiSource.Article latin = new WikiSource.Article("en", again("Some words ", 12), 1, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0");
        String credit = CardCredit.of(new WikiSource("c", WikiSource.CREDIT, long1, null), false, WORDS);
        check(credit.contains("\u2026\u200f\u201d"), "credit: the sign of a shortened Arabic title stays at its end: " + credit);
        check(!CardCredit.of(new WikiSource("c", WikiSource.CREDIT, latin, null), false, WORDS).contains("\u200f"), "credit: no direction mark in other titles");
        String line = credit.substring(0, credit.indexOf('\n'));
        java.text.Bidi b = new java.text.Bidi(line, java.text.Bidi.DIRECTION_LEFT_TO_RIGHT);
        check(b.getLevelAt(line.indexOf('\u2026')) % 2 == 1, "credit: that sign is laid out with the Arabic words");
    }

    static String again(String s, int times) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < times; i++) b.append(s);
        return b.toString().trim();
    }

    static boolean cutAfterAWord(String shown, String whole, String lang) {
        String s = shown.replace("-\n", "").replace("\n", "");
        if (s.equals(whole)) return true;
        if (!s.endsWith("\u2026")) return false;
        s = s.substring(0, s.length() - 1);
        if (!whole.startsWith(s)) return false;
        java.text.BreakIterator at = java.text.BreakIterator.getLineInstance(java.util.Locale.forLanguageTag(lang));
        at.setText(whole);
        return whole.charAt(s.length()) == ' ' || lang.equals("ja") && at.isBoundary(s.length());
    }

    static boolean bulletAlone(TextOverlayItem o, float wider) {
        for (String line : o.getText().split("\n", -1)) {
            if (!line.startsWith("\u2022")) continue;
            String[] w = line.split(" ");
            if (w.length < 2 || 0.5f * wider + 0.5f + em(w[1]) * wider > o.getWrapEm() + 0.001f) return true;
        }
        return false;
    }

    /** Words that go up a line when the letters come out a little narrower make the box wider, and it grows to both sides from its middle. */
    static void steady(String what, TextOverlayItem o, float[] f, float wider) {
        if (o.isImage()) return;
        float[] now = box(o, f, wider), was = box(o, f, 1f);
        float out = TextOverlayItem.ALIGN_RIGHT.equals(o.getTextAlign()) ? now[2] - was[2] : was[0] - now[0];
        check(out <= 0.045f * f[0], what + ": the words begin where they did: " + o.getWikiSource().role + " moved out by " + out);
    }

    /** The letters are; the clear edge around them (0.35 of a letter) may go a little over. */
    static boolean inside(TextOverlayItem o, float[] r, float[] f) {
        float clear = o.isImage() ? 0f : 0.35f * o.getSizeFraction() * f[1];
        return r[0] + clear >= 0 && r[1] >= 0 && r[2] - clear <= f[0] + 1 && r[3] <= f[1] + 1;
    }

    static float[] box(TextOverlayItem o, float[] f) { return box(o, f, 1f); }

    static float[] box(TextOverlayItem o, float[] f, float wider) {
        float[] wh = new float[2];
        if (o.isImage()) { wh[1] = o.getSizeFraction() * f[1]; wh[0] = wh[1] * o.getImageAspect(); }
        else size(o, f[1], wider, wh);
        float x = o.getCenterX() * f[0], y = o.getCenterY() * f[1];
        return new float[]{x - wh[0] / 2, y - wh[1] / 2, x + wh[0] / 2, y + wh[1] / 2};
    }

    static void credit() throws Exception {
        WikiFinder.Article a = open("en", "article_en.json", "picture_axolotl.json");
        String words = CardCredit.of(source(a), false, WORDS);
        check(words.equals("Adapted and shortened from \u201cAxolotl\u201d by Wikipedia contributors\nen.wikipedia.org/?oldid=1392282753\n"
                        + "CC BY-SA 4.0 \u00b7 creativecommons.org/licenses/by-sa/4.0\nPicture: Axolotl ganz by LoKiLeCh\ncommons.wikimedia.org/?curid=3513307\n"
                        + "CC BY-SA 3.0 \u00b7 creativecommons.org/licenses/by-sa/3.0"), "credit: names all it must:\n" + words);
        check(!CardCredit.of(source(open("en", "article_en.json", "picture_local.json")), false, WORDS).contains("Picture"), "credit: no picture, no picture line");

        List<TextOverlayItem> card = card(a, 1920, 1080, 1.5f);
        TextOverlayItem title = role(card, WikiSource.TITLE), points = role(card, WikiSource.POINTS), pic = role(card, WikiSource.PICTURE), cr = role(card, WikiSource.CREDIT);
        Timeline tl = video("Credit").getTimeline();
        check(CardCredit.missing(tl, WORDS) == null, "credit: a film without a card owes none");
        for (TextOverlayItem o : card) { o.setTimeRange(1000, 9000); tl.addTextOverlay(o); }
        check(CardCredit.missing(tl, WORDS) == null, "credit: a new card has its credit");
        points.setText("My own words.");
        cr.setText(cr.getText().toUpperCase(java.util.Locale.ROOT).replace("\n", "  "));
        check(CardCredit.missing(tl, WORDS) == null, "credit: other points, letter case and line breaks are the person's to choose");
        cr.setText("Thanks to Wikipedia");
        CardCredit.Missing m = CardCredit.missing(tl, WORDS);
        check(m != null && m.credit == cr && m.startMs == 1000 && m.endMs == 9000, "credit: rewritten without its names: noticed");
        cr.setText(words);
        cr.setHidden(true);
        check(CardCredit.missing(tl, WORDS) != null, "credit: hidden: noticed");
        cr.setHidden(false);
        tl.removeTextOverlay(cr);
        m = CardCredit.missing(tl, WORDS);
        check(m != null && m.credit == null, "credit: deleted: noticed");
        check(m != null && CardCredit.of(m.source, m.pictureChanged, WORDS).equals(words), "credit: and any part left can bring all of it back");
        TextOverlayItem end = new TextOverlayItem("Sources\n" + words, 0xFFFFFFFF, 0.5f, 0.5f, 0.03f, 0f);
        tl.addTextOverlay(end);
        check(CardCredit.missing(tl, WORDS) == null, "credit: moved to an end title by hand: it is there");
        tl.removeTextOverlay(end);
        tl.removeTextOverlay(pic);
        m = CardCredit.missing(tl, WORDS);
        check(m != null && !CardCredit.of(m.source, false, WORDS).contains("LoKiLeCh"), "credit: the picture is gone, so its author is not asked for");
        tl.removeTextOverlay(title);
        tl.removeTextOverlay(points);
        check(CardCredit.missing(tl, WORDS) == null, "credit: the whole card is gone: nothing owed");

        tl.addTextOverlay(pic);
        tl.addTextOverlay(cr);
        check(CardCredit.missing(tl, WORDS) == null, "credit: the picture alone, credited");
        pic.setCenter(0.2f, 0.2f);
        check(CardCredit.missing(tl, WORDS) == null, "credit: moving the picture does not change it");
        pic.setImageUri("file:///project/assets/another.jpg");
        m = CardCredit.missing(tl, WORDS);
        check(m != null && m.pictureChanged, "credit: another picture put in its place: noticed as a change");
        cr.setText(CardCredit.of(pic.getWikiSource(), true, WORDS));
        check(CardCredit.missing(tl, WORDS) == null, "credit: and once the credit says so, it is true again");
    }

    static void placing() throws Exception {
        FaditorProject p = video("Place");
        Timeline tl = p.getTimeline();
        TextOverlayItem own = new TextOverlayItem("Mine", 0xFFFFFFFF, 0.5f, 0.5f, 0.05f, 0f);
        tl.addTextOverlay(own);
        String before = storage().toJson(p);
        List<TextOverlayItem> card = card(open("en", "article_en.json", "picture_axolotl.json"), 1920, 1080, 1.5f);
        for (TextOverlayItem o : card) o.setTimeRange(1000, 9000);
        CardPlace step = CardPlace.add(tl, card, Arrays.asList("Background", "Picture", "Title", "Points", "Credit"));
        check(tl.getTextOverlays().size() == 6 && tl.getExtraLayerTracks().size() == 5, "placing: a lane of its own for each part");
        int last = 0;
        boolean up = true;
        for (TextOverlayItem o : card) { int z = tl.getTrackFlags(o.getLayerId()).zIndex; up &= z > last; last = z; }
        check(up, "placing: the panel at the back, each part above the last, all above what was there");
        java.util.Set<String> all = com.fadcam.ui.faditor.pick.Together.whole(tl, java.util.Collections.singletonList(card.get(2).getId()));
        check(all.size() == 5 && !all.contains(own.getId()), "placing: picked and moved as one: " + all.size());
        String with = storage().toJson(p);
        step.undo();
        check(storage().toJson(p).equals(before), "placing: one Undo leaves the film as it was, byte for byte");
        step.redo();
        check(storage().toJson(p).equals(with), "placing: and Redo brings the same card");
        check(CardCredit.missing(storage().fromJson(with).getTimeline(), WORDS) == null, "placing: reopened, it has its credit");

        ExplainerCard layout = new ExplainerCard(1920, 1080, RULER);
        check(CardPlace.putBack(tl, WORDS, layout, "Credit") == null, "put back: nothing to do while the credit is there");
        TextOverlayItem credit = role(card, WikiSource.CREDIT);
        String said = credit.getText();
        credit.setText("nothing");
        credit.setHidden(true);
        CardPlace back = CardPlace.putBack(tl, WORDS, layout, "Credit");
        check(back != null && !credit.isHidden() && CardCredit.missing(tl, WORDS) == null && tl.getTextOverlays().size() == 6, "put back: into the person's own credit object");
        back.undo();
        check(credit.getText().equals("nothing") && credit.isHidden(), "put back: and undone");
        credit.setText(said);
        credit.setHidden(false);
        tl.getOrCreateTrackFlags(credit.getLayerId()).hidden = true;
        check(CardCredit.missing(tl, WORDS) != null, "credit: on a hidden lane it is not there");
        tl.getOrCreateTrackFlags(credit.getLayerId()).hidden = false;
        tl.removeTextOverlay(credit);
        back = CardPlace.putBack(tl, WORDS, layout, "Credit");
        TextOverlayItem made = role(tl.getTextOverlays(), WikiSource.CREDIT);
        check(back != null && made != null && made.getStartMs() == 1000 && made.getEndMs() == 9000 && CardCredit.missing(tl, WORDS) == null,
                "put back: a deleted one is made anew, for as long as the card shows");
        check(made != null && com.fadcam.ui.faditor.pick.Together.whole(tl, java.util.Collections.singletonList(made.getId())).size() == 5, "put back: and kept with the card");
    }

    static void saving() throws Exception {
        FaditorProject p = video("Card");
        TextOverlayItem own = new TextOverlayItem("Mine", 0xFFFFFFFF, 0.5f, 0.5f, 0.05f, 0f);
        p.getTimeline().addTextOverlay(own);
        String before = storage().toJson(p);
        check(!before.contains("\"wiki\""), "saving: a project without a card says nothing of one");
        check(storage().toJson(storage().fromJson(before)).equals(before), "saving: and is saved again byte for byte the same");

        WikiSource s = source(open("en", "article_en.json", "picture_axolotl.json"));
        own.setWikiSource(s);
        String with = storage().toJson(p);
        TextOverlayItem back = storage().fromJson(with).getTimeline().getTextOverlays().get(0);
        check(same(s, back.getWikiSource()), "saving: the record comes back on reopening (and after an undo from an earlier day, which reads the same file)");
        check(same(s, own.copyWithNewId("b").getWikiSource()), "saving: a copy, a duplicate and a paste keep it");
        own.setTimeRange(0, 8000);
        TextOverlayItem right = LayerSplit.cut(own, 4000, 10_000, "c");
        check(right != null && same(s, right.getWikiSource()) && same(s, own.getWikiSource()), "saving: both halves of a split keep it");

        JsonObject j = JsonParser.parseString(with).getAsJsonObject();
        JsonObject o = j.getAsJsonObject("timeline").getAsJsonArray("textOverlays").get(0).getAsJsonObject();
        if (o.has("wiki")) o.getAsJsonObject("wiki").remove("lang");
        else check(false, "saving: the record is in the file");
        TextOverlayItem damaged = storage().fromJson(j.toString()).getTimeline().getTextOverlays().get(0);
        check(damaged.getText().equals("Mine") && damaged.getWikiSource() == null, "saving: a damaged record costs the record, never the object");
        o.addProperty("wiki", 7);
        check(storage().fromJson(j.toString()).getTimeline().getTextOverlays().size() == 1, "saving: nor does one that is no record at all");
    }

    static int stamp(FaditorProject p) {
        return JsonParser.parseString(storage().toJson(p)).getAsJsonObject().get("schemaVersion").getAsInt();
    }

    /** Only a project with a card is closed to older apps, and only while it has one. */
    static void stamping() throws Exception {
        FaditorProject p = video("Stamp");
        int plain = stamp(p);
        TextOverlayItem o = new TextOverlayItem("Mine", 0xFFFFFFFF, 0.5f, 0.5f, 0.05f, 0f);
        p.getTimeline().addTextOverlay(o);
        check(stamp(p) == plain && plain < FaditorProject.WIKI_CARD_SCHEMA_VERSION, "stamp: a project without a card keeps the one it had: " + plain);
        o.setWikiSource(source(open("en", "article_en.json", "picture_axolotl.json")));
        check(stamp(p) == FaditorProject.WIKI_CARD_SCHEMA_VERSION, "stamp: one with a card gets the card's: " + stamp(p));
        check(FaditorProject.SCHEMA_VERSION >= FaditorProject.WIKI_CARD_SCHEMA_VERSION
                && !storage().fromJson(storage().toJson(p)).isLoadedFromNewerVersion(), "stamp: this app opens it to work on");
        p.getTimeline().removeTextOverlay(o);
        check(stamp(p) == plain, "stamp: and with the card gone it is open to older apps again");
    }

    /** A saved project with a card, for WikiOlderAppTest: its folder in {@code to}, its name in {@code to/id}. */
    static void forOlderApp(File to) throws Exception {
        root = to;
        FaditorProject p = video("For an older app");
        List<TextOverlayItem> card = card(open("en", "article_en.json", "picture_axolotl.json"), 1920, 1080, 1.5f);
        CardPlace.add(p.getTimeline(), card, Arrays.asList("Background", "Picture", "Title", "Points", "Credit"));
        check(storage().save(p), "a project for the older app is saved");
        Files.write(new File(to, "id").toPath(), bytes(p.getId()));
    }

    /** The project as a zip and back: the card's own picture travels in it, and the credit still stands. */
    static void zipping() throws Exception {
        final android.content.ContentResolver files = new android.content.ContentResolver() {
            @Override public java.io.InputStream openInputStream(android.net.Uri uri) {
                try { return new java.io.FileInputStream(new File(uri.getPath())); } catch (Exception e) { return null; }
            }
        };
        android.content.Context ctx = new android.content.Context() {
            @Override public File getFilesDir() { return root; }
            @Override public android.content.ContentResolver getContentResolver() { return files; }
        };
        File film = new File(root, "film.mp4"), panel = new File(root, "images/panel.png");
        panel.getParentFile().mkdirs();
        Files.write(film.toPath(), bytes("the film"));
        Files.write(panel.toPath(), bytes("the panel"));
        FaditorProject p = new FaditorProject("Zip");
        p.getTimeline().addClip(new com.fadcam.ui.faditor.model.Clip(android.net.Uri.parse(uri(film)), 5_000L));
        File kept = new File(projectDir(p.getId()), "assets/p1.jpg");
        kept.getParentFile().mkdirs();
        Files.write(kept.toPath(), bytes("the picture"));
        WikiFinder.Article a = open("en", "article_en.json", "picture_axolotl.json");
        for (TextOverlayItem o : card(a, 1920, 1080, 1.5f)) {
            if (o.isImage()) o.setImageUri(o.getWikiSource() == null ? uri(panel) : "project://assets/p1.jpg");   // as a phone saves it
            p.getTimeline().addTextOverlay(o);
        }
        com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(ctx);
        check(st.save(p) && com.fadcam.ui.faditor.project.ProjectConsolidator.consolidate(ctx, p, null).ok, "zip: the project gathers its files");
        File zip = new File(root, "card.zip");
        check(com.fadcam.ui.faditor.project.ProjectBundle.exportToZip(ctx, p.getId(), zip).ok, "zip: made");
        com.fadcam.ui.faditor.project.ProjectBundle.ImportResult in = com.fadcam.ui.faditor.project.ProjectBundle.importFromFile(ctx, zip);
        check(in.ok, "zip: opened as a new project: " + in.error);
        if (!in.ok) return;
        Timeline tl = st.load(in.newProjectId).getTimeline();
        TextOverlayItem pic = role(tl.getTextOverlays(), WikiSource.PICTURE);
        check(pic != null && same(source(a), new WikiSource("card-1", WikiSource.CREDIT, pic.getWikiSource().article, pic.getWikiSource().picture)),
                "zip: with the record");
        check(new File(projectDir(in.newProjectId), "assets/p1.jpg").isFile() && pic.getImageUri().contains(in.newProjectId),
                "zip: and the picture itself, in the new project's own folder: " + pic.getImageUri());
        check(CardCredit.missing(tl, WORDS) == null, "zip: the credit stands, and the picture does not pass for a changed one: " + pic.getImageUri());
    }

    static String uri(File f) { return "file://" + f.getAbsolutePath().replace('\\', '/'); }

    /** Field by field: comparing what toJson writes would not notice a field it forgets. */
    static boolean same(WikiSource a, WikiSource b) { return b != null && all(a).equals(all(b)); }

    static List<Object> all(WikiSource s) {
        List<Object> l = new ArrayList<>(Arrays.<Object>asList(s.card, s.role, s.article.lang, s.article.title, s.article.revision, s.article.licence, s.article.licenceUrl));
        WikiSource.Picture p = s.picture;
        if (p != null) l.addAll(Arrays.asList(p.name, p.author, p.licence, p.licenceUrl, p.link, p.file));
        return l;
    }
}
