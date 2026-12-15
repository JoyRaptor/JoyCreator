import com.fadcam.ui.faditor.timeline.TapeLabel;

/** STU-8s: a tape shows the object's own name (cut with an ellipsis to fit) and keeps its kind label otherwise. */
public class TapeLabelTest {
    static int passed = 0, total = 0;

    static void eq(String name, String want, String got) {
        total++;
        boolean ok = want.equals(got);
        if (ok) passed++;
        System.out.println((ok ? "ok   " : "FAIL ") + name + " want [" + want + "] got [" + got + "]");
    }

    /** The old outcome: the name was ignored and the kind's label drawn. */
    static String oldShow(String own, String def, int max) { return def == null ? "" : def; }

    public static void main(String[] a) {
        eq("short name shown", "Cat 2", TapeLabel.show("Cat 2", "IMG", 20));
        eq("name is trimmed", "Cat 2", TapeLabel.show("  Cat 2  ", "IMG", 20));
        eq("null name keeps the kind label", "IMG", TapeLabel.show(null, "IMG", 20));
        eq("empty name keeps the kind label", "IMG", TapeLabel.show("", "IMG", 20));
        eq("blank name keeps the kind label", "IMG", TapeLabel.show("   ", "IMG", 20));
        eq("tab and newline only keeps the kind label", "VIZ", TapeLabel.show("\t\n", "VIZ", 20));
        eq("null name and null label is empty", "", TapeLabel.show(null, null, 20));
        eq("no name, zero room: kind label as before", "IMG", TapeLabel.show(null, "IMG", 0));
        eq("very long name is cut with an ellipsis", "The very long n…",
                TapeLabel.show("The very long name of a picture that goes on", "IMG", 16));
        eq("exactly fitting is whole", "12345", TapeLabel.show("12345", "IMG", 5));
        eq("one too long is cut", "1234…", TapeLabel.show("123456", "IMG", 5));
        eq("zero room draws nothing", "", TapeLabel.show("Cat 2", "IMG", 0));
        eq("negative room draws nothing", "", TapeLabel.show("Cat 2", "IMG", -3));
        eq("one character of room is the ellipsis", "…", TapeLabel.show("Cat 2", "IMG", 1));
        eq("one character name in one character of room", "C", TapeLabel.show("C", "IMG", 1));
        eq("Japanese name fits", "猫のイラスト",
                TapeLabel.show("猫のイラスト", "IMG", 6));
        eq("Japanese name cut", "猫のイ…",
                TapeLabel.show("猫のイラスト", "IMG", 4));
        eq("Arabic name cut by whole letters", "قط…",
                TapeLabel.show("قطة صغيرة", "IMG", 3));
        // Emoji are two UTF-16 units: the cut must never split one.
        String cats = "🐱🐱🐱🐱";
        eq("emoji never split (fits)", cats, TapeLabel.show(cats, "IMG", 4));
        eq("emoji never split (cut)", "🐱🐱…", TapeLabel.show(cats, "IMG", 3));
        // CONTROL: the old outcome (name ignored) differs from the new one.
        total++;
        if (!oldShow("Cat 2", "IMG", 20).equals(TapeLabel.show("Cat 2", "IMG", 20))) {
            passed++;
            System.out.println("ok   CONTROL old (name ignored) [IMG] differs from new [Cat 2]");
        } else {
            System.out.println("FAIL CONTROL old and new agree");
        }
        if (passed != total) { System.out.println("FAIL " + passed + "/" + total); System.exit(1); }
        System.out.println("PASS " + passed + "/" + total);
    }
}
