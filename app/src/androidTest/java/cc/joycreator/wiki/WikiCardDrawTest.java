package cc.joycreator.wiki;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The Wikipedia card drawn with a phone's real letters, from fixed words and without the internet (P122): long titles and long
 * points in Japanese, German and Arabic, in tall, square and wide frames, with and without a picture. Where the ink lands is
 * read from the drawn pixels, at the film's size and at sizes the preview draws at, since letters are rounded to whole pixels.
 *
 * <p>Run: {@code .\tools\cloud-build.ps1 avatar-emu <branch> cc.joycreator.wiki.WikiCardDrawTest}; pictures in
 * pictures/wiki-card.</p>
 */
@RunWith(AndroidJUnit4.class)
public class WikiCardDrawTest {
    private static final String TAG = "AvatarEmu";   // the tag the emulator workflow keeps
    private static final String JA = "富士山は独立峰でよく目立ち、日本の最高峰であることからその高さが注目されてきた。";
    private static final String DE = "Die Rindfleischetikettierungsüberwachungsaufgabenübertragungsgesetzgebung und das "
            + "Donaudampfschifffahrtsgesellschaftskapitänspatent gehören zu den längsten Wörtern der Sprache ";
    private static final String AR = "في اللغة العربية تخبرنا القواميس والمعاجم بأن لفظ القهوة مشتق من الفعل ";
    private static final String[][] LANGUAGES = {{"ja", JA}, {"de", DE}, {"ar", AR}};
    /** Real, ordinary titles with a sentence each: these must come out whole and large. */
    private static final String[][] ORDINARY = {
            {"de", "Kaffee", "Wiener Kaffeehaus", "Donaudampfschifffahrt", "Kaffee ist ein koffeinhaltiges Getränk aus gerösteten und gemahlenen Kaffeebohnen."},
            {"ja", "富士山", "東京スカイツリー", "日本の鉄道", "富士山は、日本の活火山である。"},
            {"ar", "قهوة", "تاريخ مصر", "القهوة العربية", "القهوة مشروب يحضر عن طريق نقع حبوب البن المحمصة والمطحونة."}};
    private static final int[][] FRAMES = {{1080, 1920}, {1080, 1080}, {1920, 1080}};
    /** 1 = the film; the others are a preview on a phone and on a tablet, and odd sizes between. */
    private static final float[] SCALES = {1f, 0.31f, 0.4f, 0.5625f, 0.64f, 0.83f};

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void longWordsNeverTouchAndStayOnTheCard() throws Exception {
        List<String> faults = new ArrayList<>();
        int drawn = 0;
        for (String[] l : LANGUAGES) for (int[] f : FRAMES) for (boolean picture : new boolean[]{true, false}) {
            String name = l[0] + "_" + f[0] + "x" + f[1] + (picture ? "_picture" : "_words");
            String title = (l[1] + l[1]).trim(), point = (l[1] + l[1] + l[1]).trim();
            List<TextOverlayItem> card = card(l[0], title, point, f, picture);
            keep(name, whole(card, f));
            String saidTitle = letters(card.get(card.size() - 3)), saidPoint = letters(card.get(card.size() - 2)).split("\n\n")[0];
            Log.i(TAG, "wiki card " + name + ": title " + saidTitle.length() + " letters, first point " + saidPoint.length());
            if (saidTitle.length() < Math.min(30, title.length())) faults.add(name + ": hardly anything left of the title: " + saidTitle);
            if (saidPoint.length() < Math.min(40, point.length())) faults.add(name + ": hardly anything left of the point: " + saidPoint);
            assertEquals(name + ": panel, picture, title, points, credit", picture ? 5 : 4, card.size());
            for (float scale : SCALES) faults.addAll(faults(name + " x" + scale, card, f, scale));
            drawn++;
        }
        Log.i(TAG, "wiki card: " + drawn + " cards at " + SCALES.length + " sizes, " + faults.size() + " faults");
        for (String s : faults) Log.i(TAG, "wiki card FAULT " + s);
        assertEquals("cards drawn", 18, drawn);
        assertTrue(faults.size() + " faults: " + faults, faults.isEmpty());
    }

    @Test
    public void ordinaryTitlesStayWholeAndLarge() throws Exception {
        List<String> faults = new ArrayList<>();
        for (String[] l : ORDINARY) for (int i = 1; i <= 3; i++) for (int[] f : FRAMES) for (boolean picture : new boolean[]{true, false}) {
            String name = "ordinary_" + l[0] + i + "_" + f[0] + "x" + f[1] + (picture ? "_picture" : "_words");
            List<TextOverlayItem> card = card(l[0], l[i], l[4], f, picture);
            keep(name, whole(card, f));
            TextOverlayItem title = card.get(card.size() - 3);
            if (!title.getText().equals(l[i])) faults.add(name + ": the title is not whole on one line: " + title.getText());
            float side = Math.min(f[0], f[1]) / (float) f[1], large = card.get(card.size() - 2).getSizeFraction() / side;
            Log.i(TAG, "wiki card " + name + ": title " + title.getSizeFraction() / side + ", points " + large);
            if (title.getSizeFraction() < 1.2f * 0.046f * side) faults.add(name + ": the title is small");
            if (large > 0.0626f) faults.add(name + ": the points are larger than sensible");
            for (float scale : SCALES) faults.addAll(faults(name + " x" + scale, card, f, scale));
        }
        for (String s : faults) Log.i(TAG, "wiki card FAULT " + s);
        assertTrue(faults.size() + " faults: " + faults, faults.isEmpty());
    }

    /** Android's own German rules are used; where it has none the card splits the word itself. */
    @Test
    public void germanIsHyphenatedWhereGermanWouldBe() {
        TextOverlayItem like = new TextOverlayItem("x", Color.WHITE, 0.5f, 0.5f, 0.05f, 0f);
        String word = "Donaudampfschifffahrtsgesellschaft";
        int at = Hyphens.at(word, like, 60f, 500f, Locale.GERMAN);
        String longest = "Rindfleischetikettierungsüberwachungsaufgabenübertragungsgesetz";
        Log.i(TAG, "wiki card hyphen: " + word.substring(0, at) + "- ; for " + longest.length() + " letters: " + Hyphens.at(longest, like, 60f, 500f, Locale.GERMAN));
        assertTrue("Do-nau-dampf-schiff-fahrts-ge-sell-schaft, not after " + at, Arrays.asList(2, 5, 10, 16, 22, 24, 28).contains(at));
    }

    /** A phone's screen recording is a tall film: with real letters too, every address in the credit stays in one piece. */
    @Test
    public void onATallFilmTheCreditKeepsItsAddressesWhole() throws Exception {
        List<String> faults = new ArrayList<>();
        // How long this phone's letters make an address, in letter heights: the harness's "phone" ruler is this number.
        for (String address : new String[]{"commons.wikimedia.org/?curid=123456789", "creativecommons.org/licenses/by-sa/4.0"}) {
            Log.i(TAG, "wiki card letters: " + address.length() + " letters of " + address + " are " + inkOf(address, 100f) / 100f + " letter heights long");
        }
        int whole = 0, broken = 0;
        // 1080 x 2640 is taller than any phone's screen today: there the address cannot fit, and is rightly broken.
        for (int[] f : new int[][]{{1080, 2400}, {486, 1080}, {1080, 2520}, {1080, 1920}, {1080, 2640}}) for (boolean picture : new boolean[]{true, false}) {
            String name = "tall_" + f[0] + "x" + f[1] + (picture ? "_picture" : "_words");
            List<TextOverlayItem> card = card("de", "Kaffee", "Kaffee ist ein koffeinhaltiges Getr\u00e4nk aus ger\u00f6steten Kaffeebohnen.", f, picture);
            keep(name, whole(card, f));
            TextOverlayItem credit = card.get(card.size() - 1);
            String said = credit.getText();
            float em = credit.getSizeFraction() * f[1];
            Log.i(TAG, "wiki card " + name + ": letters " + em + " px, middle at " + credit.getCenterX() * f[0] + ": " + said.replace("\n", " | "));
            for (String address : new String[]{"creativecommons.org/licenses/by-sa/4.0", "de.wikipedia.org/?oldid=123456789",
                    picture ? "commons.wikimedia.org/?curid=123456789" : "", picture ? "creativecommons.org/licenses/by/4.0" : ""}) {
                float ink = inkOf(address, em);
                // The rule: whole whenever it fits on the card, drawn up to 4 in 100 wider as a preview may, box and all.
                boolean fits = ink * 1.04f + 4f <= f[0] && ink + 0.7f * em + 4f <= f[0];
                if (said.contains(address)) whole++;
                else {
                    broken++;
                    Log.i(TAG, "wiki card " + name + ": broken: " + address + ", " + ink + " px of " + f[0]);
                    if (fits) faults.add(name + ": broken though it fits (" + ink + " px): " + address);
                }
            }
            // Broken or not, a card just made owes nothing.
            Timeline tl = new Timeline();
            for (TextOverlayItem o : card) {
                o.setTimeRange(0, 8000);
                tl.addTextOverlay(o);
            }
            if (CardCredit.missing(tl, WikiCardDoor.words(app)) != null) faults.add(name + ": a card just made is told it lacks its credit");
            for (float scale : SCALES) faults.addAll(faults(name + " x" + scale, card, f, scale));
        }
        Log.i(TAG, "wiki card tall: " + whole + " addresses whole, " + broken + " broken, " + faults.size() + " faults");
        for (String s : faults) Log.i(TAG, "wiki card FAULT " + s);
        assertTrue(faults.size() + " faults: " + faults, faults.isEmpty());
        assertTrue("on the four shapes a phone films in, every address is whole; only the taller one breaks: " + broken, broken <= 3);
    }

    /** The width of these letters alone at this size, as the credit is drawn. */
    private static float inkOf(String words, float fontPx) {
        TextOverlayItem o = new TextOverlayItem(words, Color.WHITE, 0.5f, 0.5f, 0.05f, 0f);
        float[] size = new float[2];
        TextBoxRenderer.measure(o, words, fontPx, size);
        return size[0] - 2 * 0.35f * fontPx;
    }

    /** The check itself must see the faults it is for, or a pass says nothing. */
    @Test
    public void theCheckSeesATouchABulletAloneAndWordsOffTheCard() {
        int[] f = FRAMES[0];
        List<TextOverlayItem> card = card("ja", JA, JA + JA, f, false);
        assertTrue("clean to begin with", faults("control", card, f, 1f).isEmpty());
        TextOverlayItem title = card.get(1), points = card.get(2);
        float x = title.getCenterX(), y = title.getCenterY();
        title.setCenter(x, points.getCenterY());
        assertTrue("a touch", faults("control", card, f, 1f).toString().contains("touches"));
        title.setCenter(x, 0.001f);
        assertTrue("off the card", faults("control", card, f, 1f).toString().contains("leaves the card"));
        title.setCenter(x, y);
        float size = title.getSizeFraction();
        title.setSizeFraction(points.getSizeFraction());
        assertTrue("a title no larger than the points", faults("control", card, f, 1f).toString().contains("clear step"));
        title.setSizeFraction(size);
        points.setText("\u2022\n" + points.getText().substring(2));
        assertTrue("a bullet alone", faults("control", card, f, 1f).toString().contains("bullet alone"));
    }

    /** The words as read, without the line breaks and hyphens put in. */
    private static String letters(TextOverlayItem o) {
        return o.getText().replace("\n\n", "\0").replace("-\n", "").replace("\n", "").replace("\0", "\n\n");
    }

    private List<TextOverlayItem> card(String lang, String title, String point, int[] f, boolean picture) {
        WikiSource s = new WikiSource("card", WikiSource.CREDIT,
                new WikiSource.Article(lang, title, 123456789L, "CC BY-SA 4.0", "creativecommons.org/licenses/by-sa/4.0"),
                !picture ? null : new WikiSource.Picture("A drawn test pattern", "Nobody", "CC BY 4.0", "creativecommons.org/licenses/by/4.0",
                        "commons.wikimedia.org/?curid=123456789", "picture.png"));
        return WikiCardDoor.layout(f[0], f[1]).build(s, Arrays.asList(point, point, point, point), lang.equals("ar"), "file:///panel.png",
                picture ? "file:///picture.png" : null, picture ? 1.5f : 0f, CardCredit.of(s, false, WikiCardDoor.words(app)));
    }

    /** What is wrong with the card drawn at this part of its full size, told in the frame's own pixels. */
    private static List<String> faults(String what, List<TextOverlayItem> card, int[] f, float scale) {
        List<String> out = new ArrayList<>();
        List<RectF> before = new ArrayList<>();
        List<String> names = new ArrayList<>();
        TextOverlayItem title = card.get(card.size() - 3), points = card.get(card.size() - 2);
        if (points.getSizeFraction() * 1.15f > title.getSizeFraction()) {
            out.add(what + ": the title is not a clear step larger than the points: " + title.getSizeFraction() + " / " + points.getSizeFraction());
        }
        for (int i = 1; i < card.size(); i++) {   // 0 is the panel
            TextOverlayItem o = card.get(i);
            String role = o.getWikiSource().role;
            RectF r = WikiSource.PICTURE.equals(role) ? pictureBox(o, f) : ink(o, f, scale, out, what);
            if (r.isEmpty()) {
                out.add(what + ": nothing drawn of " + role);
                continue;
            }
            if (r.left < 0 || r.top < 0 || r.right > f[0] || r.bottom > f[1]) out.add(what + ": " + role + " leaves the card " + r.toShortString());
            for (int k = 0; k < before.size(); k++) {
                if (RectF.intersects(r, before.get(k))) {
                    out.add(what + ": " + role + " " + r.toShortString() + " touches " + names.get(k) + " " + before.get(k).toShortString());
                }
            }
            before.add(r);
            names.add(role);
        }
        return out;
    }

    private static RectF pictureBox(TextOverlayItem o, int[] f) {
        float h = o.getSizeFraction() * f[1], w = h * o.getImageAspect(), x = o.getCenterX() * f[0], y = o.getCenterY() * f[1];
        return new RectF(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f);
    }

    /** Draws one text by itself, as Studio does (its box centred on its place), and finds its pixels. */
    private static RectF ink(TextOverlayItem o, int[] f, float scale, List<String> faults, String what) {
        float font = o.getSizeFraction() * f[1] * scale;
        float[] size = new float[2];
        TextBoxRenderer.measure(o, o.getText(), font, size);
        int room = (int) Math.ceil(font * 2);
        int w = (int) Math.ceil(size[0]) + 2 * room, h = (int) Math.ceil(size[1]) + 2 * room;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        TextBoxRenderer.draw(new Canvas(b), o, o.getText(), room, room, font, 0L, 0L, false, 1f);
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        b.recycle();
        int l = w, t = h, r = -1, bottom = -1, lineL = w, lineR = -1, empty = 0;
        for (int y = 0; y < h; y++) {
            int rowL = w, rowR = -1;
            for (int x = 0; x < w; x++) {
                if (Color.alpha(px[y * w + x]) < 40) continue;
                rowL = Math.min(rowL, x);
                rowR = x;
            }
            if (rowR >= 0) {
                l = Math.min(l, rowL);
                r = Math.max(r, rowR);
                t = Math.min(t, y);
                bottom = y;
                empty = 0;
                lineL = Math.min(lineL, rowL);
                lineR = Math.max(lineR, rowR);
            } else if (lineR >= 0 && ++empty > font * 0.2f) {   // (the dots of a letter stand nearer) a lone bullet is far narrower than any word
                if (lineR - lineL + 1 < font * 0.5f && WikiSource.POINTS.equals(o.getWikiSource().role)) faults.add(what + ": a bullet alone on its line");
                lineL = w;
                lineR = -1;
            }
        }
        if (r < 0) return new RectF();
        float x0 = o.getCenterX() * f[0] - (size[0] / 2f + room) / scale, y0 = o.getCenterY() * f[1] - (size[1] / 2f + room) / scale;
        return new RectF(x0 + l / scale, y0 + t / scale, x0 + (r + 1) / scale, y0 + (bottom + 1) / scale);
    }

    /** The whole card as in the film, to be looked at. */
    private static Bitmap whole(List<TextOverlayItem> card, int[] f) {
        Bitmap b = Bitmap.createBitmap(f[0], f[1], Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(ExplainerCard.PANEL);
        for (int i = 1; i < card.size(); i++) {
            TextOverlayItem o = card.get(i);
            if (WikiSource.PICTURE.equals(o.getWikiSource().role)) {
                Paint p = new Paint();
                RectF r = pictureBox(o, f);
                int[] stripes = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};
                for (int k = 0; k < 4; k++) {
                    p.setColor(stripes[k]);
                    c.drawRect(r.left + r.width() * k / 4f, r.top, r.left + r.width() * (k + 1) / 4f, r.bottom, p);
                }
                continue;
            }
            float font = o.getSizeFraction() * f[1];
            float[] size = new float[2];
            TextBoxRenderer.measure(o, o.getText(), font, size);
            TextBoxRenderer.draw(c, o, o.getText(), o.getCenterX() * f[0] - size[0] / 2f, o.getCenterY() * f[1] - size[1] / 2f, font, 0L, 0L, false, 1f);
        }
        return b;
    }

    private void keep(String name, Bitmap b) throws Exception {
        File dir = new File(app.getFilesDir(), "avatar-emu/wiki-card");
        assertFalse("no folder for the pictures", !dir.isDirectory() && !dir.mkdirs());
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
