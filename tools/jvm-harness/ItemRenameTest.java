import com.fadcam.ui.faditor.model.ItemLabel;

/** Rules for the "Name" action in the object drawer: what a typed name becomes. Pure Java. */
public class ItemRenameTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what); }
    public static void main(String[] a) {
        check("Cat".equals(ItemLabel.clean("  Cat  ")), "trimmed");
        check(ItemLabel.clean("   ") == null, "blank clears the name");
        check(ItemLabel.clean(null) == null, "null clears the name");
        check("Big  cat".replace("  ", " ").equals(ItemLabel.clean("Big \n  cat")), "inner whitespace collapses to one space");
        check(ItemLabel.clean("x".repeat(100)).length() == ItemLabel.MAX_NAME, "long names are cut to MAX_NAME");
        check(ItemLabel.changed(null, "  ") == false, "blank over no name is no change");
        check(ItemLabel.changed("Cat", " Cat ") == false, "same name with spaces is no change");
        check(ItemLabel.changed("Cat", "Dog"), "a new name is a change");
        check(ItemLabel.changed("Cat", ""), "clearing a name is a change");
        check(ItemLabel.changed(null, "Cat"), "first name is a change");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
