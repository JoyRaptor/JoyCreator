import com.fadcam.ui.theme.ThemeChoices;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * P101 fewer themes, on a plain JVM: the picker keeps Joy Creator plus one dark alternative, and every one of the
 * nine old themes a person may have saved lands on a kept theme (a removed one on its nearest), once, with nothing
 * left unmapped.
 *
 * Run: bash tools/jvm-harness/run-themes.sh
 */
public class ThemesTest {

    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) { pass++; System.out.println("ok   " + what); }
        else { fail++; System.out.println("FAIL " + what); }
    }

    static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    /** The nine themes the picker offered before P101 (AppearanceSettingsFragment, 12-09). */
    static final List<String> OLD_NINE = Arrays.asList("Joy Creator", "Crimson Bloom", "Midnight Dusk", "Faded Night",
            "Premium Gold", "Silent Forest", "Shadow Alloy", "Pookie Pink", "Snow Veil");

    public static void main(String[] a) throws Exception {
        migration();
        sources();
        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static void migration() {
        check(ThemeChoices.KEPT.equals(Arrays.asList("Joy Creator", "Faded Night")),
                "two themes kept: Joy Creator (default) then Faded Night");
        for (String old : OLD_NINE) {
            String to = ThemeChoices.migrate(old);
            check(ThemeChoices.KEPT.contains(to), "old theme " + old + " lands on a kept theme (" + to + ")");
            check(ThemeChoices.migrate(to).equals(to), "moving " + old + " happens once (a kept theme stays put)");
            boolean kept = ThemeChoices.KEPT.contains(old);
            check(ThemeChoices.wasRemoved(old) == !kept, old + (kept ? " is not reported as retired" : " is reported as retired"));
        }
        check(ThemeChoices.removedNames().size() == 7, "exactly seven themes were cut");
        for (String r : ThemeChoices.removedNames()) check(OLD_NINE.contains(r), "cut theme " + r + " was one of the nine");
        // Nearest kept theme, not merely "a" kept theme.
        check(ThemeChoices.migrate("Joy Creator").equals("Joy Creator"), "Joy Creator stays Joy Creator");
        check(ThemeChoices.migrate("Faded Night").equals("Faded Night"), "Faded Night stays Faded Night");
        check(ThemeChoices.migrate("Midnight Dusk").equals("Faded Night"), "Midnight Dusk (plain grey dark) moves to Faded Night");
        check(ThemeChoices.migrate("Shadow Alloy").equals("Faded Night"), "Shadow Alloy (steel grey) moves to Faded Night");
        for (String c : Arrays.asList("Crimson Bloom", "Premium Gold", "Silent Forest", "Pookie Pink")) {
            check(ThemeChoices.migrate(c).equals("Joy Creator"), c + " (a colour accent) moves to Joy Creator");
        }
        check(ThemeChoices.migrate("Snow Veil").equals("Joy Creator"), "Snow Veil (light, none kept) moves to the default");
        // Old spellings and junk.
        for (String s : Arrays.asList("AMOLED", "Amoled", "amoled")) {
            check(ThemeChoices.migrate(s).equals("Faded Night") && !ThemeChoices.wasRemoved(s),
                    "old spelling " + s + " is Faded Night, quietly");
        }
        check(ThemeChoices.migrate(null).equals("Joy Creator"), "nothing saved: the default");
        check(ThemeChoices.migrate("").equals("Joy Creator"), "empty: the default");
        check(ThemeChoices.migrate("Neon Banana").equals("Joy Creator") && !ThemeChoices.wasRemoved("Neon Banana"),
                "an unknown name: the default, no retired notice");
    }

    static void sources() throws IOException {
        String picker = read("app/src/main/java/com/fadcam/ui/AppearanceSettingsFragment.java");
        int start = picker.indexOf("private void showThemePicker");
        int end = picker.indexOf("// -------------- Refactor End: theme row");
        String sheet = start >= 0 && end > start ? picker.substring(start, end) : "";
        check(!sheet.isEmpty(), "the theme picker is where it was");
        for (String r : ThemeChoices.removedNames()) {
            check(!sheet.contains("\"" + r + "\""), "the picker no longer offers " + r);
        }
        check(sheet.contains("ThemeChoices.JOY") && sheet.contains("ThemeChoices.DARK"), "the picker offers the two kept themes");
        String main = read("app/src/main/java/com/fadcam/MainActivity.java");
        int at = main.indexOf("private void applyTheme() {");
        String apply = at >= 0 ? main.substring(at, Math.min(main.length(), at + 4000)) : "";
        check(apply.contains("ThemeChoices.migrate(themeName)"), "the start-up theme runs the migration");
        check(apply.contains(".putString(Constants.PREF_APP_THEME, kept)"), "the migration is saved (it happens once)");
        check(apply.contains("noticeRetiredTheme"), "a retired theme is said out loud, not changed silently");
        check(read("app/src/main/res/values/strings_themes.xml").contains("name=\"theme_retired_notice\""),
                "the notice's words are in res/values");
    }
}
