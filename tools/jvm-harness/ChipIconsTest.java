import java.lang.reflect.Method;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Avatar parity item 16 (lane D3, 12-06): every Set up chip that has an icon in the pilot has it on the phone, chosen by its words
 * as the pilot's AL.picFor (al-icons.js CHIP read from the pilot itself, so a pilot change shows here) and the icon: the pilot's
 * cards pass (Resting pose star, Flip elbow, Guess pins again wand, Try this drawing play, Copy this angle plus, Face pins pin);
 * every icon named exists as a drawable; the card applies them; the stage's pins are the pilot's ring with a dot.
 */
public class ChipIconsTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) {
        try {
            return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] x) throws Exception {
        Method f = null;
        try {
            f = Class.forName("cc.joycreator.avatar.ui.ChipIcons").getDeclaredMethod("forWords", String.class);
        } catch (Throwable t) {
            check(false, "ChipIcons.forWords: " + t);
        }
        String[][] want = {{"Resting pose", "star"}, {"Flip elbow", "flip_bend"}, {"Flip knee", "flip_bend"}, {"Guess pins again", "wand"},
                {"Try this drawing", "play"}, {"Copy this angle", "plus"}, {"Copy this arm", "plus"}, {"Move the whole arm", "move"},
                {"See it flipped", "flip"}, {"Ground and walking", "fwd"}, {"Face pins", "pin"}, {"Face pins (2)", "pin"},
                {"Add a hand, or a thing to hold", "plus"}, {"Invisible", "lids_cut"}, {"Drawn", "lids_drawn"}};
        for (String[] w : want) check(f != null && w[1].equals(f.invoke(null, w[0])), "\"" + w[0] + "\" carries the pilot's " + w[1]);
        check(f != null && f.invoke(null, "Rename") == null, "a chip with no icon in the pilot gets none (Rename)");
        // the pilot's own CHIP table, read from al-icons.js
        Matcher m = Pattern.compile("var CHIP = \\{(.*?)\\};", Pattern.DOTALL).matcher(read("tools/avatarlab/al-icons.js"));
        int n = 0, bad = 0;
        if (m.find()) {
            Matcher e = Pattern.compile("'([^']+)':\\s*'([^']+)'").matcher(m.group(1));
            while (e.find()) {
                n++;
                String words = e.group(1), name = e.group(2).replace('-', '_');
                if (words.startsWith("Neutral") || words.matches("Relaxed|Sleepy|Angry|Sad|Cheery|Wary")) continue;   // (moods: Perform's, lane C)
                Object got = f == null ? null : f.invoke(null, words);
                if (!name.equals(got)) {
                    bad++;
                    System.out.println("     pilot CHIP '" + words + "' = " + name + ", phone " + got);
                }
            }
        }
        check(n > 10 && bad == 0, "every pilot CHIP word gets the same icon (" + n + " read, " + bad + " differ)");
        String src = read("app/src/main/java/cc/joycreator/avatar/ui/ChipIcons.java");
        Matcher p = Pattern.compile("put\\(\"([a-z_]+)\"").matcher(src);
        Set<String> missing = new TreeSet<>();
        while (p.find()) if (!Files.exists(Paths.get("app/src/main/res/drawable/av_ic_" + p.group(1) + ".xml"))) missing.add(p.group(1));
        check(src.length() > 0 && missing.isEmpty(), "every icon named is a drawable " + missing);
        String parts = read("app/src/main/java/cc/joycreator/avatar/ui/PartsView.java");
        check(parts.contains("ChipIcons.applyTo(column)"), "the card puts the icons on its chips");
        String stage = read("app/src/main/java/cc/joycreator/avatar/ui/StageView.java");
        check(stage.contains("0xD903181C") && stage.contains("0xFF03181C"), "a pin is the pilot's ring with a dot (dark ring, colour, dark middle)");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAIL");
        System.exit(fails == 0 ? 0 : 1);
    }
}
