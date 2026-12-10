import com.fadcam.ui.faditor.SamePicture;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** DR4-b (12-09): the same picture handed to a project twice finds the layer that already holds it. */
public class SamePictureTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what); }
    }

    public static void main(String[] a) {
        Map<String, byte[]> disk = new HashMap<>();
        disk.put("content://share/board.png", "board-pixels".getBytes());
        disk.put("file:///proj/assets/img-1.png", "board-pixels".getBytes());     // the copy made on the first send
        disk.put("file:///proj/assets/img-2.png", "other-picture".getBytes());
        disk.put("file:///proj/assets/img-3.png", "board-pixelsX".getBytes());    // same start, one byte longer
        disk.put("content://share/new.png", "a-new-drawing".getBytes());
        SamePicture.Opener o = s -> {
            if (s.contains("throws")) throw new IOException("denied");
            byte[] b = disk.get(s);
            return b == null ? null : new ByteArrayInputStream(b);
        };

        check("file:///proj/assets/img-1.png".equals(SamePicture.match(o, "content://share/board.png",
                Arrays.asList("file:///proj/assets/img-2.png", "file:///proj/assets/img-3.png", "file:///proj/assets/img-1.png"))),
                "the board sent again finds the layer holding the same bytes");
        check(SamePicture.match(o, "content://share/new.png",
                Arrays.asList("file:///proj/assets/img-1.png", "file:///proj/assets/img-2.png")) == null,
                "a different drawing is a new layer");
        check(SamePicture.match(o, "content://share/board.png", Arrays.asList("file:///proj/assets/img-3.png")) == null,
                "a picture that only starts the same is not the same");
        check(SamePicture.match(o, "content://share/gone.png", Arrays.asList("file:///proj/assets/img-1.png")) == null,
                "an unreadable hand-off is never matched (it goes the normal way)");
        check(SamePicture.match(o, "content://share/board.png",
                Arrays.asList("content://throws/x", null, "file:///missing.png", "file:///proj/assets/img-1.png"))
                        .equals("file:///proj/assets/img-1.png"),
                "unreadable or missing layers are skipped, not fatal");
        check(SamePicture.match(o, "content://share/board.png", Arrays.asList()) == null, "an empty project matches nothing");
        check("content://share/board.png".equals(SamePicture.match(o, "content://share/board.png",
                Arrays.asList("content://share/board.png"))), "the very same link is the same picture");

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
