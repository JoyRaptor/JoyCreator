import com.fadcam.ui.library.ClipboardPictureRules;

/** ClipboardPictureRules: which copied clip item is a picture (Studio "Paste picture" and Library Paste share it). */
public final class ClipboardPictureRulesTest {
    private static int pass, fail;
    private static void check(String what, boolean ok) {
        if (ok) { pass++; System.out.println("PASS  " + what); } else { fail++; System.out.println("FAIL  " + what); }
    }
    public static void main(String[] a) {
        String[] none = new String[0];
        check("no items: nothing", ClipboardPictureRules.firstPicture(new boolean[0], new String[0], none) == -1);
        check("text only (no link): nothing", ClipboardPictureRules.firstPicture(new boolean[]{false}, new String[]{null}, new String[]{"text/plain"}) == -1);
        check("link typed image/png: taken", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{"image/png"}, none) == 0);
        check("link typed video: skipped", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{"video/mp4"}, new String[]{"image/png"}) == -1);
        check("untyped link, clip says image: taken", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{null}, new String[]{"text/uri-list", "image/jpeg"}) == 0);
        check("untyped link, clip says only text: skipped", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{null}, new String[]{"text/uri-list"}) == -1);
        check("second item is the picture", ClipboardPictureRules.firstPicture(new boolean[]{true, true}, new String[]{"audio/mpeg", "image/webp"}, none) == 1);
        check("a link with no type and no clip mimes: skipped", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{null}, none) == -1);
        check("null mime arrays are safe", ClipboardPictureRules.firstPicture(new boolean[]{true}, new String[]{"image/gif"}, null) == 0);
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
