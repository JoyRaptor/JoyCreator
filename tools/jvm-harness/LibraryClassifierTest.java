import com.fadcam.joyfolder.FileKind;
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
    static Object ofLink(FileKind k) throws Exception {
        java.lang.reflect.Method m = LibraryClassifier.class.getDeclaredMethod("ofLink", FileKind.class);
        m.setAccessible(true);
        return m.invoke(null, k);
    }
    public static void main(String[] a) throws Exception {
        LibraryClassifier.Capture n = LibraryClassifier.Capture.NONE;
        check("character file is an avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Topps.character.json", null, n));
        check("scene file is an avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Stage.scene.json", null, n));
        check("capital ending too", LibraryKind.AVATARS, LibraryClassifier.kindOf("Pip.CHARACTER.JSON", "import", n));
        check("old avatar still avatar", LibraryKind.AVATARS, LibraryClassifier.kindOf("Old.avatar.json", null, n));
        check("plain json still a document", LibraryKind.DOCUMENTS, LibraryClassifier.kindOf("notes.json", null, n));
        check("sprite sheet unchanged", LibraryKind.SPRITE_SHEETS, LibraryClassifier.kindOf("a.sprite.json", null, n));
        check("mirror copy stays project media", LibraryKind.PROJECT_MEDIA, LibraryClassifier.kindOf("x.character.json", "mirror", n));
        // Known only by its link: a picture wears the picture's mark in Details, not the film camera's.
        check("a picture's link is a picture", LibraryKind.IMAGES, ofLink(FileKind.IMAGE));
        check("a film's link stays a recording", LibraryKind.RECORDINGS, ofLink(FileKind.VIDEO));
        check("a sound's link stays as it was", LibraryKind.RECORDINGS, ofLink(FileKind.AUDIO));
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
