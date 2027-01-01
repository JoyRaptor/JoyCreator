import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The app stands on the home screen under its own icon and name only (FR1-appicons). The old ways in stay in the manifest, off and looking
 * like the app itself, until no phone has one on; the Play build has none of them. Nothing in the app turns a way in on or off: in the
 * Play build, where they are missing, Android would end the app for it.
 */
public class OneIconTest {
    static int fails = 0;

    static void check(String n, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + n);
        if (!ok) fails++;
    }

    static String read(Path p) throws Exception { return new String(Files.readAllBytes(p), StandardCharsets.UTF_8); }

    static List<Path> all(String dir, String end) throws Exception {
        try (Stream<Path> s = Files.walk(Paths.get(dir))) { return s.filter(p -> p.toString().endsWith(end)).collect(Collectors.toList()); }
    }

    public static void main(String[] a) throws Exception {
        String main = read(Paths.get("app/src/main/AndroidManifest.xml")), play = read(Paths.get("app/src/play/AndroidManifest.xml"));
        Matcher m = Pattern.compile("<activity-alias\\s[^>]*android:name=\"(\\.MainActivity\\.\\w+)\"[^>]*>").matcher(main);
        int n = 0;
        while (m.find()) {
            n++;
            String way = m.group(1), tag = m.group();
            check(way + " is off, with our picture and name", tag.contains("android:enabled=\"false\"") && tag.contains("android:icon=\"@mipmap/ic_launcher\"")
                    && tag.contains("android:roundIcon=\"@mipmap/ic_launcher_round\"") && tag.contains("android:label=\"@string/app_name\""));
            check(way + " is not in the Play build", Pattern.compile("android:name=\"" + Pattern.quote(way) + "\"\\s+tools:node=\"remove\"").matcher(play).find());
        }
        check("all 15 old ways in are there: " + n, n == 15);
        for (String dir : new String[]{"app/src/main/java", "studiokit/src/main/java"}) {
            for (Path p : all(dir, ".java")) if (read(p).contains("setComponentEnabledSetting")) check(p + " turns a way in on or off", false);
        }
        Pattern disguise = Pattern.compile("ic_launcher_(2|bat|black|calculator|car|clock|faded|football|jet|minimal|noor|notes|pakistan|redbinary|weather)\\b");
        try (Stream<Path> s = Files.walk(Paths.get("app/src/main/res"))) {
            List<String> left = s.map(p -> p.getFileName().toString()).filter(f -> disguise.matcher(f.replaceAll("_(round|foreground|background|monochrome)?\\.\\w+$|\\.\\w+$", "")).find())
                    .collect(Collectors.toList());
            check("no picture of another icon is left: " + left, left.isEmpty());
        }
        System.exit(fails == 0 ? 0 : 1);
    }
}
