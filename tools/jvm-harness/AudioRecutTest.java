import com.fadcam.ui.faditor.ai.AudioRecut;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** W1-P006: the rules for recutting a sound clip into kept pieces in a new order. */
public class AudioRecutTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }
    static List<long[]> pieces(long... v) {
        List<long[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < v.length; i += 2) out.add(new long[]{v[i], v[i + 1]});
        return out;
    }

    public static void main(String[] a) {
        // A clip trimmed to 1 s .. 11 s of its file.
        long in = 1000, out = 11000;
        check("two kept pieces, swapped: allowed", AudioRecut.check(in, out, pieces(6000, 9000, 1000, 4000)) == null);
        check("no pieces: refused", AudioRecut.check(in, out, new ArrayList<>()) != null);
        check("null pieces: refused", AudioRecut.check(in, out, null) != null);
        check("a piece before the trim: refused", AudioRecut.check(in, out, pieces(500, 3000)) != null);
        check("a piece past the trim: refused", AudioRecut.check(in, out, pieces(9000, 11500)) != null);
        check("a 50 ms sliver: refused", AudioRecut.check(in, out, pieces(2000, 2050)) != null);
        check("overlapping pieces (a sound played twice): refused",
                AudioRecut.check(in, out, pieces(2000, 5000, 4000, 7000)) != null);
        check("touching pieces: allowed", AudioRecut.check(in, out, pieces(2000, 5000, 5000, 7000)) == null);
        List<long[]> bad = new ArrayList<>(Arrays.asList(new long[]{2000, 3000}, null));
        check("a malformed piece: refused", AudioRecut.check(in, out, bad) != null);
        check("the whole trim in one piece is a no-op", AudioRecut.isWholeClip(in, out, pieces(1000, 11000)));
        check("part of it is not", !AudioRecut.isWholeClip(in, out, pieces(1000, 9000)));

        System.out.println(failed == 0 ? "AudioRecutTest: all passed" : "AudioRecutTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
