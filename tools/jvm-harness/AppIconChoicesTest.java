import java.nio.file.*;

/**
 * The launcher-icon pickers must not offer FadCam's upstream joke/brand icons (Pakistan flag, Noor, Bat,
 * Faded, 0xFF0000, FootballX, ClutchX, JF-17, FadSec Lab; since 12-09 also Minimal, FadCam's red-eyed mascot labelled "FadCam",
 * and Alternative, FadCam's detective-camera logo) (audit Table 1 row 24). The disguise icons that
 * are a real privacy feature stay. An icon already chosen stays shown so nobody is silently switched.
 */
public class AppIconChoicesTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    static String read(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
    public static void main(String[] a) throws Exception {
        String base = "app/src/main/java/com/fadcam/ui/";
        for (String f : new String[]{"AppIconGridBottomSheet.java", "ShortcutIconGridBottomSheet.java"}) {
            String src = read(base + f);
            check(f + " goes through AppIconChoices", src.contains("AppIconChoices."));
        }
        String frag = read(base + "AppearanceSettingsFragment.java");
        check("Appearance picker goes through AppIconChoices", frag.contains("AppIconChoices."));
        // Logic (loaded only when the class exists, so the source checks above run on old code too).
        Class<?> c;
        try { c = Class.forName("com.fadcam.ui.AppIconChoices"); } catch (ClassNotFoundException e) { check("AppIconChoices exists", false); System.exit(1); return; }
        java.lang.reflect.Method off = c.getMethod("isOffered", String.class, String.class);
        for (String k : new String[]{"pakistan", "noor", "bat", "faded", "redbinary", "football", "car", "jet", "fadseclab", "minimal", "alternative"})
            check(k + " not offered", !(Boolean) off.invoke(null, k, "default"));
        for (String k : new String[]{"default", "clock", "weather", "notes", "calculator", "black"})
            check(k + " offered", (Boolean) off.invoke(null, k, "default"));
        check("a retired icon already in use stays offered", (Boolean) off.invoke(null, "bat", "bat"));
        java.lang.reflect.Method idx = c.getMethod("offeredIndexes", String[].class, String.class);
        int[] kept = (int[]) idx.invoke(null, new String[]{"default", "bat", "clock", "jet"}, "default");
        check("offeredIndexes keeps only offered positions", java.util.Arrays.equals(kept, new int[]{0, 2}));
        kept = (int[]) idx.invoke(null, new String[]{"default", "bat", "clock", "jet"}, "jet");
        check("offeredIndexes keeps the one in use", java.util.Arrays.equals(kept, new int[]{0, 2, 3}));
        System.exit(fails == 0 ? 0 : 1);
    }
}
