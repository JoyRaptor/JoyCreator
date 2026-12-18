import com.fadcam.joyfolder.studio.RenameLinks;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * LIB-m3: a Library rename carries every saved mention of the file with it. Fixtures are shaped like the real files:
 * a Studio project (clip sourceUri as a folder link, an overlay picture inside the project, a voice clip), a TextLab
 * look ("photo": the bare folder path), a VisLab look ("image": the picker's link), a project folder copy (joy:).
 */
public class RenameLinksTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "ok   " : "FAIL ") + name);
    }

    static final String TREE = "content://com.android.externalstorage.documents/tree/primary%3AJoy%20Creator";

    static String doc(String rel) {
        return TREE + "/document/primary%3A" + enc("Joy Creator/" + rel);
    }

    static String enc(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** As StudioMirror.usageKey: a folder link, a picker link (no tree), file:// and a path all become one path. */
    static final RenameLinks.Key KEY = ref -> {
        int d = ref.indexOf("/document/");
        if (ref.startsWith("content://com.android.externalstorage.documents") && d > 0) {
            String id = URLDecoder.decode(ref.substring(d + 10), StandardCharsets.UTF_8);
            return id.startsWith("primary:") ? "/storage/emulated/0/" + id.substring(8) : ref;
        }
        if (ref.startsWith("file://")) return ref.substring(7);
        return ref;
    };

    public static void main(String[] a) {
        String from = "Clips/Beach day.mp4", to = "Clips/Beach day final.mp4";
        String oldRef = doc(from), newRef = doc(to);
        String project = "{\"name\":\"Trip\",\"timeline\":{\"clips\":[{\"id\":\"c1\",\"sourceUri\":\"" + oldRef + "\",\"startMs\":0},"
                + "{\"id\":\"c2\",\"sourceUri\":\"" + doc("Clips/Other.mp4") + "\"}],"
                + "\"audioClips\":[{\"sourceUri\":\"content://com.android.externalstorage.documents/document/primary%3AJoy%20Creator%2FClips%2FBeach%20day.mp4\"}],"
                + "\"overlays\":[{\"imageUri\":\"project://assets/1b2c.png\",\"text\":\"Clips/Beach day.mp4 was fun\"}]}}";

        String out = RenameLinks.rewrite(project, from, to, oldRef, newRef, KEY);
        check("CONTROL: before the follow the project names a file that is no longer there", project.contains(oldRef) && !project.contains(newRef));
        check("Studio clip follows the rename", out != null && out.contains(newRef) && !out.contains(oldRef));
        check("a picker link (no tree) to the same file follows too (matched by the file, not the spelling)",
                out != null && !out.contains("primary%3AJoy%20Creator%2FClips%2FBeach%20day.mp4\""));
        check("another clip is left alone", out != null && out.contains(doc("Clips/Other.mp4")));
        check("a project picture is left alone", out != null && out.contains("project://assets/1b2c.png"));
        check("words that only mention the name stay as typed", out != null && out.contains("Clips/Beach day.mp4 was fun"));

        String text = "{\"sample\":\"Hello\",\"stage\":2,\"photo\":\"Imports/pic.jpg\"}";
        String t2 = RenameLinks.rewrite(text, "Imports/pic.jpg", "Pictures/pic.jpg", doc("Imports/pic.jpg"), doc("Pictures/pic.jpg"), KEY);
        check("TextLab look's photo (a bare folder path) follows a move", t2 != null && t2.contains("\"Pictures/pic.jpg\"") && !t2.contains("Imports/pic.jpg"));

        String vis = "{\"layers\":[{\"kind\":\"picture\",\"image\":\"" + doc("Imports/pic.jpg") + "\"}]}";
        String v2 = RenameLinks.rewrite(vis, "Imports/pic.jpg", "Imports/sunset.jpg", doc("Imports/pic.jpg"), doc("Imports/sunset.jpg"), KEY);
        check("VisLab look's picture link follows a rename", v2 != null && v2.contains(enc("Joy Creator/Imports/sunset.jpg")));

        String copy = "{\"timeline\":{\"clips\":[{\"sourceUri\":\"joy:" + from + "\"}]},\"joyFolder\":{\"files\":{\"" + from + "\":\"fp\"}}}";
        String c2 = RenameLinks.rewrite(copy, from, to, oldRef, newRef, KEY);
        check("a folder copy's joy: link follows", c2 != null && c2.contains("\"joy:" + to + "\""));

        check("something that never named the file: null (left alone, not rewritten)",
                RenameLinks.rewrite("{\"a\":\"" + doc("x.mp4") + "\"}", from, to, oldRef, newRef, KEY) == null);
        check("not JSON: null", RenameLinks.rewrite("not json", from, to, oldRef, newRef, KEY) == null);

        // the remembered moves (an open editor and undo history read these)
        Map<String, String> moved = new HashMap<>();
        RenameLinks.follow(moved, oldRef, newRef, KEY);
        check("written down: the old file now lives at the new link", newRef.equals(moved.get(KEY.of(oldRef))));
        String third = doc("Clips/Beach.mp4");
        RenameLinks.follow(moved, newRef, third, KEY);
        check("a rename after a rename: the first name leads to the latest", third.equals(moved.get(KEY.of(oldRef))));
        RenameLinks.follow(moved, third, newRef, KEY);   // Undo of the second rename
        check("Undo of the second: the first name leads back to the middle one", newRef.equals(moved.get(KEY.of(oldRef))));
        check("Undo leaves no circle (no entry for where it lives now)", !moved.containsKey(KEY.of(newRef)));
        RenameLinks.follow(moved, newRef, oldRef, KEY);  // Undo of the first
        check("Undo all the way: nothing sends the original name anywhere", !moved.containsKey(KEY.of(oldRef)));
        boolean loops = false;
        for (Map.Entry<String, String> e : moved.entrySet()) if (KEY.of(e.getValue()).equals(e.getKey())) loops = true;
        check("no entry points at itself", !loops);

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
