import com.fadcam.ui.library.LibraryClassifier;
import com.fadcam.ui.library.LibraryKind;

/** Avatar Studio's character and scene files must be listed under Avatars, not "Other". */
public class LibraryClassifierTest {
    static int fails = 0;
    static void check(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : " (wanted " + want + ", got " + got + ")"));
        if (!ok) fails++;
    }
    public static void main(String[] a) {
        LibraryClassifier.Capture n = LibraryClassifier.Capture.NONE;
        check("character file is an avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Topps.character.json", null, n));
        check("scene file is an avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Stage.scene.json", null, n));
        check("capital ending too", LibraryKind.AVATARS, LibraryClassifier.kindOf("Pip.CHARACTER.JSON", "import", n));
        check("old avatar still avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Old.avatar.json", null, n));
        check("plain json still a document", LibraryKind.DOCUMENTS, LibraryClassifier.kindOf("notes.json", null, n));
        check("sprite sheet unchanged", LibraryKind.SPRITE_SHEETS, LibraryClassifier.kindOf("a.sprite.json", null, n));
        check("mirror copy stays project media", LibraryKind.PROJECT_MEDIA, LibraryClassifier.kindOf("x.character.json", "mirror", n));
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
