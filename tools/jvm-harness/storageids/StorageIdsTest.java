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
        java.util.Map<String, String> m = new java.util.HashMap<>();
        m.put("/storage/home/Joy Creator/a.mp4", "copy-a");
        m.put("/storage/home/Joy Creator/b.mp4", "old-b");
        m.put("/storage/emulated/0/Documents/Joy Creator/b.mp4", "new-b");
        m.put("/storage/1A2B-3C4D/c.mp4", "copy-c");
        eq("old notes are found and changed", true, StorageIds.plainKeys(m));
        eq("an old note moves to the real path", "copy-a", m.get("/storage/emulated/0/Documents/Joy Creator/a.mp4"));
        eq("a newer note wins", "new-b", m.get("/storage/emulated/0/Documents/Joy Creator/b.mp4"));
        eq("an SD card note stays", "copy-c", m.get("/storage/1A2B-3C4D/c.mp4"));
        eq("no old key is left", 3, m.size());
        eq("a second run changes nothing", false, StorageIds.plainKeys(m));
        eq("a file under a folder used before", "Clips/a.mp4", StorageIds.relUnder("primary:Old/Clips/a.mp4", "primary:Old"));
        eq("under it by its other id", "Clips/a.mp4", StorageIds.relUnder("primary:Documents/Old/Clips/a.mp4", "home:Old"));
        eq("a folder that only starts the same", null, StorageIds.relUnder("primary:Older/a.mp4", "primary:Old"));
        eq("the folder itself", null, StorageIds.relUnder("primary:Old", "primary:Old"));
        System.out.println(bad == 0 ? "OK " + n : "FAILED " + bad + " of " + n);
        if (bad > 0) System.exit(1);
    }
}
