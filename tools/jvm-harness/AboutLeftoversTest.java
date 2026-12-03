import com.fadcam.ui.AboutContent;
import java.nio.file.*;

/** About must not show FadCam's author email, its "featured by" claims or its website (audit Table 4 row 24). Plain Java. */
public class AboutLeftoversTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    public static void main(String[] a) throws Exception {
        String strings = new String(Files.readAllBytes(Paths.get("app/src/main/res/values/strings.xml")), "UTF-8");
        String frag = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/AboutFragment.java")), "UTF-8");
        check("no upstream author email in About code", !frag.contains("fadedhood"));
        check("no upstream website in the licence line", !strings.contains("fadcam.faded.dev"));
        check("no 'featured in' claims about the upstream app", !strings.contains("HowToMen") && !strings.contains("Xtream Droid"));
        check("licence line still says GPL-3.0", strings.contains("Licensed under GPL-3.0"));
        check("no owner email yet: Contact stays hidden", !AboutContent.hasContact());
        check("a real address shows Contact and builds a mailto", AboutContent.hasContact("hello@example.org")
                && "mailto:hello@example.org".equals(AboutContent.mailto("hello@example.org")));
        check("blank or malformed address hides Contact", !AboutContent.hasContact("  ") && !AboutContent.hasContact(null) && !AboutContent.hasContact("nope"));
        System.exit(fails == 0 ? 0 : 1);
    }
}
