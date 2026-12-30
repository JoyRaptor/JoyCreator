package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lays an article out as ordinary Studio objects, back to front: a dark panel, the picture, the title, the points and the
 * credit. Wide frames put the picture beside the words (on the left for a right-to-left language), tall ones above them.
 * The words get smaller until they fit, points that still do not fit are left out, and what is left is cut after a word.
 * Only a word wider than the card is split. The title is always a clear step larger than the points, and nothing is laid over
 * anything else.
 */
public final class ExplainerCard {

    /** How big a text object is drawn: width and height in pixels of a frame of this height, its own margin included. */
    public interface Measure {
        void size(@NonNull TextOverlayItem o, float frameHeight, @NonNull float[] out);

        /** How many letters of this word, drawn like {@code like}, fit in {@code room} pixels before a hyphen the language allows; 0 = none known. */
        default int hyphenAt(@NonNull String word, @NonNull TextOverlayItem like, float frameHeight, float room, @NonNull Locale locale) { return 0; }
    }

    /** Baked into the film, so not a colour of the app's own palette. */
    public static final int PANEL = 0xFF14161B;
    private static final int WHITE = 0xFFFFFFFF, WORDS = 0xFFE8EAEE, QUIET = 0xFFB4B9C2;
    /** Studio's smallest text; below it the size slider would jump. */
    private static final float SMALLEST = 0.02f;
    /** The points' smallest size while there are several and their largest, as parts of the frame's shorter side; how much larger the title is. */
    private static final float READABLE = 0.034f, LARGEST = 0.062f, STEP = 1.2f;
    /** The transparent margin TextBoxRenderer leaves around words, in letter heights. */
    private static final float PAD_EM = 0.35f;

    /**
     * The preview and the film draw at other sizes than the one measured here, and letters are rounded to whole pixels: words
     * may come out this much wider. Room is kept for the extra line that can make.
     */
    private static final float WIDER = 0.04f;

    private final float w, h, margin, gap;
    private final Measure measure;

    /** @param w the frame's size in pixels (any scale: only the shape matters to the layout) */
    public ExplainerCard(float w, float h, @NonNull Measure measure) {
        this.w = w;
        this.h = h;
        this.measure = measure;
        this.margin = Math.min(w, h) * 0.06f;
        this.gap = Math.min(w, h) * 0.03f;
    }

    /**
     * @param panelUri   a still of {@link #PANEL} in the frame's shape
     * @param pictureUri the article's picture as kept in the project, or null; {@code pictureAspect} is its width / height
     * @return back to front
     */
    @NonNull
    public List<TextOverlayItem> build(@NonNull WikiSource source, @NonNull List<String> points, boolean rightToLeft,
                                       @NonNull String panelUri, @Nullable String pictureUri, float pictureAspect,
                                       @NonNull String creditWords) {
        List<TextOverlayItem> out = new ArrayList<>();
        TextOverlayItem panel = TextOverlayItem.createImage(panelUri, 0.5f, 0.5f, 1.01f);
        panel.setImageAspect(w / h);
        out.add(panel);

        TextOverlayItem credit = credit(source, rightToLeft, creditWords);
        float bottom = topOf(credit) - gap;
        float left = margin, right = w - margin, top = margin;

        if (pictureUri != null && pictureAspect > 0f) {
            boolean wide = w >= h * 1.2f;
            float roomW = wide ? (right - left) * 0.38f : right - left;
            float roomH = wide ? bottom - top : (bottom - top) * 0.38f;
            float ph = Math.min(roomH, roomW / pictureAspect), pw = ph * pictureAspect;
            float cx = !wide ? w / 2f : rightToLeft ? left + pw / 2f : right - pw / 2f;
            float cy = wide ? (top + bottom) / 2f : top + ph / 2f;
            TextOverlayItem picture = TextOverlayItem.createImage(pictureUri, cx / w, cy / h, ph / h);
            picture.setImageAspect(pictureAspect);
            picture.setWikiSource(source.as(WikiSource.PICTURE));
            out.add(picture);
            if (!wide) top += ph + gap;
            else if (rightToLeft) left += pw + gap * 1.5f;
            else right -= pw + gap * 1.5f;
        }

        Locale locale = Locale.forLanguageTag(source.article.lang);
        // A third of the room for the title, or half when it is too long for that; it is cut before it gets as small as the points.
        float least = Math.max(READABLE, SMALLEST * h / Math.min(w, h)) * STEP, titleRoom = (bottom - top) * 0.34f;
        TextOverlayItem title = fit(source.article.title, WHITE, true, rightToLeft, locale, right - left, titleRoom, 0.075f, least, true);
        if (title == null) title = fitOrCut("", WikiRead.shorten(source.article.title, 60), WHITE, true, rightToLeft, locale, right - left, (bottom - top) * 0.5f, 0.05f, least);
        place(title, left, right, top, rightToLeft);
        title.setWikiSource(source.as(WikiSource.TITLE));
        out.add(title);
        top += height(title) + gap * 0.5f;

        TextOverlayItem body = null;
        float from = Math.min(LARGEST, title.getSizeFraction() * h / Math.min(w, h) / STEP);
        for (int n = points.size(); n > 1 && body == null; n--) {   // fewer points before words too small to read
            body = fit(list(points.subList(0, n)), WORDS, false, rightToLeft, locale, right - left, bottom - top, from, READABLE, true);
        }
        if (body == null && !points.isEmpty()) {
            body = fitOrCut("\u2022 ", points.get(0), WORDS, false, rightToLeft, locale, right - left, bottom - top, from, 0f);
        }
        if (body != null) {
            place(body, left, right, top, rightToLeft);
            body.setWikiSource(source.as(WikiSource.POINTS));
            out.add(body);
        }
        out.add(credit);
        return out;
    }

    /** The credit alone, in its place at the foot of the frame: also how a deleted one is put back. */
    @NonNull
    public TextOverlayItem credit(@NonNull WikiSource source, boolean rightToLeft, @NonNull String words) {
        float room = w - 2 * margin, lean = room + margin * 0.7f;
        Locale locale = Locale.forLanguageTag(source.article.lang);
        // Smaller first, as far as Studio's smallest text: that is a part of the film's HEIGHT, so only a film no taller than
        // about 1.1 times its width has any smaller to go to. A taller one begins at the smallest, and its letters are large
        // against its width (50 pixels on 1080 x 2520).
        TextOverlayItem o = fit(words, QUIET, false, rightToLeft, locale, room, h * 0.3f, 0.022f, 0f, false);
        // Never cut: the rest of the card makes room for it. An address is split only when it is wider than the card itself:
        // than what holds its letters, drawn as much wider as a preview may draw them, and its box.
        float card = Math.min(w - 2 * PAD_EM * SMALLEST * h, w / (1f + WIDER)) - 2f;
        if (o == null) o = made(words, QUIET, false, rightToLeft, locale, room, SMALLEST, Math.max(lean, card));
        float[] wh = size(o);
        float top = h - margin * 0.6f - wh[1], ink = wh[0] - 2 * PAD_EM * o.getSizeFraction() * h;
        // An address a little too wide stands into the far margin; one wider still has the credit in the middle of the card,
        // so that it is as far from both edges.
        if (ink > lean + 1f) place(o, (w - wh[0]) / 2f, (w + wh[0]) / 2f, top, rightToLeft);
        else place(o, margin, w - margin, top, rightToLeft);
        o.setWikiSource(source.as(WikiSource.CREDIT));
        return o;
    }

    /** Long enough to read it all aloud once, within reason. */
    public static long readingMs(@NonNull List<String> points) {
        int n = 0;
        for (String p : points) n += MainPoints.weight(p);
        return Math.max(6_000L, Math.min(30_000L, 2_000L + n * 60L));
    }

    private static String list(List<String> points) {
        StringBuilder s = new StringBuilder();
        for (String p : points) s.append(s.length() == 0 ? "" : "\n\n").append("\u2022 ").append(p);
        return s.toString();
    }

    /**
     * A text object no wider or taller than the room, at the largest size from {@code from} down (as parts of the frame's
     * shorter side); null when it does not fit at {@code least} either. {@code least} 0 = the smallest there is.
     *
     * @param split a word still too wide at a readable size is split, rather than everything made tiny or cut in front of it
     */
    @Nullable
    private TextOverlayItem fit(String words, int colour, boolean bold, boolean rightToLeft, Locale locale,
                                float roomW, float roomH, float from, float least, boolean split) {
        float side = Math.min(w, h) / h;   // sizes are kept as parts of the frame's height
        float floor = Math.max(SMALLEST, least * side);
        float size = Math.max(floor, from * side);
        float splitOver = 0f;
        if (split) {
            float[] wh = size(made(words, colour, bold, rightToLeft, locale, roomW, Math.max(floor, READABLE * side), 0f));
            if (wh[0] > roomW + 1f) splitOver = roomW;
        }
        while (true) {
            TextOverlayItem o = made(words, colour, bold, rightToLeft, locale, roomW, size, splitOver);
            float[] wh = size(o);
            if (wh[0] <= roomW + 1f && wh[1] <= roomH) return o;
            if (size <= floor * 1.0001f) return null;
            size = Math.max(floor, size * 0.97f);
        }
    }

    /** {@link #fit}; what is still too long is cut after a word, or inside one where that would leave less than half of the room's worth. */
    private TextOverlayItem fitOrCut(String before, String words, int colour, boolean bold, boolean rightToLeft, Locale locale,
                                     float roomW, float roomH, float from, float least) {
        TextOverlayItem o = fit(before + words, colour, bold, rightToLeft, locale, roomW, roomH, from, least, true);
        BreakIterator at = BreakIterator.getLineInstance(locale), letters = BreakIterator.getCharacterInstance(locale);
        at.setText(words);
        letters.setText(words);
        for (int most = words.length() * 9 / 10; o == null && most > 0; most = most * 9 / 10) {
            int end = at.isBoundary(most) ? most : at.preceding(most);
            if (end < most / 2) end = letters.isBoundary(most) ? most : letters.preceding(most);
            if (end <= 0) break;
            o = fit(before + words.substring(0, end).trim() + "\u2026", colour, bold, rightToLeft, locale, roomW, roomH, from, least, true);
        }
        float side = Math.min(w, h) / h;
        return o != null ? o : made(before + "\u2026", colour, bold, rightToLeft, locale, roomW, Math.max(SMALLEST, least * side), roomW);
    }

    /** @param splitOver a word wider than this is split, with a hyphen where the language has rules for it; 0 = never */
    private TextOverlayItem made(String words, int colour, boolean bold, boolean rightToLeft, Locale locale, float roomW, float size, float splitOver) {
        TextOverlayItem o = new TextOverlayItem(words, colour, 0.5f, 0.5f, size, 0f);
        o.setBold(bold);
        o.setTextAlign(rightToLeft ? TextOverlayItem.ALIGN_RIGHT : TextOverlayItem.ALIGN_LEFT);
        o.setShadowColorInt(0);   // on its own dark panel a shadow only blurs small words
        float wrap = roomW / (size * h) - 2 * PAD_EM;
        o.setText(broken(o, words, wrap, locale, splitOver));
        o.setWrapEm(wrap);
        return o;
    }

    /**
     * Studio wraps words at spaces only. Chinese, Japanese and Thai have none, so a line break is put in where the language
     * allows one before a stretch without spaces would run out of the box.
     */
    private String broken(TextOverlayItem o, String words, float wrapEm, Locale locale, float splitOver) {
        StringBuilder out = new StringBuilder();
        float room = wrapEm * o.getSizeFraction() * h * (1f - 1.25f * WIDER);
        float bullet = inkWidth(o, "\u2022 x") - inkWidth(o, "x");
        for (String line : words.split("\n", -1)) {
            if (out.length() > 0 || line.isEmpty()) out.append(out.length() == 0 ? "" : "\n");
            boolean first = true;
            for (String word : line.split(" ", -1)) {
                if (!first) out.append(' ');
                first = false;
                // What is before the word on its line: only a bullet is so short that it matters.
                float used = line.startsWith("\u2022 ") && line.indexOf(' ') + 1 == line.indexOf(word) ? bullet : 0f;
                // An address stays whole, to be read and typed from the film; only one wider than the card itself is broken
                // (splitOver; see credit()).
                if (word.length() < 2 || used + inkWidth(o, word) <= room || isAddress(word) && !(splitOver > 0f && inkWidth(o, word) > splitOver)) {
                    out.append(word);
                    continue;
                }
                BreakIterator at = BreakIterator.getLineInstance(locale);
                at.setText(word);
                int from = 0, last = 0;
                for (int b = at.next(); b != BreakIterator.DONE; b = at.next()) {
                    if (last > from && used + inkWidth(o, word.substring(from, b)) > room) {
                        out.append(word, from, last).append('\n');
                        from = last;
                        used = 0f;
                    }
                    if (splitOver > 0f && inkWidth(o, word.substring(from, b)) > splitOver) {
                        while (used + inkWidth(o, word.substring(from, b)) > room) {
                            String rest = word.substring(from, b);
                            int n = measure.hyphenAt(rest, o, h, room - used, locale);
                            boolean hyphen = n > 0 && n < rest.length() && used + inkWidth(o, rest.substring(0, n) + "-") <= room;
                            if (!hyphen) n = lettersIn(rest, o, room - used, locale);
                            if (n >= rest.length()) break;
                            out.append(rest, 0, n).append(hyphen ? "-\n" : "\n");
                            from += n;
                            used = 0f;
                        }
                    }
                    last = b;
                }
                out.append(word.substring(from));
            }
        }
        return out.toString();
    }

    /** "creativecommons.org/licenses/by-sa/4.0": a site's name, then a path. */
    private static boolean isAddress(String word) {
        int dot = word.indexOf('.'), slash = word.indexOf('/');
        return dot > 0 && slash > dot + 1;
    }

    /** How many letters fit, at least one. */
    private int lettersIn(String word, TextOverlayItem like, float room, Locale locale) {
        BreakIterator at = BreakIterator.getCharacterInstance(locale);
        at.setText(word);
        int n = at.next();
        for (int b = n; b != BreakIterator.DONE && inkWidth(like, word.substring(0, b)) <= room; b = at.next()) n = b;
        return n;
    }

    private float inkWidth(TextOverlayItem like, String words) {
        TextOverlayItem o = new TextOverlayItem(words, 0, 0.5f, 0.5f, like.getSizeFraction(), 0f);
        o.setBold(like.isBold());
        float[] wh = new float[2];
        measure.size(o, h, wh);
        return wh[0] - 2 * PAD_EM * o.getSizeFraction() * h;
    }

    private void place(TextOverlayItem o, float left, float right, float top, boolean rightToLeft) {
        float[] wh = size(o);
        o.setCenter((rightToLeft ? right - wh[0] / 2f : left + wh[0] / 2f) / w, (top + wh[1] / 2f) / h);
        keepLines(o, wh[0]);
    }

    /**
     * Letters may also come out narrower, and a word that just missed its line would go up to it: the box, drawn about its
     * middle, would grow to both sides and leave the card. Words that wrap get a box little wider than their longest line.
     */
    private void keepLines(TextOverlayItem o, float width) {
        float wrap = o.getWrapEm(), em = o.getSizeFraction() * h;
        float[] unwrapped = new float[2];
        o.setWrapEm(0f);
        measure.size(o, h, unwrapped);
        o.setWrapEm(wrap);
        if (wrap <= 0f || unwrapped[0] <= width + 1f) return;   // one line, or only breaks of its own: room to be rewritten in
        o.setWrapEm(Math.min(wrap, (width / em - 2 * PAD_EM) * (1f + WIDER) / (1f - WIDER)));
    }

    private float topOf(TextOverlayItem o) { return o.getCenterY() * h - height(o) / 2f; }

    private float height(TextOverlayItem o) { return size(o)[1]; }

    private float[] size(TextOverlayItem o) {
        float[] wh = new float[2];
        measure.size(o, h, wh);
        float wrap = o.getWrapEm();
        if (wrap > 0f) {   // as high as it can become (see WIDER)
            float[] tight = new float[2];
            o.setWrapEm(wrap * (1f - WIDER));
            measure.size(o, h, tight);
            o.setWrapEm(wrap);
            wh[1] = Math.max(wh[1], tight[1]);
        }
        return wh;
    }
}
