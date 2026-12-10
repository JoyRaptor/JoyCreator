import com.fadcam.ui.faditor.ai.joybot.PictureRefs;
import com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;

/**
 * BOT4-d: the drawing as a picture reference (size cap, data URL, how many references go) and what a finished picture
 * job may do when the drawing changed while it ran. Pure Java. Run: bash tools/jvm-harness/run-picturerefs.sh
 */
public class PictureRefsTest {

    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] args) {
        // ── size cap: long side at most 1024, never enlarged, shape kept ──
        int[] s = PictureRefs.fit(4000, 3000, PictureRefs.MAX_SIDE);
        check(s[0] == 1024 && s[1] == 768, "4000x3000 fits to 1024x768 (got " + Arrays.toString(s) + ")");
        s = PictureRefs.fit(1500, 6000, PictureRefs.MAX_SIDE);
        check(s[0] == 256 && s[1] == 1024, "a tall 1500x6000 fits to 256x1024 (got " + Arrays.toString(s) + ")");
        s = PictureRefs.fit(800, 600, PictureRefs.MAX_SIDE);
        check(s[0] == 800 && s[1] == 600, "a small 800x600 is not enlarged (got " + Arrays.toString(s) + ")");
        s = PictureRefs.fit(1024, 1024, PictureRefs.MAX_SIDE);
        check(s[0] == 1024 && s[1] == 1024, "exactly 1024 stays");
        s = PictureRefs.fit(100000, 10, PictureRefs.MAX_SIDE);
        check(s[0] == 1024 && s[1] >= 1, "a thin strip keeps at least 1 px (got " + Arrays.toString(s) + ")");
        check(PictureRefs.MAX_SIDE == 1024, "the cap is 1024 px");
        Random r = new Random(7);
        boolean allCapped = true;
        for (int i = 0; i < 2000; i++) {
            int w = 1 + r.nextInt(9000), h = 1 + r.nextInt(9000);
            int[] f = PictureRefs.fit(w, h, PictureRefs.MAX_SIDE);
            if (Math.max(f[0], f[1]) > 1024 || f[0] > w || f[1] > h || f[0] < 1 || f[1] < 1) { allCapped = false; break; }
        }
        check(allCapped, "2000 random sizes: never over 1024, never enlarged, never empty");
        // The cheap decode step never shrinks below the cap (the exact scale finishes it).
        check(PictureRefs.sampleSize(4000, 3000, 1024) == 2, "decode step for 4000 px is 2 (got " + PictureRefs.sampleSize(4000, 3000, 1024) + ")");
        check(PictureRefs.sampleSize(8192, 100, 1024) == 8, "decode step for 8192 px is 8");
        check(PictureRefs.sampleSize(900, 900, 1024) == 1, "no decode step under the cap");

        // ── data URL: the PNG's bytes, standard Base64 ──
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
        String url = PictureRefs.dataUrl(png, "image/png");
        check(url.startsWith("data:image/png;base64,"), "data URL starts with data:image/png;base64,");
        check(url.equals("data:image/png;base64," + Base64.getEncoder().encodeToString(png)), "data URL carries the bytes exactly");
        boolean b64ok = true;
        for (int n = 0; n < 70; n++) {
            byte[] b = new byte[n];
            r.nextBytes(b);
            String mine = PictureRefs.dataUrl(b, "image/png").substring("data:image/png;base64,".length());
            if (!mine.equals(Base64.getEncoder().encodeToString(b))) { b64ok = false; System.out.println("  differs at length " + n); break; }
        }
        check(b64ok, "Base64 matches java.util.Base64 for lengths 0-69 (all paddings)");

        // ── how many references go ──
        String att = "data:image/png;base64,ATT", drw = "data:image/png;base64,DRW";
        List<String> k = PictureRefs.keep(att, drw, 4);
        check(k.equals(Arrays.asList(att, drw)), "both go when the model takes 4 (got " + k + ")");
        k = PictureRefs.keep(att, drw, 2);
        check(k.equals(Arrays.asList(att, drw)), "both go when the model takes 2");
        k = PictureRefs.keep(att, drw, 1);
        check(k.equals(Arrays.asList(att)), "a one-picture model gets the attached picture first (got " + k + ")");
        k = PictureRefs.keep(null, drw, 1);
        check(k.equals(Arrays.asList(drw)), "the drawing alone goes to a one-picture model");
        k = PictureRefs.keep(att, drw, 0);
        check(k.isEmpty(), "a model that takes no pictures gets none");
        k = PictureRefs.keep(null, null, 4);
        check(k.isEmpty(), "nothing asked, nothing sent");
        check(PictureRefs.droppedWords(att, drw, 2) == null, "nothing dropped: no words");
        String w1 = PictureRefs.droppedWords(att, drw, 1);
        check(w1 != null && w1.contains("not the drawing"), "one dropped: says the drawing wasn't used (" + w1 + ")");
        String w0 = PictureRefs.droppedWords(null, drw, 0);
        check(w0 != null && w0.contains("words alone"), "none taken: says it works from words alone");

        // ── the revision decision ──
        String start = "Fox\n1234:17\nFox|2000x1500|La,b,|B|na=3";
        check(PictureRefs.decide(start, start) == Place.SAME, "unchanged drawing: SAME");
        check(PictureRefs.decide(start, "Fox\n1234:18\nFox|2000x1500|La,b,|B|na=3") == Place.CHANGED,
                "a stroke moved the counter: CHANGED");
        check(PictureRefs.decide(start, "Fox\n1234:17\nFox|2000x1500|La,b,c,|B|na=3") == Place.CHANGED,
                "a new layer: CHANGED");
        check(PictureRefs.decide(start, "Fox\n9999:0\nFox|2000x1500|La,b,|B|na=3") == Place.CHANGED,
                "the drawing was reopened (new canvas): CHANGED, never SAME");
        check(PictureRefs.decide(start, "Owl\n1234:17\nOwl|2000x1500|La,b,|B|na=3") == Place.OTHER_DRAWING,
                "another drawing open: OTHER_DRAWING");
        check(PictureRefs.decide(start, null) == Place.CLOSED, "JoyBrush closed: CLOSED");
        check(PictureRefs.decide(null, start) == Place.CLOSED, "job not started beside a drawing: CLOSED");
        check(PictureRefs.nameOf(start).equals("Fox"), "the name is the first line");

        // The words a changed drawing gets: the new strokes stay, the picture goes on its own layer.
        String changed = PictureRefs.cardWords(Place.CHANGED, "Fox");
        check(changed != null && changed.contains("new strokes stay") && changed.contains("own new layer")
                && changed.contains("replaces nothing"), "the card says the strokes stay and it goes on its own layer");
        String placedChanged = PictureRefs.placeWords(Place.CHANGED, "Fox");
        check(placedChanged.contains("new strokes stay") && placedChanged.contains("own new layer"), "the placed words say so too");
        check(PictureRefs.cardWords(Place.OTHER_DRAWING, "Fox") == null, "no drawing line for another drawing");
        check(PictureRefs.placeWords(Place.OTHER_DRAWING, "Fox").contains("“Fox”"), "another drawing: names the one it was made for");

        System.out.println("PictureRefsTest: " + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
