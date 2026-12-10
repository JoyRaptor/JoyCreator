import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioMode;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * P100 light mode. Dark must not move a pixel: the palette before any choice, and after dark is chosen (also after a round trip
 * through light), equals the dark palette as it was written before light mode (studio_dark_palette.txt). The light palette reads
 * on both whites: text 4.5:1, quiet text 3:1 (the ThemeColors pairs), deeper state text 4.5:1, cards a step greyer than the ground
 * (D1). Room colours and state fills never change. The three-way switch resolves as the owner described it.
 */
public class StudioPaletteTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    static int get(String name) throws Exception {
        Field f = Studio.class.getField(name);
        return f.getInt(null);
    }

    static double lum(int c) {
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            double x = ((c >> (16 - 8 * i)) & 0xFF) / 255.0;
            v[i] = x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    static double contrast(int a, int b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    static Map<String, Integer> snapshot() throws Exception {
        Map<String, Integer> m = new LinkedHashMap<>();
        List<String> lines = Files.readAllLines(Paths.get("tools/jvm-harness/studio_dark_palette.txt"), StandardCharsets.UTF_8);
        for (String l : lines) {
            if (l.startsWith("#") || l.trim().isEmpty()) continue;
            String[] p = l.trim().split("\\s+");
            m.put(p[0], (int) Long.parseLong(p[1].substring(2), 16));
        }
        return m;
    }

    static void darkIsUntouched(Map<String, Integer> dark, String when) throws Exception {
        for (Map.Entry<String, Integer> e : dark.entrySet()) {
            check(get(e.getKey()) == e.getValue(), when + ": " + e.getKey() + " is " + Integer.toHexString(get(e.getKey()))
                    + ", dark was " + Integer.toHexString(e.getValue()));
        }
        check(get("ARMED_TEXT") == Studio.ARMED && get("LIVE_TEXT") == Studio.LIVE && get("CAREFUL_TEXT") == Studio.CAREFUL
                && get("DANGER_TEXT") == Studio.DANGER, when + ": state text is the bright colour itself in dark");
        check(!Studio.isLight(), when + ": not light");
    }

    static void reads(String fg, String bg, double min, String ground) throws Exception {
        double r = contrast(get(fg), get(bg));
        check(r >= min, ground + ": " + fg + " on " + bg + " is " + String.format("%.2f", r) + ":1, needs " + min);
    }

    static void lightReads(String ground) throws Exception {
        String[][] text = {{"INK", "GROUND"}, {"INK", "PANEL"}, {"INK", "RAISED"}, {"INK", "SUNK"}, {"INK_DIM", "GROUND"},
                {"INK_DIM", "PANEL"}, {"LABEL", "RAISED"}, {"DRAWER_INK", "SURFACE"}, {"DRAWER_DIM", "SURFACE"},
                {"DRAWER_LABEL", "SURFACE"}, {"ARMED_TEXT", "GROUND"}, {"ARMED_TEXT", "PANEL"}, {"LIVE_TEXT", "GROUND"},
                {"LIVE_TEXT", "PANEL"}, {"CAREFUL_TEXT", "GROUND"}, {"CAREFUL_TEXT", "PANEL"}, {"DANGER_TEXT", "GROUND"},
                {"DANGER_TEXT", "PANEL"}};
        for (String[] p : text) reads(p[0], p[1], 4.5, ground);
        String[][] quiet = {{"INK_FAINT", "GROUND"}, {"INK_FAINT", "PANEL"}};
        for (String[] p : quiet) reads(p[0], p[1], 3.0, ground);
        // D1: each step down the ladder is greyer than the one before it, never the same.
        String[] ladder = {"GROUND", "SURFACE", "PANEL", "SUNK", "RAISED", "PRESSED"};
        for (int i = 1; i < ladder.length; i++) {
            check(lum(get(ladder[i])) < lum(get(ladder[i - 1])), ground + ": " + ladder[i] + " is a step greyer than " + ladder[i - 1]);
        }
        check(contrast(get("LINE"), get("PANEL")) >= 1.1, ground + ": a hairline shows on a panel");
        check(lum(get("INK")) < lum(get("INK_DIM")) && lum(get("INK_DIM")) < lum(get("INK_FAINT"))
                && lum(get("INK_FAINT")) < lum(get("INK_OFF")), ground + ": the ink ramp fades in order");
        check(Studio.isLight(), ground + ": light");
    }

    public static void main(String[] a) throws Exception {
        Map<String, Integer> dark = snapshot();
        check(dark.size() == 20, "the dark snapshot holds the 20 mode colours (" + dark.size() + ")");
        int armed = Studio.ARMED, live = Studio.LIVE, room = Studio.ROOM_STUDIO, viz = Studio.ROOM_VIZ;

        darkIsUntouched(dark, "before any choice");
        Studio.use(false, false);
        darkIsUntouched(dark, "dark chosen");
        Studio.use(false, true);
        darkIsUntouched(dark, "dark chosen with the warm white set (warm only changes light)");
        check(!Studio.isWarm(), "dark is never warm");

        Studio.use(true, false);
        check(get("GROUND") == 0xFFFFFFFF, "paper white is #FFFFFF (C1)");
        lightReads("paper white");
        Studio.use(true, true);
        check(get("GROUND") == 0xFFF7F6F2, "warm off-white is #F7F6F2 (C2)");
        check(Studio.isWarm(), "warm reports warm");
        lightReads("warm off-white");
        check(Studio.ARMED == armed && Studio.LIVE == live && Studio.ROOM_STUDIO == room && Studio.ROOM_VIZ == viz,
                "state fills and room colours never change (E3, G1)");

        Studio.use(false, false);
        darkIsUntouched(dark, "back to dark after light");

        // The switch.
        check(StudioMode.mode(null).equals(StudioMode.DARK) && StudioMode.mode("").equals(StudioMode.DARK)
                && StudioMode.mode("Light").equals(StudioMode.DARK), "missing or unknown is dark (dark is the default)");
        check(!StudioMode.light(StudioMode.DARK, false) && !StudioMode.light(StudioMode.DARK, true), "moon: dark whatever the phone says");
        check(StudioMode.light(StudioMode.LIGHT, true) && StudioMode.light(StudioMode.LIGHT, false), "sun: light whatever the phone says");
        check(StudioMode.light(StudioMode.PHONE, false) && !StudioMode.light(StudioMode.PHONE, true), "phone: follows the phone");
        check(!StudioMode.warm(null) && !StudioMode.warm(StudioMode.PAPER) && StudioMode.warm(StudioMode.WARM), "paper white unless warm is chosen");
        StudioMode.apply(StudioMode.PHONE, StudioMode.WARM, false);
        check(Studio.isLight() && get("GROUND") == 0xFFF7F6F2, "apply: phone in its light setting with warm gives warm light");
        StudioMode.apply(StudioMode.PHONE, StudioMode.WARM, true);
        darkIsUntouched(dark, "apply: phone in its dark setting gives dark");

        System.out.println(fail == 0 ? "StudioPaletteTest: all " + pass + " passed" : "StudioPaletteTest: " + fail + " FAILED of " + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }
}
