import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.fadcam.vislab.words.LetterEdges;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** W1-P040: Studio's letter animations on a VisLab Words layer: the letters' edges and the choice. */
public class VisLetterEdgesTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-5f;
    }

    public static void main(String[] args) throws Exception {
        float px = 96, pad = 0.25f;
        // "JOY" with advances 48, 96, 48 px = 2 text heights; box = 2 + 2 * pad = 2.5 text heights
        float[] row = new float[LetterEdges.MAX + 3];
        LetterEdges.of(new float[]{48, 96, 48}, px, pad, 2.5f, row, 3);
        check(near(row[3], 0.1f), "the first letter starts after the pad (0.25 / 2.5)");
        check(near(row[4], 0.3f) && near(row[5], 0.7f) && near(row[6], 0.9f), "each letter ends where its advance takes the pen");
        check(row[7] == LetterEdges.NONE && row[3 + LetterEdges.MAX - 1] == LetterEdges.NONE, "the rest of the row is unused");
        check(row[0] == 0 && row[2] == 0, "nothing before `at` is touched");

        float[] none = new float[LetterEdges.MAX];
        LetterEdges.of(new float[0], px, pad, 2.5f, none, 0);
        check(none[0] == LetterEdges.NONE, "an empty word has no letters");

        // 40 letters of 48 px: 31 cells, the last holding letters 31..40 and ending at the end of the text
        float[] adv = new float[40];
        java.util.Arrays.fill(adv, 48);
        float aspect = 20 + 2 * pad;
        float[] longRow = new float[LetterEdges.MAX];
        LetterEdges.of(adv, px, pad, aspect, longRow, 0);
        boolean rising = true;
        for (int j = 1; j < LetterEdges.MAX; j++) rising &= longRow[j] > longRow[j - 1];
        check(rising, "edges only grow, left to right");
        check(near(longRow[LetterEdges.MAX - 1], (pad + 20) / aspect), "a long word's last cell ends where the text ends");
        check(near(longRow[LetterEdges.MAX - 2], (pad + 30 * 0.5f) / aspect), "letters up to the 30th have their own cells");

        VisTypes types = VisTypes.parse(new String(Files.readAllBytes(new File("app/src/main/assets/vislab/types.json").toPath()), StandardCharsets.UTF_8));
        VisType w = types.type("words");
        int i = w.indexOf("letterIn");
        check(i >= 0, "the Words layer has a Letters arrive choice");
        if (i >= 0) {
            check(w.knobs.get(i).def == 0, "it starts as before: all at once (old looks unchanged)");
            check(w.knobs.get(i).options != null && w.knobs.get(i).options.length == 7, "seven choices: all at once and Studio's six letter entrances");
        }
        System.out.println((fails == 0 ? "ok   " : "FAILED ") + oks + " of " + (oks + fails) + " letter-edge checks");
        if (fails > 0) System.exit(1);
    }
}
