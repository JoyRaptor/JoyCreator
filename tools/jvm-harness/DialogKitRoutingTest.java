import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * UI-DIALOGS steps 3 and 7, read from the source: every slide-up sheet wears the kit's card, TextLab's dialogs are kit
 * pop-ups, and the JoyBrush bridge is installed with kinds the kit knows.
 *
 * <ol>
 *   <li>No sheet paints its container with the old gradient: {@code bottomSheet.setBackgroundResource(...)} is gone,
 *       each calls {@code KitSheet.skin}.</li>
 *   <li>Studio's sheets ({@code SheetKit.sheetBackground}) return the kit's wall.</li>
 *   <li>The app installs the sheet watcher and the JoyBrush bridge at start-up.</li>
 *   <li>Every JoyBrush kind ({@code JbAsk.Kind}, {@code JbNoteKind}) names a kit kind ({@code DialogKind},
 *       {@code JoyBanner.Kind}): the app maps them by name.</li>
 *   <li>TextLab's {@code TlSheet} builds no stock {@code Dialog}.</li>
 *   <li>The typing sheets put Joybot on their edge ({@code KitSheet.perch}).</li>
 *   <li>Every sheet rises above the keyboard: the start-up hook resizes the sheet's window for the keyboard
 *       ({@code KitSheet.liftAboveKeyboard}). Note 9, 12-05: the name sheet kept its window's "pan" and the keyboard
 *       covered its field and its OK.</li>
 * </ol>
 * Run: bash tools/jvm-harness/run-dialogkit.sh  (argument: the repository root, default ".")
 */
public class DialogKitRoutingTest {

    static int fails = 0, checks = 0;
    static Path root;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
    }

    static String read(String rel) {
        try {
            return new String(Files.readAllBytes(root.resolve(rel)), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    static Set<String> enumNames(String src, String enumHead) {
        Set<String> out = new LinkedHashSet<>();
        int at = src.indexOf(enumHead);
        if (at < 0) return out;
        int open = src.indexOf('{', at), end = src.indexOf(';', open);
        int close = src.indexOf('}', open);
        if (end < 0 || (close >= 0 && close < end)) end = close;
        Matcher m = Pattern.compile("(?m)(?:^\\s*|[,{]\\s*)([A-Z][A-Z_]+)\\b").matcher(src.substring(open + 1, end));
        while (m.find()) out.add(m.group(1));
        return out;
    }

    public static void main(String[] args) throws IOException {
        root = Paths.get(args.length > 0 ? args[0] : ".");

        // 1. No sheet container keeps the old gradient.
        List<String> painted = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root.resolve("app/src/main/java"))) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> {
                String s;
                try { s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8); } catch (IOException e) { return; }
                if (s.contains("bottomSheet.setBackgroundResource(")) painted.add(root.relativize(p).toString());
                if (s.contains("R.drawable.picker_bottom_sheet_gradient_bg_dynamic")) painted.add(root.relativize(p) + " (gradient)");
            });
        }
        check(painted.isEmpty(), "sheets still paint their own container: " + painted);

        // 2. Studio's sheets wear the wall.
        String sheetKit = read("app/src/main/java/com/fadcam/ui/faditor/SheetKit.java");
        Matcher bg = Pattern.compile("Drawable sheetBackground\\(@NonNull Context c\\) \\{\\s*return com\\.fadcam\\.ui\\.dialogkit\\.KitSheet\\.wall\\(c\\);").matcher(sheetKit);
        check(bg.find(), "SheetKit.sheetBackground returns the kit's wall");

        // 3. Installed at start-up.
        String app = read("app/src/main/java/com/fadcam/FadCamApplication.java");
        check(app.contains("KitSheet.install(this)"), "FadCamApplication installs KitSheet");
        check(app.contains("JoyBrushPopups.install()"), "FadCamApplication installs the JoyBrush bridge");

        // 4. JoyBrush's kinds are the kit's kinds.
        Set<String> dialogKinds = enumNames(read("app/src/main/java/com/fadcam/ui/dialogkit/DialogKind.java"), "public enum DialogKind");
        Set<String> bannerKinds = enumNames(read("app/src/main/java/com/fadcam/ui/dialogkit/JoyBanner.java"), "public enum Kind");
        Set<String> askKinds = enumNames(read("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/chrome/JbPopups.kt"), "enum class Kind");
        Set<String> noteKinds = enumNames(read("joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/chrome/JbNoteKind.kt"), "enum class JbNoteKind");
        check(dialogKinds.size() > 20 && bannerKinds.size() >= 5, "kit kinds read (" + dialogKinds.size() + ", " + bannerKinds.size() + ")");
        check(!askKinds.isEmpty() && !noteKinds.isEmpty(), "JoyBrush kinds read (" + askKinds + ", " + noteKinds + ")");
        for (String k : askKinds) check(dialogKinds.contains(k), "JbAsk.Kind." + k + " is a DialogKind");
        for (String k : noteKinds) check(bannerKinds.contains(k), "JbNoteKind." + k + " is a JoyBanner.Kind");

        // 5. TextLab's dialogs are kit pop-ups.
        String tl = read("app/src/main/java/cc/joycreator/textlab/TlSheet.java");
        check(!tl.isEmpty() && !tl.contains("new Dialog(") && tl.contains("StudioDialog."), "TlSheet draws through the kit");

        // 6. Typing sheets carry Joybot on their edge. (The old text sheet is gone since 12-25: only the dialog bench still opened
        // it. Names are typed in InputActionBottomSheetFragment, numbers in the number sheet, and both are asked here.)
        for (String f : new String[] {"app/src/main/java/com/fadcam/ui/picker/NumberInputBottomSheetFragment.java",
                "app/src/main/java/com/fadcam/ui/InputActionBottomSheetFragment.java"}) {
            check(read(f).contains("KitSheet.perch("), f.substring(f.lastIndexOf('/') + 1) + " perches Joybot");
        }

        // 7. Every sheet rises above the keyboard (Note 9, 12-05: the name sheet's OK sat under it).
        String kitSheet = read("app/src/main/java/com/fadcam/ui/dialogkit/KitSheet.java");
        int hook = kitSheet.indexOf("onFragmentStarted(");
        check(hook >= 0 && kitSheet.indexOf("liftAboveKeyboard(", hook) > hook, "the start-up hook lifts every sheet above the keyboard");
        Matcher lift = Pattern.compile("static void liftAboveKeyboard\\([^)]*\\)\\s*\\{(.*?)\\n    \\}", Pattern.DOTALL).matcher(kitSheet);
        String liftBody = lift.find() ? lift.group(1) : "";
        check(liftBody.contains("SOFT_INPUT_ADJUST_RESIZE") && liftBody.contains("SOFT_INPUT_MASK_ADJUST"),
                "liftAboveKeyboard resizes the window for the keyboard and keeps its keyboard-state bits");
        // Resize alone did nothing on the Note 9: Android 10 leaves the keyboard out of a full-screen window's insets
        // (window dump, 12-07), so the lift measures the visible area (KeyboardCover), for sheets and pop-ups alike.
        check(liftBody.contains("KeyboardCover.watch("), "liftAboveKeyboard raises the sheet by what the keyboard hides");
        check(read("app/src/main/java/com/fadcam/ui/dialogkit/KeyboardCover.java").contains("getWindowVisibleDisplayFrame("),
                "the keyboard is measured from the visible area, not from insets");
        String cover = read("app/src/main/java/com/fadcam/ui/dialogkit/KeyboardCover.java");
        check(cover.contains("DialogGeometry.coveredPx(") && cover.contains("addOnPreDrawListener("),
                "a panned window is measured as if at rest, and again when it moves");
        check(!read("app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java").contains(".setCustomTitle("),
                "the AI settings pop-up stays a kit pop-up, so it rises above the keyboard");
        check(read("app/src/main/java/com/fadcam/ui/dialogkit/DialogStage.java").contains("KeyboardCover.watch("),
                "a pop-up's card and Joybot stay above the keyboard");

        // 8a. A view set on the dialog after create() reaches the kit's card (STU-1d 12-11: "Follow what?" opened empty).
        Matcher sv = Pattern.compile("public void setView\\(View view\\)\\s*\\{([^}]*)\\}").matcher(read("app/src/main/java/com/fadcam/ui/dialogkit/JoyDialog.java"));
        check(sv.find() && sv.group(1).contains("spec.view = view"), "JoyDialog.setView after create() puts the view in the kit's card");

        // 8. The banner (owner, 12-05, a Studio shot: "Joybot is clipped", and it sat in an odd place). Joybot rises
        // out of the banner's row, so the row must not clip to its padding (clipChildren(false) alone still clips at
        // the padding: Note 9 layout bounds put the cut 8 dp below the row's top). And it sits where a toast sits:
        // bottom centre, not pinned to the right edge.
        String banner = read("app/src/main/java/com/fadcam/ui/dialogkit/JoyBanner.java");
        check(banner.contains("row.setClipToPadding(false)"), "the banner's row lets Joybot rise out of it (no clip at its padding)");
        check(banner.contains("Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL") && !banner.contains("Gravity.BOTTOM | Gravity.END"),
                "the banner sits bottom centre, where a toast sits");

        // 9. Typing in a kit pop-up (Note 9, 12-07: the cursor sat in "Name this mark" and no keyboard came). The card
        // replaces AlertDialog's own layout, so AlertDialog never sees the text box, marks the window "no keyboard"
        // (FLAG_ALT_FOCUSABLE_IM) and the card has to take that mark off again after super.onCreate.
        String joy = read("app/src/main/java/com/fadcam/ui/dialogkit/JoyDialog.java");
        int sup = joy.indexOf("super.onCreate(saved)");
        check(sup >= 0 && joy.indexOf("clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)", sup) > sup,
                "a kit pop-up lets the keyboard open (the \"no keyboard\" window flag is cleared)");
        // The transcript version menu renames in its title: a stock pop-up with no custom view, so the same flag.
        String studio = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        int menu = studio.indexOf("private void showTranscriptVersionMenu(");
        check(menu >= 0 && studio.indexOf("FLAG_ALT_FOCUSABLE_IM", menu) > menu
                        && studio.indexOf("FLAG_ALT_FOCUSABLE_IM", menu) < studio.indexOf("private ", menu + 30),
                "the transcript rename box in the version menu can open the keyboard");
        // 10. Slide-up sheets that are not fragments miss the start-up hook, so they ask for the lift themselves.
        int inst = sheetKit.indexOf("static void install(");
        check(inst >= 0 && sheetKit.substring(inst, Math.min(sheetKit.length(), inst + 700)).contains("KitSheet.liftAboveKeyboard("),
                "every SheetKit sheet (VisLab's name boxes, the Library) lifts above the keyboard");
        check(read("app/src/main/java/com/fadcam/ui/NotificationSettingsFragment.java").contains("KitSheet.liftAboveKeyboard("),
                "the custom notification sheet lifts above the keyboard");

        // Positive control: the enum reader finds a missing name (a test that cannot fail proves nothing).
        Set<String> fake = enumNames("public enum DialogKind { YES_NO (\"talk\"), DELETE (\"x\"); }", "public enum DialogKind");
        check(fake.contains("YES_NO") && fake.contains("DELETE") && !fake.contains("WARN"), "enum reader control");

        System.out.println((fails == 0 ? "PASS" : "FAIL") + "  dialog kit routing: " + (checks - fails) + "/" + checks);
        if (fails > 0) System.exit(1);
    }
}
