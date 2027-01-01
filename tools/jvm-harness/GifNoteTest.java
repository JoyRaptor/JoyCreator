import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * STU-giftrack: a clip made of a GIF is saved as an ordinary film clip with a note of its GIF beside it, so an app from before the note
 * plays the same film. "write DIR" saves one with this code; "read DIR" opens it, and is also compiled against an older app
 * (GIFNOTE_BASE of run-gifnote.sh), which knows nothing of the note.
 */
public class GifNoteTest {
    static int passes, fails;

    static void check(boolean ok, String what) {
        if (ok) passes++;
        else {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    static void read(String id) throws Exception {
        FaditorProject p = WorkLossStorageTest.storage().load(id);
        check(p != null, "it opens");
        if (p == null) return;
        check(p.getTimeline().getClipCount() == 2, "both clips are there");
        Clip c = p.getTimeline().getClip(1);
        check(c.getSourceUri().toString().endsWith("made.mp4"), "it plays the film, not the GIF: " + c.getSourceUri());
        check(!c.isImageClip() && c.isAudioMuted(), "as a silent film");
        check(c.getInPointMs() == 400 && c.getOutPointMs() == 3_000 && c.getSourceDurationMs() == 5_200, "cut as it was");
    }

    public static void main(String[] args) throws Exception {
        WorkLossStorageTest.root = new File(args[1]);
        File id = new File(args[1], "id.txt");
        if (args[0].equals("read")) read(new String(Files.readAllBytes(id.toPath()), StandardCharsets.UTF_8));
        else GifNoteWrite.write(id);
        System.out.println("GifNoteTest " + args[0] + ": " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}