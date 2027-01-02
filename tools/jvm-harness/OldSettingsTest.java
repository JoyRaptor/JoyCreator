import android.content.Context;
import android.content.SharedPreferences;

import cc.joycreator.settings.SettingsFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * An old settings file that names an icon the app no longer has, used in the Play build, which never had the old ways in
 * (FR1-appicons). The app's own SettingsFile runs here on a phone that, like Android, refuses to turn on a way in that is missing.
 */
public class OldSettingsTest {
    static final String TEXT = "watermark_custom_text";
    static int fails = 0, passed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++;
        else {
            System.out.println("FAIL " + n);
            fails++;
        }
    }

    static String typed(String icon) {
        return "{\"pref_completed_onboarding\":{\"t\":\"bool\",\"v\":true},\"app_icon\":{\"t\":\"string\",\"v\":\"" + icon + "\"},\"" + TEXT + "\":{\"t\":\"string\",\"v\":\"TEST\"}}";
    }

    static String bare(String icon) {
        return "{\"pref_completed_onboarding\":true,\"app_icon\":\"" + icon + "\",\"" + TEXT + "\":\"TEST\"}";
    }

    static String sets(String icon) {
        return "{\"joy_creator_settings\":1,\"made\":1,\"sets\":{\"" + com.fadcam.Constants.PREFS_NAME + "\":{\"app_icon\":{\"t\":\"string\",\"v\":\"" + icon + "\"},\"" + TEXT
                + "\":{\"t\":\"string\",\"v\":\"TEST\"}}}}";
    }

    static SettingsFile read(Context c, String s) throws Exception {
        return SettingsFile.read(c, new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    }

    public static void main(String[] a) throws Exception {
        String play = new String(Files.readAllBytes(Paths.get("app/src/play/AndroidManifest.xml")), StandardCharsets.UTF_8);
        check("the Play build takes the Notes way in out", play.matches("(?s).*activity-alias android:name=\"\\.MainActivity\\.NotesIcon\"\\s+tools:node=\"remove\".*"));
        for (String icon : new String[]{"notes", "calculator", "clock", "weather", "black", "minimal", "alternative", "faded", "pakistan", "noor", "bat",
                "redbinary", "football", "car", "jet", "fadseclab", "default", "never_was"}) {
            for (String file : new String[]{typed(icon), bare(icon), sets(icon)}) {
                String at = icon + " in " + file.substring(0, 24) + ": ";
                File dir = Files.createTempDirectory("oldsettings").toFile();
                Context c = new Context(dir);
                SharedPreferences p = c.getSharedPreferences(com.fadcam.Constants.PREFS_NAME, 0);
                SettingsFile f = read(c, file);
                check(at + "it is a settings file", f != null);
                if (f == null) continue;
                check(at + "one change is offered, not the icon: " + f.changes(c), f.changes(c).values().stream().mapToInt(i -> i).sum() == 1);
                try {
                    f.use(c);
                    check(at + "the rest is taken", "TEST".equals(p.all.get(TEXT)));
                    check(at + "the icon is not", !p.all.containsKey("app_icon"));
                    check(at + "nothing is left to change", f.changes(c).isEmpty());
                    p.edit().putString("app_icon", icon).commit();          // a phone that had it chosen
                    check(at + "a new file does not name it", !new String(SettingsFile.now(c).bytes(), StandardCharsets.UTF_8).contains("app_icon"));
                    SettingsFile back = SettingsFile.before(c);
                    check(at + "the way back is there", back != null);
                    new File(dir, "settings-before.json").delete();       // Windows does not rename over a file that is there; Android does
                    if (back != null) back.use(c);
                    check(at + "and it works", !p.all.containsKey(TEXT));
                } catch (RuntimeException e) {
                    check(at + "the app ends: " + e, false);
                }
                for (File x : dir.listFiles()) x.delete();
                dir.delete();
            }
        }
        System.out.println(passed + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
