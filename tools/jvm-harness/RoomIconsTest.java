import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Avatar parity item 16 (lane D, 12-05): the pilot's line icons are on the phone as vector drawables, drawn the same and
 * coloured the same, and the room's chip can carry one. Reads the pilot's own tables (tools/avatarlab/al-app.js ICON,
 * tools/avatarlab/al-icons.js AL.PICS) and css (tools/avatarlab/index.html), so a new or changed pilot icon fails here
 * until tools/avatar_icons_to_drawables.mjs is re-run.
 */
public class RoomIconsTest {
    static int fails = 0;
    static final String RES = "app/src/main/res/";
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
    }

    static final Map<Character, Integer> COUNT = new HashMap<>();
    static {
        String k = "MLHVCSQTAZ";
        int[] n = {2, 2, 1, 1, 6, 4, 4, 2, 7, 0};
        for (int i = 0; i < k.length(); i++) COUNT.put(k.charAt(i), n[i]);
    }

    /** Strict: every command letter followed by exactly its numbers, separated, arc flags a lone 0 or 1; null if fine. */
    static String strictProblem(String d) {
        String[] tok = d.trim().split("\\s+");
        int i = 0;
        while (i < tok.length) {
            String t = tok[i];
            if (t.isEmpty() || !Character.isLetter(t.charAt(0))) return "token without a command: " + t;
            char c = Character.toUpperCase(t.charAt(0));
            Integer n = COUNT.get(c);
            if (n == null) return "unknown command " + t;
            List<String> args = new ArrayList<>();
            if (t.length() > 1) args.add(t.substring(1));
            i++;
            while (args.size() < n && i < tok.length && !Character.isLetter(tok[i].charAt(0))) args.add(tok[i++]);
            if (args.size() != n) return "command " + t + " has " + args.size() + " numbers, needs " + n;
            for (int k = 0; k < args.size(); k++) {
                String a = args.get(k);
                if (c == 'A' && (k == 3 || k == 4)) {
                    if (!a.equals("0") && !a.equals("1")) return "arc flag " + a;
                } else if (!a.matches("-?(\\d+\\.?\\d*|\\.\\d+)")) return "bad number " + a;
            }
        }
        return null;
    }

    public static void main(String[] x) throws Exception {
        // the pilot's tables: id -> which parts (d grey lines, f solid mark, a mark lines)
        Map<String, String> pilot = new LinkedHashMap<>();
        String app = read("tools/avatarlab/al-app.js");
        Matcher icon = Pattern.compile("var ICON = \\{([\\s\\S]*?)\\n  \\};").matcher(app);
        check(icon.find(), "pilot al-app.js has its ICON table");
        Matcher k = Pattern.compile("(?:^|[{,])\\s*([a-z]+): '").matcher(icon.group(1));
        while (k.find()) pilot.put(k.group(1), "d");
        String pics = read("tools/avatarlab/al-icons.js");
        Matcher p = Pattern.compile("'([a-z0-9-]+)': \\{([^}]*)\\}").matcher(pics.substring(pics.indexOf("AL.PICS")));
        while (p.find()) {
            String parts = "";
            for (String q : new String[]{"d", "f", "a"}) if (Pattern.compile("(?:^|[ ,])" + q + ": '").matcher(p.group(2)).find()) parts += q;
            pilot.put(p.group(1), parts);
        }
        check(pilot.size() > 90, "read " + pilot.size() + " pilot icons (ICON + AL.PICS)");
        pilot.put("lid-upper", "df");                                   // the room's lid chips (the pilot's drawn lids)
        pilot.put("lid-lower", "df");

        int good = 0;
        for (Map.Entry<String, String> e : pilot.entrySet()) {
            String file = RES + "drawable/av_ic_" + e.getKey().replace('-', '_') + ".xml";
            if (!Files.exists(Paths.get(file))) {
                check(false, "drawable for pilot icon " + e.getKey() + " (" + file + ")");
                continue;
            }
            String xml = read(file);
            List<String> paths = new ArrayList<>();
            Matcher pd = Pattern.compile("android:pathData=\"([^\"]*)\"").matcher(xml);
            while (pd.find()) paths.add(pd.group(1));
            String parts = e.getValue();
            boolean ok = paths.size() == parts.length();
            for (String d : paths) {
                String prob = strictProblem(d);
                if (prob != null) {
                    check(false, e.getKey() + " path parses strictly: " + prob);
                    ok = false;
                }
            }
            boolean marks = parts.contains("f") || parts.contains("a");
            if (marks != xml.contains("@color/av_ic_mark")) ok = false;
            if (parts.contains("d") && !xml.contains(marks ? "@color/av_ic_ink_two" : "@color/av_ic_ink\"")) ok = false;
            if (parts.contains("d") && !xml.contains("android:strokeWidth=\"1.8\"")) ok = false;
            if (!ok) check(false, e.getKey() + ": " + paths.size() + " paths for parts '" + parts + "', colours as the pilot");
            else good++;
        }
        check(good == pilot.size(), good + " of " + pilot.size() + " icons drawn as the pilot's");

        // colours: grey = the words' colour, marks live pink, both the ground when ON (the pilot's .on>svg.ic)
        for (String[] s : new String[][]{{"av_ic_ink", "s_label", null}, {"av_ic_ink_two", "s_label", "0.55"}, {"av_ic_mark", "s_live", null}}) {
            String f = RES + "color/" + s[0] + ".xml";
            boolean ok = Files.exists(Paths.get(f));
            if (ok) {
                String c = read(f);
                ok = c.contains("state_selected=\"true\" android:color=\"@color/s_ground\"") && c.contains("<item android:color=\"@color/" + s[1] + "\"")
                        && (s[2] == null ? !c.contains("alpha") : c.contains("android:alpha=\"" + s[2] + "\""));
            }
            check(ok, s[0] + ": " + s[1] + ", the ground when ON" + (s[2] != null ? " at " + s[2] : ""));
        }

        // the chip: the pilot's size and gap, and ON reaches the icon
        String css = read("tools/avatarlab/index.html");
        Matcher w = Pattern.compile("(?m)^\\.chip svg\\.ic\\{width:(\\d+)px").matcher(css);
        Matcher g = Pattern.compile("(?m)^\\.chip\\{[^}]*gap:(\\d+)px").matcher(css);
        String chip = read(UI + "RoomChip.java");
        Matcher pw = Pattern.compile("ICON_DP = (\\d+);").matcher(chip);
        Matcher pg = Pattern.compile("ICON_GAP_DP = (\\d+);").matcher(chip);
        check(w.find() && pw.find() && w.group(1).equals(pw.group(1)), "chip icon size = pilot .chip svg.ic width");
        check(g.find() && pg.find() && g.group(1).equals(pg.group(1)), "chip icon gap = pilot .chip gap");
        check(chip.contains("public static TextView icon(TextView chip"), "RoomChip.icon(chip, R.drawable.av_ic_...) exists");
        check(Pattern.compile("void paint\\(TextView t, boolean on\\) \\{\\s*t\\.setSelected\\(on\\);").matcher(chip).find(), "RoomChip.paint sets the selected state the icon colours follow");

        // the lid chips: drawn lids, not their white-shape art
        String map = read(UI + "MapHeader.java");
        check(map.contains("\"lidU\".equals(role) ? R.drawable.av_ic_lid_upper") && map.contains("\"lidL\".equals(role) ? R.drawable.av_ic_lid_lower"), "MapHeader: lid chips get the drawn lid icons");
        check(Pattern.compile("lid != 0 \\? RoomChip\\.icon\\(chip, lid\\)").matcher(map).find(), "MapHeader: a lid chip shows its icon instead of its art thumbnail");

        System.out.println(fails == 0 ? "RoomIconsTest: all passed" : "RoomIconsTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
