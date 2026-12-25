import com.fadcam.ui.faditor.slides.FrameTurns;

import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** A busy screen: the frames of a card are drawn and saved in turn, and no finger is timed by when the app heard of it. */
public class BusyScreenTest {
    static int ok, bad;
    static void check(String what, boolean yes) { if (yes) ok++; else { bad++; System.out.println("FAIL " + what); } }

    public static void main(String[] x) throws Exception {
        Random r = new Random(7);
        for (int frames : new int[]{1, 2, 3, 30, 121}) for (int sheets : new int[]{1, 2, 3}) for (int run = 0; run < 40; run++) {
            FrameTurns t = new FrameTurns(frames, sheets);
            int drawn = 0, saved = 0;
            boolean waiting = false, right = true;
            for (int step = 0; step < 100000 && !t.done(); step++) {
                boolean save = drawn > saved && r.nextInt(3) == 0;
                if (save) {
                    boolean go = t.savedOne();
                    saved++;
                    right &= go == waiting;       // told to go on exactly when it had stopped
                    if (go) waiting = false;
                } else if (!waiting && drawn < frames) {
                    int n = t.next();
                    right &= n == drawn;          // every frame once, in order
                    t.drew();
                    drawn++;
                    right &= drawn - saved <= sheets;
                    waiting = drawn < frames && t.next() < 0;    // as the app does: it asks again at once
                    right &= !waiting || drawn - saved == sheets;
                }
            }
            check(frames + " frames on " + sheets + " sheets", right && t.done() && drawn == frames && saved == frames && t.next() < 0);
        }

        // "now - down > hold" asked of the clock instead of the event: a tap heard late is a hold.
        Pattern clock = Pattern.compile("(currentTimeMillis|uptimeMillis|elapsedRealtime)\\(\\)\\s*-\\s*\\w*[dD]own(At|Time|Ms)?\\b");
        StringBuilder late = new StringBuilder();
        try (java.util.stream.Stream<Path> all = Files.walk(Paths.get("app/src/main/java/com/fadcam/ui/faditor"))) {
            for (Path f : (Iterable<Path>) all.filter(f -> f.toString().endsWith(".java"))::iterator) {
                Matcher m = clock.matcher(new String(Files.readAllBytes(f), "UTF-8"));
                while (m.find()) late.append(' ').append(f.getFileName()).append(": ").append(m.group()).append(';');
            }
        }
        check("holds go by the finger's own times:" + late, late.length() == 0);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
