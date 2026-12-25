package cc.joycreator.webpage;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The words of a saved web page and where they stand on its picture: headings and paragraphs, each cut into the sentences
 * a person can choose. Made from what {@code assets/webpage/measure.js} measured. Pure Java.
 */
public final class WebPageText {

    /** The most a page may hold; the rest is left out. */
    static final int MOST_PASSAGES = 5000, MOST_LETTERS = 20_000, MOST_SENTENCES = 2000, MOST_BOXES = 400;

    /** One sentence: letters {@code from} to {@code to} of its passage, and a box {x, y, w, h} for every line it stands on. */
    public static final class Sentence {
        public final int from, to;
        public final List<int[]> boxes;

        Sentence(int from, int to, List<int[]> boxes) {
            this.from = from;
            this.to = to;
            this.boxes = Collections.unmodifiableList(boxes);
        }

        public int top() {
            int top = Integer.MAX_VALUE;
            for (int[] b : boxes) top = Math.min(top, b[1]);
            return top;
        }

        public int bottom() {
            int bottom = 0;
            for (int[] b : boxes) bottom = Math.max(bottom, b[1] + b[3]);
            return bottom;
        }
    }

    /** One heading ({@code level} 1 to 6) or paragraph (0). */
    public static final class Passage {
        public final int level;
        public final String text;
        public final List<Sentence> sentences;

        Passage(int level, String text, List<Sentence> sentences) {
            this.level = level;
            this.text = text;
            this.sentences = Collections.unmodifiableList(sentences);
        }

        public String words(Sentence s) { return text.substring(s.from, s.to).trim(); }

        public int top() { return sentences.get(0).top(); }

        /** Read right to left (Hebrew, Arabic): by its first letter, as a browser's "auto". */
        public boolean rtl() {
            for (int i = 0; i < text.length(); i++) {
                byte d = Character.getDirectionality(text.charAt(i));
                if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
                if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
            }
            return false;
        }
    }

    /** What the page said of itself when it was measured. */
    public final String title;
    /** The page's width and height in its own px. */
    public final double width, height;
    /** It has a box for a password. */
    public final boolean asksPassword;
    public final List<Passage> passages;

    private WebPageText(String title, double width, double height, boolean asksPassword, List<Passage> passages) {
        this.title = title;
        this.width = width;
        this.height = height;
        this.asksPassword = asksPassword;
        this.passages = passages;
    }

    int letters() {
        int n = 0;
        for (Passage p : passages) n += p.text.length();
        return n;
    }

    /**
     * Reads {@code measured}: {"title","w","h","pw",blocks:[{"l":level,"p":[word,x,y,w,h, ...]}]}. A word that begins with a
     * space had one before it; an empty word is more room for the word before it. Boxes come out in px of a picture
     * {@code pictureWidth} wide and no lower than {@code most}. Null when it is not that.
     */
    static WebPageText read(String measured, int pictureWidth, int most) {
        try {
            JsonObject o = JsonParser.parseString(measured).getAsJsonObject();
            double w = o.get("w").getAsDouble(), h = o.get("h").getAsDouble();
            if (!(w >= 1) || !(h >= 1) || Double.isInfinite(w) || Double.isInfinite(h)) return null;
            double k = pictureWidth / w;
            int tall = (int) Math.min(most, Math.ceil(h * k));
            List<Passage> out = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("blocks")) {
                if (out.size() >= MOST_PASSAGES) break;
                Passage p = passage(e.getAsJsonObject(), k, pictureWidth, tall);
                if (p != null) out.add(p);
            }
            out.sort((a, b) -> Integer.compare(a.top(), b.top()));           // headings must come top to bottom
            return new WebPageText(tidy(o.get("title").getAsString()), w, h, o.get("pw").getAsBoolean(), Collections.unmodifiableList(out));
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    private static Passage passage(JsonObject o, double k, int wide, int tall) {
        JsonArray p = o.getAsJsonArray("p");
        StringBuilder text = new StringBuilder();
        List<int[]> words = new ArrayList<>();                               // {from, x, y, w, h}
        for (int i = 0; i + 4 < p.size(); i += 5) {
            String s = p.get(i).getAsString();
            if (text.length() + s.length() > MOST_LETTERS) break;
            if (text.length() == 0) s = s.trim();
            int from = text.length() + (s.startsWith(" ") ? 1 : 0);         // the space before it is the last sentence's
            text.append(s);
            int[] b = box(p.get(i + 1).getAsDouble() * k, p.get(i + 2).getAsDouble() * k, p.get(i + 3).getAsDouble() * k, p.get(i + 4).getAsDouble() * k, wide, tall);
            if (b == null) continue;
            if (s.isEmpty() && from > 0) from--;                             // the same word, on its next line
            words.add(new int[]{from, b[0], b[1], b[2], b[3]});
        }
        String all = text.toString();
        List<Sentence> out = new ArrayList<>();
        int at = 0;
        for (int[] cut : cuts(all)) {
            List<int[]> boxes = new ArrayList<>();
            while (at < words.size() && words.get(at)[0] < cut[1]) {
                int[] w = words.get(at++);
                if (boxes.size() < MOST_BOXES) join(boxes, new int[]{w[1], w[2], w[3], w[4]});
            }
            if (!boxes.isEmpty() && out.size() < MOST_SENTENCES) out.add(new Sentence(cut[0], cut[1], boxes));
        }
        int level = o.get("l").getAsInt();
        return out.isEmpty() ? null : new Passage(Math.max(0, Math.min(6, level)), all, out);
    }

    /** The part on the picture, or null when none of it is. */
    private static int[] box(double x, double y, double w, double h, int wide, int tall) {
        int l = (int) Math.max(0, Math.floor(x)), t = (int) Math.max(0, Math.floor(y));
        int r = (int) Math.ceil(Math.min(wide, x + w)), b = (int) Math.ceil(Math.min(tall, y + h));
        return r - l < 1 || b - t < 1 ? null : new int[]{l, t, r - l, b - t};
    }

    /** A word on the line of the one before it makes that box longer; else it begins a line. */
    private static void join(List<int[]> boxes, int[] w) {
        if (!boxes.isEmpty()) {
            int[] b = boxes.get(boxes.size() - 1);
            int shared = Math.min(b[1] + b[3], w[1] + w[3]) - Math.max(b[1], w[1]);
            int gap = Math.max(b[0], w[0]) - Math.min(b[0] + b[2], w[0] + w[2]);
            if (shared * 2 > Math.min(b[3], w[3]) && gap < 3 * Math.max(b[3], w[3])) {
                int r = Math.max(b[0] + b[2], w[0] + w[2]), low = Math.max(b[1] + b[3], w[1] + w[3]);
                b[0] = Math.min(b[0], w[0]);
                b[1] = Math.min(b[1], w[1]);
                b[2] = r - b[0];
                b[3] = low - b[1];
                return;
            }
        }
        boxes.add(w);
    }

    /** "Dr. Lee", "J. Smith", "e.g. This": the dot does not end the sentence. */
    private static final Pattern GOES_ON = Pattern.compile(
            "(?s)(.*[\\s(\"])?(\\p{Lu}|Dr|Mr|Mrs|Ms|Prof|St|Jr|Sr|vs|No|Fig|e\\.g|i\\.e|cf|ca|approx)\\.\\s*");

    /** Where the sentences of {@code text} begin and end. */
    static List<int[]> cuts(String text) {
        List<int[]> out = new ArrayList<>();
        BreakIterator it = BreakIterator.getSentenceInstance(Locale.ROOT);
        it.setText(text);
        int from = it.first();
        for (int to = it.next(); to != BreakIterator.DONE; to = it.next()) {
            if (to < text.length() && GOES_ON.matcher(text.substring(Math.max(from, to - 40), to)).matches()) continue;
            if (!text.substring(from, to).trim().isEmpty()) out.add(new int[]{from, to});
            from = to;
        }
        return out;
    }

    static String tidy(String s) {
        String t = s.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return t.length() <= 300 ? t : t.substring(0, Character.isHighSurrogate(t.charAt(299)) ? 299 : 300);
    }
}
