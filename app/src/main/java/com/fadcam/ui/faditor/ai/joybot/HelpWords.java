package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a hurried question for {@link HelpBook}: puts slips of the thumb right against the words the help book itself
 * uses, lets the words of a phrase stand in any order, and tells when a question is about something the app knows
 * nothing of, so Joybot says so instead of guessing from the one word that happened to fit. English only; pure Java.
 */
public final class HelpWords {

    private HelpWords() {}

    /** Words that say nothing about the subject: never counted, never needed, never put right into another word. */
    private static final Set<String> SMALL = set("a an the my your our his her their its it this that these those of to is are "
            + "am was were be been being i me us we you he she they do does did done doing can could would should will wont dont "
            + "doesnt didnt cant isnt arent have has had having get got getting how what whats where wheres when why who which "
            + "if and or but so then than there here with for from at by as about in on into onto some any all just please pls "
            + "plz want wants need needs like really very too also again still ok okay hey hi hello joybot im ive id ill lets "
            + "now go going goes thing things stuff way ways one ones up out off no not yes help tell let know "
            + "mom mum mama dad papa grandma grandpa nana wife wifes husband husbands son sons daughter daughters kid kids "
            + "baby friend friends sister brother aunt uncle boss teacher family somebody someone everyone everybody "
            + "today yesterday yesterdays tomorrow time times minute minutes ago already ever never always tonight "
            + "work works working try tried trying use used using keep keeps keeping because gonna wanna gotta cool nice good "
            + "bad stupid thanks thank damn ugh omg lol even much many more most other another every each something anything "
            + "nothing everything youtube instagram facebook tiktok whatsapp gmail");

    /** Everyday words the app is not about, so they are left as typed: "pasta" is not a slip for "paste". */
    private static final Set<String> ELSEWHERE = set("cake cakes baking pasta pizza food dinner lunch cook cooking "
            + "weather sunny football soccer score team horse horses dog dogs cats fleas car cars tire tires "
            + "bus train flight flights plane hotel ticket tickets office bank money pay price prices stocks "
            + "doctor medicine health exercise weigh weight tall country capital president king queen "
            + "history math maths homework school exam essay chess printer printers print shirt shoes clothes dress "
            + "garden plant plants tree trees river planet planets wars france spanish german paris london america "
            + "china japan news calendar meeting marry birthday christmas church bible god prayer netflix spotify "
            + "amazon uber charger ringtone mountain coffee beer wine milk eggs bread meat chicken fish movie actor "
            + "taxes lawyer job jobs salary passport visa hospital police "
            + "invented inventor history science physics biology chemistry geography language lesson class college student "
            + "marriage wedding married single divorce love hate angry sad happy lonely tired bored sick pain headache tooth "
            + "teeth hair skin bones brain hungry thirsty breakfast tea juice sugar salt butter rice soup salad apple banana "
            + "orange potato kitchen bathroom bedroom sofa chair floor roof garage bike bicycle motorcycle truck boat ship "
            + "airport road street bridge city village farm cow pig sheep goat bird birds snake spider insect elephant lion "
            + "tiger monkey bear rabbit mouse rat winter summer spring autumn january february march april june july august "
            + "september october november december monday tuesday wednesday thursday friday saturday sunday morning evening "
            + "afternoon midnight noon century ancient modern army soldier battle weapon knife sword election vote law court "
            + "judge crime thief prison insurance loan mortgage rent salary wage customer market factory company business "
            + "manager worker engineer nurse dentist artist writer poet novel poem library museum theater concert guitar "
            + "piano violin trumpet dance dancing swim swimming tennis basketball baseball golf hockey olympics champion "
            + "winner loser coach stadium twitch zoom skype photoshop excel word powerpoint windows laptop keyboard");

    /** Shortened words, put back to the word the book uses. */
    private static final Map<String, String> SHORT = new HashMap<>();
    static {
        String[] s = {"vid", "video", "vids", "videos", "pic", "picture", "pics", "pictures", "rec", "record", "fone", "phone",
                "u", "you", "ur", "your", "btn", "button", "proj", "project", "bg", "background", "cam", "camera", "bak", "back", "snd", "send", "ppl", "people"};
        for (int i = 0; i < s.length; i += 2) SHORT.put(s[i], s[i + 1]);
    }

    private static Set<String> set(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }

    /** Every word of the book: more for each key that uses it, 1 for a word only the answers use. */
    private static final Map<String, Integer> BOOK = new HashMap<>();
    private static final Map<String, String> MENDED = new HashMap<>();
    private static boolean read;

    private static synchronized void readBook() {
        if (read) return;
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            for (String k : t.keys) for (String w : words(k)) BOOK.merge(w, 3, Integer::sum);
        }
        for (HelpBook.Topic t : HelpBook.TOPICS) for (String w : words(t.answer)) BOOK.putIfAbsent(w, 1);
        read = true;
    }

    /** The words of {@code s} in lower case; "can't" is one word, "cant". */
    @NonNull
    static List<String> words(@NonNull String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.toLowerCase(Locale.US).replaceAll("['’]", "").split("[^\\p{L}\\p{Nd}]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{Nd}'’]+");

    /** {@code text} with each misspelt word put right; everything else, capitals and marks included, is left as it was. */
    @NonNull
    public static String mend(@NonNull String text) {
        readBook();
        Matcher m = WORD.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String was = m.group(), now = mendWord(was.toLowerCase(Locale.US));
            m.appendReplacement(b, Matcher.quoteReplacement(now == null ? was : now));
        }
        return m.appendTail(b).toString();
    }

    /** The word meant, or null when {@code w} is fine or nothing is near it. */
    private static synchronized String mendWord(String w) {
        String full = SHORT.get(w);
        if (full != null) return full;
        if (w.length() < 3 || !w.matches("[a-z]+") || known(w)) return null;
        if (MENDED.containsKey(w)) return MENDED.get(w);
        String best = null;
        int bestCost = Integer.MAX_VALUE, bestUse = 0;
        for (Map.Entry<String, Integer> e : BOOK.entrySet()) {
            int c = slip(w, e.getKey()), use = e.getValue();
            if (c == Integer.MAX_VALUE || c > bestCost) continue;
            if (c < bestCost || use > bestUse || use == bestUse && e.getKey().compareTo(best) < 0) {
                best = e.getKey();
                bestCost = c;
                bestUse = use;
            }
        }
        for (String s : SMALL) {
            int c = slip(w, s);
            if (c < bestCost || c == bestCost && best != null && c != Integer.MAX_VALUE && bestUse <= 1) { best = s; bestCost = c; bestUse = 2; }
        }
        if (MENDED.size() > 500) MENDED.clear();
        MENDED.put(w, best);
        return best;
    }

    /** Spelt right already: a small word, one of the book's (with an ending or without), or plainly about something else. */
    private static boolean known(String w) { return SMALL.contains(w) || ELSEWHERE.contains(w) || inBook(w); }

    private static boolean inBook(String w) {
        if (BOOK.containsKey(w)) return true;
        for (String end : new String[]{"s", "es", "ed", "d", "ing", "er", "ly"}) {
            if (!w.endsWith(end) || w.length() - end.length() < 3) continue;
            String stem = w.substring(0, w.length() - end.length());
            if (BOOK.containsKey(stem) || end.equals("ing") && BOOK.containsKey(stem + "e")) return true;
            int n = stem.length();
            if (n > 3 && stem.charAt(n - 1) == stem.charAt(n - 2) && BOOK.containsKey(stem.substring(0, n - 1))) return true;
        }
        return false;
    }

    /**
     * What it takes to have typed {@code w} for {@code meant}: cheap for swapped or missing letters, dearer for a wrong one;
     * MAX_VALUE when it is too far to be a slip. Short words get one slip, long ones two.
     */
    private static int slip(String w, String meant) {
        int a = w.length(), b = meant.length();
        if (b < 3 || Math.abs(a - b) > 2) return Integer.MAX_VALUE;
        boolean swappedStart = a == b && w.charAt(0) == meant.charAt(1) && w.charAt(1) == meant.charAt(0);
        if (w.charAt(0) != meant.charAt(0) && !swappedStart) return Integer.MAX_VALUE;
        int[][] d = new int[a + 1][b + 1];
        for (int i = 0; i <= a; i++) d[i][0] = i * 10;
        for (int j = 0; j <= b; j++) d[0][j] = j * 8;
        for (int i = 1; i <= a; i++) {
            for (int j = 1; j <= b; j++) {
                char x = w.charAt(i - 1), y = meant.charAt(j - 1);
                int v = d[i - 1][j - 1] + (x == y ? 0 : 11);
                v = Math.min(v, d[i][j - 1] + 8);                                          // left a letter out
                v = Math.min(v, d[i - 1][j] + (i > 1 && x == w.charAt(i - 2) ? 7 : 10));    // one too many
                if (i > 1 && j > 1 && x == meant.charAt(j - 2) && w.charAt(i - 2) == y) v = Math.min(v, d[i - 2][j - 2] + 7);
                d[i][j] = v;
            }
        }
        int most = a == 3 ? 7 : a == 4 ? 11 : a <= 6 ? 14 : 19;
        if (a >= 4 && b == a + 2) most = Math.max(most, 16);   // "butn": every letter typed is right, two are left out
        return d[a][b] <= most ? d[a][b] : Integer.MAX_VALUE;
    }

    /**
     * How well a phrase of the book fits when it doesn't stand there word for word: nearly all its letters when only small
     * words differ ("old phone as camera" for "old phone as a camera"), some of them when its words stand in another order
     * or apart ("recording of the screen" for "screen recording"). 0 for no fit.
     */
    static int loose(@NonNull String key, @NonNull String q) {
        int letters = 0, count = 0;
        StringBuilder run = new StringBuilder();
        for (String w : words(key)) {
            if (SMALL.contains(w)) continue;
            if (!q.contains(" " + (w.length() <= 3 ? w + " " : stem(w)))) return 0;
            letters += w.length();
            count++;
            run.append(' ').append(w);
        }
        if (count < 2) return 0;
        StringBuilder said = new StringBuilder();
        for (String w : words(q)) if (!SMALL.contains(w)) said.append(' ').append(w);
        return said.indexOf(run.toString()) >= 0 ? letters - 2 : (letters - 2) * 3 / 5;
    }

    private static String stem(String w) {
        for (String end : new String[]{"ings", "ing", "ed", "es", "s"}) {
            if (w.endsWith(end) && w.length() - end.length() >= 4) return w.substring(0, w.length() - end.length());
        }
        return w;
    }

    /** Words that make a picture of anything at all: "draw a horse" is a question about drawing. */
    private static final Set<String> MAKING = set("draw paint sketch doodle animate film record drawing painting sketching "
            + "filming recording");

    /**
     * The question is about something else, and {@code t} only shares a word with it: as many of its words are strange to
     * the whole book as fit the topic ("how do I print my drawing on a shirt", "cook the pasta faster").
     */
    static boolean beside(@NonNull HelpBook.Topic t, @NonNull String q) {
        readBook();
        Set<String> keys = new HashSet<>();
        for (String k : t.keys) {
            if (HelpBook.fit(k, q) > 0) for (String w : words(k)) if (!SMALL.contains(w)) keys.add(stem(w));
        }
        int strange = 0, fits = 0;
        for (String w : words(q)) {
            if (SMALL.contains(w) || w.matches("\\d+")) continue;
            if (MAKING.contains(w) && strange == 0) return false;
            boolean fit = false;
            for (String k : keys) if (w.startsWith(k)) { fit = true; break; }
            if (fit) fits++;
            else if (!inBook(w) || ELSEWHERE.contains(w) && BOOK.getOrDefault(w, 0) <= 1) strange++;
        }
        return strange > 0 && strange >= fits;
    }
}
