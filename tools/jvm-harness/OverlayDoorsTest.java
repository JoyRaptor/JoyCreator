import java.nio.file.*;

/**
 * Every overlay door (Library, Settings, About, Recently deleted) must go through OverlayDoor.admit, not the old
 * "a fragment with my tag exists, so ignore the tap" guard that a ghost screen turned into a dead button.
 */
public class OverlayDoorsTest {
    static int fails, passes;
    static void check(boolean ok, String what) { if (ok) passes++; else { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] args) throws Exception {
        String base = "app/src/main/java/com/fadcam/ui/";
        String[] doors = {"library/LibraryFragment.java", "settingshub/SettingsHubFragment.java",
                "about/AboutJoyFragment.java", "trash/RecentlyDeletedFragment.java"};
        for (String d : doors) {
            String src = new String(Files.readAllBytes(Paths.get(base + d)), "UTF-8");
            check(!src.matches("(?s).*findFragmentByTag\\(TAG\\)\\s*!=\\s*null\\)\\s*return;.*"), d + ": no tag-exists-so-ignore guard");
            check(src.contains("OverlayDoor.admit("), d + ": uses OverlayDoor.admit");
        }
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
