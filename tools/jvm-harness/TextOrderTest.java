import com.fadcam.ui.faditor.transcript.CaptionAnimator;
import com.fadcam.ui.faditor.transcript.TextOrder;

import java.util.Arrays;

/**
 * Right-to-left titles and captions (edge hunt 12-22: Arabic and Hebrew came out backwards, letters pulled apart).
 * The pieces a line is drawn in must stand where a reader of that language expects them.
 */
public final class TextOrderTest {
    static int pass, fail;

    static void ok(String what, boolean good) {
        if (good) { pass++; System.out.println("PASS " + what); } else { fail++; System.out.println("FAIL " + what); }
    }

    static final String MARHABA = "\u0645\u0631\u062D\u0628\u0627", ALAM = "\u0628\u0627\u0644\u0639\u0627\u0644\u0645";
    static final String SHALOM = "\u05E9\u05DC\u05D5\u05DD", OLAM = "\u05E2\u05D5\u05DC\u05DD!";

    static String units(String s, CaptionAnimator.Granularity g) {
        StringBuilder sb = new StringBuilder();
        for (int[] u : CaptionAnimator.splitUnits(s, g)) sb.append('[').append(s, u[0], u[1]).append(']');
        return sb.toString();
    }

    static float[] place(String... words) {
        return TextOrder.wordOffsets(words.length, k -> words[k], k -> 10f * words[k].length(), 5f);
    }

    public static void main(String[] a) {
        CaptionAnimator.Granularity letter = CaptionAnimator.Granularity.LETTER;
        ok("English needs no ordering", TextOrder.levels("Hello, world 123!") == null && place("Hello", "world") == null);
        ok("emoji need no ordering", TextOrder.levels("\uD83D\uDE00 party") == null);

        ok("Arabic letters stay joined: one unit per word", units(MARHABA + " " + ALAM + " 123", letter)
                .equals("[" + MARHABA + "][" + ALAM + "][1][2][3]"));
        ok("Hebrew letters do not join: one unit each", CaptionAnimator.splitUnits(SHALOM, letter).length == 4);
        ok("English letters: one unit each, as before", units("fi ve", letter).equals("[f][i][v][e]"));

        float[] x = place(MARHABA, ALAM, "123");
        ok("Arabic line: the first word is at the right, the number at the left",
                x != null && x[2] == 0f && x[1] == 35f && x[0] == 35f + 75f);
        x = place(SHALOM, OLAM);
        ok("Hebrew line: the first word is at the right", x != null && x[1] == 0f && x[0] == 55f);
        x = place("Say", SHALOM, OLAM, "now");
        ok("Hebrew inside an English line turns round on its own",
                x != null && x[0] == 0f && x[2] == 35f && x[1] == 90f && x[3] == 135f);

        int[][] l = TextOrder.lettersOf(SHALOM);
        ok("Hebrew letters run from the right", l.length == 4 && l[0][0] == 3 && l[3][0] == 0);
        ok("English letters run from the left", TextOrder.lettersOf("abc")[0][0] == 0);
        ok("an emoji is one letter", TextOrder.lettersOf("\uD83D\uDE00a").length == 2);

        ok("a lone bracket in a right-to-left line is marked, so it faces the right way",
                TextOrder.marked("(", true).equals("\u200F("));
        ok("a word, or a left-to-right piece, is not marked",
                TextOrder.marked(SHALOM, true).equals(SHALOM) && TextOrder.marked("(", false).equals("("));

        int[][] j = TextOrder.joinZeroWidth(CaptionAnimator.splitUnits("five", letter), new float[]{12, 0, 9, 9});
        ok("the i of a joined fi goes with its f", Arrays.deepToString(j).equals("[[0, 2], [2, 3], [3, 4]]"));
        j = TextOrder.joinZeroWidth(CaptionAnimator.splitUnits("five", letter), new float[]{6, 5, 9, 9});
        ok("letters with a width of their own stay apart", j.length == 4);

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
