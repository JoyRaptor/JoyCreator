import com.fadcam.ui.theme.ThemeChoices;
import com.fadcam.ui.theme.ThemeColors;
import com.fadcam.ui.theme.ThemeShelf;
import com.fadcam.ui.theme.ThemeSpec;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
        builtIns();
        packFiles();
        clashes();
        packWiring();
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
        // P094 moved the rows into ThemePickerItems; the picker builds them from there.
        File rows = new File("app/src/main/java/com/fadcam/ui/theme/ThemePickerItems.java");
        if (rows.isFile() && sheet.contains("ThemePickerItems.build")) sheet += read(rows.getPath());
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

    // ---------------------------------------------------------------- P094 theme packs

    /** "#FF112233" style colour value of {@code <color name="...">} in a res file. */
    static int resColour(String file, String name) throws IOException {
        Matcher m = Pattern.compile("<color name=\"" + name + "\">#([0-9A-Fa-f]{6,8})</color>").matcher(read(file));
        if (!m.find()) return 0;
        long v = Long.parseLong(m.group(1), 16);
        return (int) (m.group(1).length() == 6 ? (0xFF000000L | v) : v);
    }

    static void builtIns() throws IOException {
        check(ThemeColors.JOY.firstUnreadable() == null, "Joy Creator's own colours pass the same checks a pack must");
        check(ThemeColors.DARK.firstUnreadable() == null, "Faded Night's own colours pass the same checks a pack must");
        String tokens = "app/src/main/res/values/studio_tokens.xml";
        String[][] joy = {{ThemeColors.GROUND, "s_ground"}, {ThemeColors.SURFACE, "s_surface"}, {ThemeColors.PANEL, "s_panel"},
                {ThemeColors.INK, "s_ink"}, {ThemeColors.INK_DIM, "s_ink_faint"}, {ThemeColors.HEADING, "s_ink"},
                {ThemeColors.ACCENT, "s_go"}, {ThemeColors.ON_ACCENT, "s_on_go"}};
        for (String[] k : joy) {
            check(ThemeColors.JOY.get(k[0]) == resColour(tokens, k[1]), "Joy Creator " + k[0] + " = " + k[1] + " (no drift from the style)");
        }
        String am = "app/src/main/res/values/colors_amoled.xml";
        String[][] dark = {{ThemeColors.INK, "amoled_text_primary"}, {ThemeColors.INK_DIM, "amoled_text_secondary"},
                {ThemeColors.HEADING, "amoled_heading"}, {ThemeColors.PANEL, "amoled_surface"}, {ThemeColors.ACCENT, "amoled_button"}};
        for (String[] k : dark) {
            check(ThemeColors.DARK.get(k[0]) == resColour(am, k[1]), "Faded Night " + k[0] + " = " + k[1] + " (no drift from the style)");
        }
    }

    static String theme(String id, String... overrides) {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("ground", "#0E0A08"); c.put("surface", "#17110D"); c.put("panel", "#1E1612"); c.put("ink", "#F2E6DC");
        c.put("inkDim", "#A8968A"); c.put("heading", "#FFD9B8"); c.put("accent", "#FF8A3D"); c.put("onAccent", "#1A0E05");
        for (int i = 0; i + 1 < overrides.length; i += 2) {
            if (overrides[i + 1] == null) c.remove(overrides[i]); else c.put(overrides[i], overrides[i + 1]);
        }
        StringBuilder b = new StringBuilder("{\"format\":\"joy.theme/1\",\"id\":\"" + id + "\",\"name\":\"T " + id + "\",\"colors\":{");
        boolean first = true;
        for (Map.Entry<String, String> e : c.entrySet()) {
            if (!first) b.append(',');
            first = false;
            b.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
        }
        return b.append("}}").toString();
    }

    static ThemeSpec.Bad refusal(String text) {
        try {
            ThemeSpec.parse(text);
            return null;
        } catch (ThemeSpec.Bad b) {
            return b;
        }
    }

    static void refused(String text, ThemeSpec.Why why, String key, String on, String what) {
        ThemeSpec.Bad b = refusal(text);
        boolean ok = b != null && b.why == why && Objects.equals(b.key, key) && Objects.equals(b.on, on);
        check(ok, what + (b == null ? " (was accepted)" : " (got " + b.getMessage() + ")"));
    }

    static void packFiles() throws Exception {
        String dir = "tools/cloud/emulator/assets/theme_pack/";
        ThemeSpec ember = ThemeSpec.parse(read(dir + "themes/ember.theme.json"));
        check(ember.id.equals("ember") && ember.name.equals("Ember"), "the sample Ember theme reads");
        check(ember.colors.get(ThemeColors.ACCENT) == 0xFFFF8A3D, "its accent is #FF8A3D");
        ThemeSpec again = ThemeSpec.parse(ember.toJson());
        check(again.id.equals(ember.id) && again.colors.equals(ember.colors), "a kept theme reads back the same (start-up copy)");
        refused(read(dir + "themes/murky.theme.json"), ThemeSpec.Why.LOW_CONTRAST, "ink", "ground",
                "the sample Murky theme is refused: text on background too hard to read");

        check(refusal(theme("ok")) == null, "a complete, readable theme is accepted");
        for (String k : ThemeColors.KEYS) {
            refused(theme("t", k, null), ThemeSpec.Why.MISSING_COLOUR, k, null, "a theme without " + k + " is refused, naming it");
        }
        refused(theme("t", "panel", "red"), ThemeSpec.Why.BAD_COLOUR, "panel", null, "a colour word is refused (not #RRGGBB)");
        refused(theme("t", "accent", "#12345G"), ThemeSpec.Why.BAD_COLOUR, "accent", null, "a bad hex digit is refused");
        refused(theme("t", "ground", "#12345"), ThemeSpec.Why.BAD_COLOUR, "ground", null, "five hex digits are refused");
        refused(theme("t", "surface", "#80FFFFFF"), ThemeSpec.Why.SEE_THROUGH, "surface", null, "a see-through colour is refused");
        check(refusal(theme("t", "surface", "#FF17110D")) == null, "#AARRGGBB with full alpha is accepted");
        refused(theme("t", "ink", "#333333", "panel", "#000000"), ThemeSpec.Why.LOW_CONTRAST, "ink", "ground",
                "dark grey text on black is refused (too little contrast)");
        refused(theme("t", "heading", "#3A2A20"), ThemeSpec.Why.LOW_CONTRAST, "heading", "ground", "dim headings are refused");
        refused(theme("t", "onAccent", "#FF9A55"), ThemeSpec.Why.LOW_CONTRAST, "onAccent", "accent",
                "text on the accent that does not read is refused");
        refused(theme("t", "ground", "#F4F1EC", "surface", "#FFFFFF", "panel", "#FFFFFF"), ThemeSpec.Why.LOW_CONTRAST, "ink", "ground",
                "light text on a light page is refused");
        check(refusal(theme("light", "ground", "#F4F1EC", "surface", "#FFFFFF", "panel", "#FFFFFF", "ink", "#1C1A17",
                "inkDim", "#6B655C", "heading", "#3B2A1A", "accent", "#C2410C", "onAccent", "#FFFFFF")) == null,
                "a readable light theme is accepted");
        refused("this is not json", ThemeSpec.Why.UNREADABLE, null, null, "a file that is not JSON is refused as unreadable");
        refused("[1,2]", ThemeSpec.Why.UNREADABLE, null, null, "a JSON list is refused as unreadable");
        refused(theme("  "), ThemeSpec.Why.NO_ID, null, null, "a theme without an id is refused");
        String uk = theme("uk").replace("\"colors\"", "\"colours\"");
        check(refusal(uk) == null, "\"colours\" is read as well as \"colors\"");
        try {
            check(ThemeSpec.parse(theme("Warm Ember!")).id.equals("warm-ember"), "an id is kept as lower case and dashes");
        } catch (ThemeSpec.Bad b) {
            check(false, "an id with spaces reads");
        }
        check(ThemeChoices.migrate("pack:ember").equals("pack:ember"), "a chosen pack theme survives the start-up migration");
        check(!ThemeChoices.isPack("pack:") && ThemeChoices.isPack("pack:x"), "\"pack:\" alone is not a pack theme");
    }

    static void clashes() {
        List<ThemeShelf.Raw> raws = new ArrayList<>();
        raws.add(new ThemeShelf.Raw("Warm Pack", "Ember", theme("ember")));
        raws.add(new ThemeShelf.Raw("Night Pack", "Faded Night", theme("faded-night")));
        raws.add(new ThemeShelf.Raw("Copy Cat", "Joy", theme("joy-creator")));
        raws.add(new ThemeShelf.Raw("Second Pack", "Ember", theme("ember")));
        raws.add(new ThemeShelf.Raw("Second Pack", "Ember again", theme("ember")));
        raws.add(new ThemeShelf.Raw("Broken Pack", "Murky", theme("murky", "ink", "#222222")));
        ThemeShelf s = ThemeShelf.build(raws);
        List<String> ids = new ArrayList<>();
        for (ThemeShelf.Item i : s.themes) ids.add(i.spec.id);
        check(ids.equals(Arrays.asList("ember", "night-pack-faded-night", "copy-cat-joy-creator", "second-pack-ember",
                "second-pack-ember-2")), "built-ins win id clashes; the pack's is renamed <pack>-<id> (" + ids + ")");
        check(s.refused.size() == 1 && s.refused.get(0).label.equals("Murky")
                && s.refused.get(0).why.why == ThemeSpec.Why.LOW_CONTRAST, "a refused pack theme is listed apart with its reason");
        check(s.find("pack:ember") != null && s.find("pack:ember").pack.equals("Warm Pack"), "a chosen pack theme is found by its choice");
        check(s.find("pack:second-pack-ember-2") != null, "a renamed pack theme is found by its new id");
        check(s.find("pack:gone") == null && s.find("Joy Creator") == null, "a removed pack theme is not found (falls back)");
        check(ThemeShelf.build(new ArrayList<>()).themes.isEmpty(), "no packs: no pack themes");
    }

    static void packWiring() throws IOException {
        check(read("studiokit/src/main/java/com/fadcam/joyfolder/JoyPack.java").contains("\"theme\""), "JoyPack knows the theme socket");
        check(read("studiokit/src/main/java/com/fadcam/joyfolder/PackFolders.java").contains("case \"theme\":"), "PackFolders files the theme socket");
        check(read("studiokit/src/main/java/com/fadcam/joyfolder/PackManager.java").matches("(?s).*SOCKET_ORDER = \\{[^}]*\"theme\".*"),
                "PackManager lists the theme socket");
        check(read("tools/joypack/make_pack.py").contains("\"theme\""), "make_pack.py knows the theme socket");
        check(read("app/src/main/java/cc/joycreator/textlab/PackOpenActivity.java").contains("R.plurals.theme_pack_count"),
                "the install ask counts app themes");
        String manifest = read("tools/cloud/emulator/assets/theme_pack/joypack.json");
        check(manifest.contains("\"socket\": \"theme\"") && new File("tools/cloud/emulator/assets/theme_pack/themes/ember.theme.json").isFile(),
                "the sample pack lists its themes and they are there");
        String main = read("app/src/main/java/com/fadcam/MainActivity.java");
        int install = main.indexOf("ThemePackRuntime.installIfChosen(this)");
        int superCreate = main.indexOf("super.onCreate(savedInstanceState)");
        check(install > 0 && install < superCreate, "a pack theme's painter is installed before super.onCreate");
        check(main.contains("ThemePackRuntime.verify(this, this::recreate)"), "a removed pack's theme falls back (checked on resume)");
        String picker = read("app/src/main/java/com/fadcam/ui/theme/ThemePickerItems.java");
        check(picker.contains("withSwatch(ThemeSwatchDrawable.of(t.spec.colors))"), "pack themes get a preview swatch from their own colours");
        String strings = read("app/src/main/res/values/strings_themes.xml");
        for (String n : Arrays.asList("theme_refused_missing", "theme_refused_bad_colour", "theme_refused_see_through",
                "theme_refused_contrast", "theme_refused_unreadable", "theme_refused_no_id", "theme_pack_gone", "theme_pack_from")) {
            check(strings.contains("name=\"" + n + "\""), "plain words for " + n + " are in res/values");
        }
    }
}
