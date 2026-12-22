import com.fadcam.joyfolder.StorageIds;
import com.fadcam.joyfolder.StoryBoards;

/** A folder picked through Android's Documents shortcut ("home:") is phone storage, Documents/. */
public final class StorageIdsTest {
    static int bad, n;

    static void eq(String what, Object want, Object got) {
        n++;
        boolean ok = java.util.Objects.equals(want, got);
        if (!ok) bad++;
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    public static void main(String[] a) {
        eq("Documents shortcut", "primary:Documents/Joy Creator", StorageIds.plain("home:Joy Creator"));
        eq("Documents itself", "primary:Documents", StorageIds.plain("home:"));
        eq("phone storage unchanged", "primary:Joy Creator", StorageIds.plain("primary:Joy Creator"));
        eq("SD card unchanged", "1A2B-3C4D:Art", StorageIds.plain("1A2B-3C4D:Art"));
        eq("a folder called home unchanged", "primary:home/x", StorageIds.plain("primary:home/x"));
        eq("no volume unchanged", "msf123", StorageIds.plain("msf123"));
        eq("null", null, StorageIds.plain(null));
        eq("a file's link", "/tree/home:J/document/primary:Documents/J/x.mp4",
                StorageIds.plainUriPath("/tree/home:J/document/home:J/x.mp4"));
        eq("a phone file's link unchanged", "/document/primary:J/x.mp4", StorageIds.plainUriPath("/document/primary:J/x.mp4"));
        eq("a link without an id unchanged", "/media/12", StorageIds.plainUriPath("/media/12"));
        eq("StoryBoards: a path inside the folder", "Clips/a.mp4",
                StoryBoards.relFromLink("/storage/emulated/0/Documents/Joy Creator/Clips/a.mp4", "home:Joy Creator"));
        eq("StoryBoards: a path outside it", null,
                StoryBoards.relFromLink("/storage/emulated/0/Joy Creator/a.mp4", "home:Joy Creator"));
        System.out.println(bad == 0 ? "OK " + n : "FAILED " + bad + " of " + n);
        if (bad > 0) System.exit(1);
    }
}
