import cc.joycreator.wiki.CardCredit;
import cc.joycreator.wiki.CardPlace;
import cc.joycreator.wiki.ExplainerCard;
import cc.joycreator.wiki.MainPoints;
import cc.joycreator.wiki.WikiFinder;
import cc.joycreator.wiki.WikiFinder.NoPicture;
import cc.joycreator.wiki.WikiFinder.Trouble;
import cc.joycreator.wiki.WikiNet;
import cc.joycreator.wiki.WikiSource;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** P122, off device: the card at its edges: odd answers, odd pictures, odd shapes of film, two cards. See run-wikicard.sh. */
public class WikiEdgeTest extends WikiCardTest {

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("wiki-edge").toFile();
        oddAnswers();
        oddPictures();
        oddPoints();
        oddShapes();
        twoCards();
        System.out.println("WikiEdgeTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }

    static String read(String file) throws Exception {
        return new String(Files.readAllBytes(new File(FIXTURES, file).toPath()), StandardCharsets.UTF_8);
    }

    /** The trouble of opening, or "threw ..." when something got out that the sheet's worker would die of. */
    static String opened(Recorded r) {
        try {
            WikiFinder.Found f = new WikiFinder(r).open("en", "X");
            return f.article != null ? "card" : f.choices.isEmpty() ? f.trouble.toString() : "list";
        } catch (Throwable t) {
            return "threw " + t;
        }
    }

    static void oddAnswers() throws Exception {
        for (String junk : new String[]{"<html>", "[]", "{\"error\":{\"code\":\"maxlag\"}}", "", "{}", "{\"query\":7}"}) {
            Recorded r = new Recorded().with("generator=links", WikiNet.Answer.ok(bytes(junk))).with("prop=extracts", "article_mercury.json");
            String got = opened(r);
            check(got.equals("SITE") || got.equals("NOTHING_FOUND"), "odd answer: several meanings, then an answer that is none [" + junk + "]: " + got);
            r = new Recorded().with("prop=extracts", WikiNet.Answer.ok(bytes(junk)));
            got = opened(r);
            check(got.equals("SITE") || got.equals("NOTHING_FOUND"), "odd answer: an article that is none [" + junk + "]: " + got);
            r = new Recorded().with("prop=extracts", "article_en.json").with("prop=imageinfo", WikiNet.Answer.ok(bytes(junk)));
            check(opened(r).equals("card"), "odd answer: a picture's record that is none still leaves a card [" + junk + "]: " + opened(r));
            String found;
            try {
                WikiFinder.Found f = new WikiFinder(new Recorded().with("generator=search", WikiNet.Answer.ok(bytes(junk)))).search("en", "x");
                found = f.trouble.toString();
            } catch (Throwable t) { found = "threw " + t; }
            check(found.equals("SITE") || found.equals("NOTHING_FOUND"), "odd answer: a search answer that is none [" + junk + "]: " + found);
        }
        String en = read("article_en.json");
        String[][] changed = {{"\"lastrevid\"", "\"x\"", "SITE"}, {"\"extract\"", "\"x\"", "NO_TEXT"}, {"\"rightsinfo\"", "\"x\"", "SITE LICENCE"}};
        for (String[] c : changed) {
            String got = opened(new Recorded().with("prop=extracts", WikiNet.Answer.ok(bytes(en.replace(c[0], c[1])))));
            check(Arrays.asList(c[2].split(" ")).contains(got), "odd answer: an article without " + c[0] + ": " + got);
        }
        // Wikimedia's own addresses of the licence, as its wikis give them (read 2026-12-29: all of the offered ones say deed.<code>).
        for (String url : new String[]{"https://creativecommons.org/licenses/by-sa/4.0/deed.zh", "https://creativecommons.org/licenses/by-sa/4.0/deed.pt-br",
                "//creativecommons.org/licenses/by-sa/4.0/", "https://creativecommons.org/licenses/by-sa/4.0/legalcode.de", "https://creativecommons.org/licenses/by-sa/4.0"}) {
            String got = opened(article("article_en.json", "picture_axolotl.json").with("prop=extracts", WikiNet.Answer.ok(bytes(en.replace("https://creativecommons.org/licenses/by-sa/4.0/deed.en", url)))));
            check(got.equals("card"), "odd answer: the licence's address as " + url + ": " + got);
        }
    }

    static WikiFinder.Article withPicture(String from, String to, byte[] bytes) throws Exception {
        Recorded r = new Recorded().with("prop=extracts", "article_en.json")
                .with("prop=imageinfo", WikiNet.Answer.ok(bytes(read("picture_axolotl.json").replace(from, to))))
                .with("wikimedia.org/wikipedia/commons", WikiNet.Answer.ok(bytes));
        return new WikiFinder(r).open("en", "X").article;
    }

    static void oddPictures() throws Exception {
        WikiFinder.Article a = withPicture("LoKiLeCh", "<a href=\\\"//commons.wikimedia.org/wiki/User:J\\\" title=\\\"User:J\\\">Jane <b>O&#039;Doe</b> &amp; Son</a>", JPEG);
        check(a.picture != null && a.pictureSource("f").author.equals("Jane O'Doe & Son"), "odd picture: an author written as a link is read as words: "
                + (a.picture == null ? a.noPicture : a.pictureSource("f").author));
        a = withPicture("LoKiLeCh", "LoKiLeCh", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        check(a != null && a.picture == null && a.noPicture == NoPicture.NOT_LOADED, "odd picture: three bytes are no picture");
        byte[] gif = {'G', 'I', 'F', '8', '9', 'a', 0, 5, 0, 5, 0, 0, 0, 0};
        a = withPicture("LoKiLeCh", "LoKiLeCh", gif);
        check(a != null && a.picture == null, "odd picture: a moving picture (GIF) is left out, the card is made");
        a = withPicture("\"thumburl\"", "\"x\"", JPEG);
        check(a != null && a.picture == null, "odd picture: a record without the picture's address: a card without it");
    }

    static void oddPoints() {
        List<String> s = MainPoints.of("== Life ==\n\n== Work ==\n");
        check(s.isEmpty(), "odd points: headings alone say nothing: " + s);
        StringBuilder endless = new StringBuilder();
        for (int i = 0; i < 300_000; i++) endless.append("word ");
        long t = System.nanoTime();
        s = MainPoints.of(endless.toString());
        check(s.size() == 1 && s.get(0).length() <= 361 && (System.nanoTime() - t) < 3_000_000_000L, "odd points: an endless article without a stop is one short point, quickly");
        s = MainPoints.of("The thing is a thing of some kind, well known.\r\n\r\n== History ==\r\nIt was first made a very long time ago by someone.\r\n");
        check(s.size() == 2 && s.get(1).endsWith("someone."), "odd points: line ends of another kind: " + s);
        s = MainPoints.of("Jane Roe (born 1950) is a writer of books about the sea.\n\n== Life ==\nShe was born in a small town by the sea in 1950.\n\n"
                + "== Works cited ==\nSmith, John (1999). The Book of Many Things and Others. Oxford University Press.\n\n"
                + "== Citations ==\nBrown, Ann (2001). Another Book about the Sea and its Writers. Cambridge Press.");
        check(s.size() == 2, "odd points: a list of books is not a point: " + s);
    }

    static WikiSource longCredit(String lang) {
        return new WikiSource("c", WikiSource.CREDIT,
                new WikiSource.Article(lang, again("A rather long title of an article ", 3), 1234567890L, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0"),
                new WikiSource.Picture(again("A picture with a long name ", 2), again("Somebody Somebodyson and the Museum of Things, ", 2), "CC BY-SA 4.0",
                        "creativecommons.org/licenses/by-sa/4.0", "commons.wikimedia.org/?curid=123456789", "p1.jpg"));
    }

    /** Every shape of film Studio offers and a phone's screen recording, pictures of every shape, a long credit: the card stands, and owes nothing. */
    static void oddShapes() throws Exception {
        float[][] frames = {{1920, 1080}, {1080, 1920}, {1080, 2400}, {1080, 2520}, {2400, 1080}, {1080, 1080}, {608, 1080}, {486, 1080}, {2560, 1080}, {1440, 1080}};
        float[] aspects = {0f, 0.05f, 0.2f, 1f, 5f, 20f};
        String point = "The axolotl is a species of mole salamander that keeps its gills for life.";
        for (float[] f : frames) for (float aspect : aspects) for (boolean plain : new boolean[]{true, false}) {
            WikiSource src = plain ? source(open("en", "article_en.json", "picture_axolotl.json")) : longCredit("en");
            if (aspect == 0f) src = new WikiSource(src.card, src.role, src.article, null);
            String words = CardCredit.of(src, false, WORDS);
            List<TextOverlayItem> card;
            String what = (int) f[0] + "x" + (int) f[1] + " picture " + aspect + (plain ? "" : " long credit");
            try {
                card = new ExplainerCard(f[0], f[1], RULER).build(src, Arrays.asList(point, point, point), false, "file:///panel.png",
                        aspect == 0f ? null : "file:///project/assets/p1.jpg", aspect, words);
            } catch (Throwable t) {
                check(false, "odd shape: a card is made: " + what + ": " + t);
                continue;
            }
            Timeline tl = video("Shape").getTimeline();
            for (TextOverlayItem o : card) { o.setTimeRange(0, 8000); tl.addTextOverlay(o); }
            check(CardCredit.missing(tl, WORDS) == null, "odd shape: a card just made has its credit: " + what + " [" + role(card, WikiSource.CREDIT).getText().replace("\n", "|") + "]");
            String said = role(card, WikiSource.CREDIT).getText();
            check(said.contains(src.article.licenceUrl) && said.contains(src.article.link()) && (src.picture == null || said.contains(src.picture.link)),
                    "odd shape: every address in the credit is whole, to be typed from the film: " + what + " [" + said.replace("\n", "|") + "]");
            TextOverlayItem head = role(card, WikiSource.TITLE), points = role(card, WikiSource.POINTS);
            check(head != null && head.getText().replace("\u2026", "").trim().length() >= Math.min(10, src.article.title.length()), "odd shape: the title says something: " + what + " [" + (head == null ? null : head.getText()) + "]");
            check(points != null && points.getText().length() >= 30, "odd shape: a point says something: " + what + " [" + (points == null ? null : points.getText()) + "]");
            boolean in = true, apart = true;
            for (int i = 1; i < card.size(); i++) {
                float[] r = box(card.get(i), f);
                in &= inside(card.get(i), r, f);
                for (int k = 1; k < i; k++) {
                    float[] q = box(card.get(k), f);
                    apart &= r[0] >= q[2] - 1 || q[0] >= r[2] - 1 || r[1] >= q[3] - 1 || q[1] >= r[3] - 1;
                }
            }
            check(in, "odd shape: all of it inside the frame: " + what);
            check(apart, "odd shape: nothing lies on anything: " + what);
            TextOverlayItem pic = role(card, WikiSource.PICTURE);
            if (pic != null) {
                float[] r = box(pic, f);
                check(r[2] - r[0] >= 1f && r[3] - r[1] >= 1f, "odd shape: the picture has a size: " + what + " " + Arrays.toString(r));
            }
        }
    }

    /** Two cards in one film: each keeps its own credit, and Put it back mends both in one step. */
    static void twoCards() throws Exception {
        FaditorProject p = video("Two");
        Timeline tl = p.getTimeline();
        WikiFinder.Article en = open("en", "article_en.json", "picture_axolotl.json"), ja = open("ja", "article_ja.json", "picture_fuji.json");
        List<List<TextOverlayItem>> cards = new ArrayList<>();
        int n = 0;
        for (WikiFinder.Article a : new WikiFinder.Article[]{en, ja}) {
            WikiSource s = new WikiSource("card-" + (++n), WikiSource.CREDIT, a.source, a.pictureSource("p" + n + ".jpg"));
            List<TextOverlayItem> card = new ExplainerCard(1920, 1080, RULER).build(s, a.points, a.rightToLeft, "file:///panel.png",
                    "file:///project/assets/p" + n + ".jpg", 1.5f, CardCredit.of(s, false, WORDS));
            for (TextOverlayItem o : card) o.setTimeRange(n * 10_000L, n * 10_000L + 8000);
            CardPlace.add(tl, card, Arrays.asList("Background", "Picture", "Title", "Points", "Credit"));
            cards.add(card);
        }
        check(CardCredit.missing(tl, WORDS) == null && tl.getTextOverlays().size() == 10, "two cards: both credited");
        String with = storage().toJson(p);
        check(CardCredit.missing(storage().fromJson(with).getTimeline(), WORDS) == null, "two cards: and after reopening");
        TextOverlayItem c1 = role(cards.get(0), WikiSource.CREDIT), c2 = role(cards.get(1), WikiSource.CREDIT);
        tl.removeTextOverlay(c1);
        c2.setText("thanks");
        CardCredit.Missing m = CardCredit.missing(tl, WORDS);
        check(m != null && m.source.card.equals("card-1") && m.startMs == 10_000L && m.endMs == 18_000L, "two cards: the first is named first, with its own time");
        CardPlace back = CardPlace.putBack(tl, WORDS, new ExplainerCard(1920, 1080, RULER), "Credit");
        check(back != null && CardCredit.missing(tl, WORDS) == null, "two cards: one Put it back mends both");
        check(c2.getText().contains("ja.wikipedia.org/?oldid=") && !c2.getText().contains("en.wikipedia.org"), "two cards: each credit names its own article: " + c2.getText());
        TextOverlayItem made = null;
        for (TextOverlayItem o : tl.getTextOverlays()) if (o.getWikiSource() != null && o.getWikiSource().card.equals("card-1") && WikiSource.CREDIT.equals(o.getWikiSource().role)) made = o;
        check(made != null && made.getText().contains("en.wikipedia.org/?oldid=") && made.getText().contains("LoKiLeCh"), "two cards: the new credit is the first card's");
        if (back != null) back.undo();
        check(c2.getText().equals("thanks") && tl.getTextOverlays().size() == 9, "two cards: and one Undo takes both back");
    }
}
