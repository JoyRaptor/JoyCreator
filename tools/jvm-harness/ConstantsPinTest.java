import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Saved settings, folders, file names and actions between apps are already on people's phones: no name in Constants may get another
 * value. New names may come. With "write" as the first word the record is made anew: only for a value proven unused.
 */
public class ConstantsPinTest {
    static final Path SOURCE = Paths.get("app/src/main/java/com/fadcam/Constants.java"), RECORD = Paths.get("tools/jvm-harness/fixtures/constants.txt");
    static final String QUOTED = "\"(?:\\\\.|[^\"\\\\])*\"";
    static final Pattern ONE = Pattern.compile("static\\s+final\\s+([^=;()]+?)\\s+(\\w+)\\s*=\\s*((?:" + QUOTED + "|[^;\"])*);");

    static Map<String, String> read(String java) {
        Matcher m = Pattern.compile(QUOTED + "|/\\*.*?\\*/|//[^\\n]*", Pattern.DOTALL).matcher(java);     // comments go, quoted words stay
        StringBuffer bare = new StringBuffer();
        while (m.find()) m.appendReplacement(bare, m.group().startsWith("\"") ? Matcher.quoteReplacement(m.group()) : " ");
        m.appendTail(bare);
        Map<String, String> out = new TreeMap<>();
        for (m = ONE.matcher(bare); m.find(); ) out.put(m.group(2), m.group(1) + " " + m.group(3).trim().replaceAll("\\s+", " "));
        return out;
    }

    public static void main(String[] a) throws Exception {
        Map<String, String> now = read(new String(Files.readAllBytes(SOURCE), StandardCharsets.UTF_8));
        if (a.length > 0 && a[0].equals("write")) {
            List<String> all = new ArrayList<>();
            for (Map.Entry<String, String> e : now.entrySet()) all.add(e.getKey() + " = " + e.getValue());
            Files.createDirectories(RECORD.getParent());
            Files.write(RECORD, (String.join("\n", all) + "\n").getBytes(StandardCharsets.UTF_8));
            System.out.println(all.size() + " written");
            return;
        }
        int bad = 0, n = 0;
        for (String l : Files.readAllLines(RECORD, StandardCharsets.UTF_8)) {
            int cut = l.indexOf(" = ");
            if (cut < 0) continue;
            n++;
            String name = l.substring(0, cut), was = l.substring(cut + 3), is = now.get(name);
            if (was.equals(is)) continue;
            System.out.println("FAIL " + name + " was " + was + ", is " + is);
            bad++;
        }
        System.out.println(n + " values held, " + bad + " changed");
        if (bad > 0 || n < 300) System.exit(1);
    }
}
