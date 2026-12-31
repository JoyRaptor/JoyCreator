import com.fadcam.ui.faditor.model.TextOverlayItem;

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
        // sharp s; the "ffi" sign; an n with its apostrophe; plain words, accents, Greek with a last sigma, and a face (two places)
        String[] words = {"Stra\u00dfe", "\u00df", "o\ufb03ce", "\u0149 x", "Hello there", "caf\u00e9", "\u03bb\u03cc\u03b3\u03bf\u03c2", "hi \ud83d\ude00 you", "a\u0301b"};
        for (String how : cases) for (String w : words) {
            String d = drawn(w, how);
            check(how + " of " + w.length() + " letters stays as long", d.length() == w.length(), "\"" + d + "\" has " + d.length());
        }
        check("the last letter of Stra\u00dfe is still an E", drawn("Stra\u00dfe", TextOverlayItem.CASE_ALL_CAPS).endsWith("E"), drawn("Stra\u00dfe", TextOverlayItem.CASE_ALL_CAPS));
        check("all caps is the capitals", drawn("caf\u00e9 one", TextOverlayItem.CASE_ALL_CAPS).equals("CAF\u00c9 ONE"), drawn("caf\u00e9 one", TextOverlayItem.CASE_ALL_CAPS));
        // Letters of two places (Deseret) have capitals too: whole words that keep their length are made capitals as before.
        check("a letter of two places still gets its capital", drawn("\ud801\udc28", TextOverlayItem.CASE_ALL_CAPS).equals("\ud801\udc00"), "it did not");
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}