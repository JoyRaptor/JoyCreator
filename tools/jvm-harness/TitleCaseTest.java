import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TextStyleResolver;

/**
 * STU-titleedge: a title's drawn letters stand one for one on its typed letters, in every case choice. The renderer lays the
 * drawn words out in runs cut from the typed ones: a drawn string that is longer loses its last letters ("Straße" in all caps
 * was "STRASSE" cut to "STRASS").
 * Run: bash tools/jvm-harness/run-titlecase.sh
 */
public class TitleCaseTest {
    static int passed, failed;

    static void check(String what, boolean ok, String is) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : ": " + is));
        if (ok) passed++; else failed++;
    }

    static String drawn(String words, String how) {
        TextOverlayItem o = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        o.setTextCase(how);
        return o.applyCase(words);
    }

    public static void main(String[] a) {
        String[] cases = {TextOverlayItem.CASE_NONE, TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_SMALL_CAPS, TextOverlayItem.CASE_CAPITALIZE_FIRST};
        // sharp s; the ffi, fl and fi signs; an n with its apostrophe; plain words, accents, Greek with a last sigma, a face (two places), j with a caron, a Greek i with two marks, i with and without its dot
        String[] words = {"Stra\u00dfe", "\u00df", "o\ufb03ce", "\ufb02y", "\ufb01n", "\u0149 x", "\u01f0", "\u0390", "istanbul", "\u0130\u0131", "Hello there", "caf\u00e9", "\u03bb\u03cc\u03b3\u03bf\u03c2", "hi \ud83d\ude00 you", "a\u0301b"};
        // The capitals are made in the phone's language: in Turkish an i gets its dot, one letter for one. Lithuanian has its own dots.
        for (String phone : new String[]{"en", "tr", "lt", "de"}) {
            java.util.Locale.setDefault(new java.util.Locale(phone));
            for (String how : cases) for (int i = 0; i < words.length; i++) {
                String d = drawn(words[i], how);
                check(phone + ": " + how + " of word " + i + " stays as long", d.length() == words[i].length(), words[i].length() + " letters became " + d.length());
            }
        }
        java.util.Locale.setDefault(java.util.Locale.ENGLISH);
        check("the last letter of Stra\u00dfe is still an E", drawn("Stra\u00dfe", TextOverlayItem.CASE_ALL_CAPS).endsWith("E"), drawn("Stra\u00dfe", TextOverlayItem.CASE_ALL_CAPS));
        check("all caps is the capitals", drawn("caf\u00e9 one", TextOverlayItem.CASE_ALL_CAPS).equals("CAF\u00c9 ONE"), drawn("caf\u00e9 one", TextOverlayItem.CASE_ALL_CAPS));
        // Letters of two places (Deseret) have capitals too: whole words that keep their length are made capitals as before.
        check("a letter of two places still gets its capital", drawn("\ud801\udc28", TextOverlayItem.CASE_ALL_CAPS).equals("\ud801\udc00"), "it did not");
        // Part of a title in another colour, ending on such a letter: the letters after it keep their places.
        for (int i = 0; i < words.length; i++) for (int end = 1; end <= words[i].length(); end++) for (String how : cases) {
            StringBuilder b = new StringBuilder();
            TextStyleResolver.applyCaseToRange(b, words[i], 0, end, how, true);
            int first = b.length();
            TextStyleResolver.applyCaseToRange(b, words[i], end, words[i].length(), how, false);
            check(how + ": word " + i + " coloured up to letter " + end + " keeps its places", first == end && b.length() == words[i].length(), first + " and " + b.length());
        }
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}