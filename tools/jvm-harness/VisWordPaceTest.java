import com.fadcam.vislab.model.VisType;
import com.fadcam.vislab.model.VisTypes;
import com.fadcam.vislab.words.TypedPace;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** W1-P041: a Words layer's Word pace knob sets how long each typed word stays (seconds per word). */
public class VisWordPaceTest {
    static int fails = 0, oks = 0;

    static void check(boolean ok, String what) {
        if (ok) oks++;
        else { fails++; System.out.println("FAIL: " + what); }
    }

    public static void main(String[] args) throws Exception {
        VisTypes types = VisTypes.parse(new String(Files.readAllBytes(new File("app/src/main/assets/vislab/types.json").toPath()), StandardCharsets.UTF_8));
        VisType w = types.type("words");
        int i = w.indexOf("pace");
        check(i >= 0, "the Words layer has a pace knob");
        if (i >= 0) {
            check(Math.abs(w.knobs.get(i).def - TypedPace.DEF) < 1e-6, "pace defaults to the old 0.6 s a word (looks keep their timing)");
            check(w.knobs.get(i).min <= 0.2f && w.knobs.get(i).max >= 3f, "pace goes from quick (0.2 s) to slow (3 s)");
            check(!w.knobs.get(i).rate, "pace is a plain slider");
        }
        check(TypedPace.beat(0.6f) == 0.6, "0.6 stays 0.6");
        check(TypedPace.beat(0f) == TypedPace.MIN && TypedPace.beat(99f) == TypedPace.MAX, "pace is kept in range");
        check(TypedPace.beat(1.23f) == 1.25, "pace snaps to 0.05 s so a slider drag does not rebuild the words every frame");
        double[] s = TypedPace.starts(3, 1.5);
        check(s.length == 3 && s[0] == 0 && s[1] == 1.5 && s[2] == 3.0, "typed words start a beat apart");
        check(!TypedPace.key("JOY", "", 0.6).equals(TypedPace.key("JOY", "", 1.2)), "two paces of the same words are two feeds");
        check(TypedPace.key("JOY", "", 0.6).equals(TypedPace.key("JOY", "", 0.6)), "same words, font and pace share one feed");
        System.out.println((fails == 0 ? "ok   " : "FAILED ") + oks + " of " + (oks + fails) + " word pace checks");
        if (fails > 0) System.exit(1);
    }
}
