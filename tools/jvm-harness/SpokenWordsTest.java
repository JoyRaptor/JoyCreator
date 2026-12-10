import com.fadcam.ui.faditor.audio.SpokenWords;

import java.util.Locale;

/**
 * P073 voiceover from typed words: what gets spoken, what the clip is called, and that only an
 * installed offline voice in the phone's language is ever chosen (never one that needs a network).
 */
public class SpokenWordsTest {
    static int fails = 0, total = 0;
    static void check(boolean c, String n) {
        total++;
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }

    public static void main(String[] args) {
        // clean
        check(SpokenWords.clean(null).isEmpty(), "no words: nothing to speak");
        check(SpokenWords.clean("  \n\t ").isEmpty(), "only spaces: nothing to speak");
        check(SpokenWords.clean("  Hello\n\n  there\tfriend ").equals("Hello there friend"),
                "line breaks and tabs become single spaces");
        StringBuilder big = new StringBuilder();
        while (big.length() < SpokenWords.MAX_CHARS + 500) big.append("word ");
        String cut = SpokenWords.clean(big.toString());
        check(cut.length() <= SpokenWords.MAX_CHARS, "long text fits the engine's limit (" + cut.length() + ")");
        check(cut.endsWith("word"), "long text is cut at a word break, not mid-word");
        StringBuilder solid = new StringBuilder();
        while (solid.length() < SpokenWords.MAX_CHARS + 10) solid.append('x');
        check(SpokenWords.clean(solid.toString()).length() == SpokenWords.MAX_CHARS,
                "text with no spaces is cut at the limit");

        // label
        check(SpokenWords.label("Short line", 28).equals("Short line"), "short words are the whole label");
        String l = SpokenWords.label("Once upon a time in a little town by the sea", 20);
        check(l.endsWith("…") && l.length() <= 21 && !l.contains("  "), "long words cut with an ellipsis (" + l + ")");
        check(l.startsWith("Once upon a time"), "the label starts with the first words");

        // bestOffline
        Locale us = Locale.US;
        Locale[] locs = {Locale.UK, us, us, Locale.GERMANY};
        boolean[] net = {false, true, false, false};
        boolean[] inst = {true, true, true, true};
        check(SpokenWords.bestOffline(us, locs, net, inst) == 2,
                "same country and offline wins; the network voice is skipped");
        boolean[] netAll = {false, true, true, false};
        check(SpokenWords.bestOffline(us, locs, netAll, inst) == 0,
                "no offline en-US: an offline voice in the same language (en-GB)");
        boolean[] notInst = {false, true, false, true};
        check(SpokenWords.bestOffline(us, locs, net, notInst) == -1,
                "voices not downloaded are never picked");
        check(SpokenWords.bestOffline(Locale.FRANCE, locs, net, inst) == -1,
                "no French voice on the phone: none (an English voice would read French wrongly)");
        // Control: a naive pick of the first same-language voice takes the network one.
        int naive = -1;
        for (int i = 0; i < locs.length; i++) if (locs[i].equals(us)) { naive = i; break; }
        check(naive == 1 && net[naive], "control: the first en-US voice needs a network, so a naive pick would send the words out");

        System.out.println(fails == 0 ? ("SpokenWordsTest: " + total + " passed, 0 failed")
                : ("SpokenWordsTest: " + (total - fails) + " passed, " + fails + " failed"));
        if (fails != 0) System.exit(1);
    }
}
