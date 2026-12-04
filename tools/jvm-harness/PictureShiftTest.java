import com.fadcam.ui.faditor.player.PictureShift;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Studio's preview slides the picture aside for a drawer or Joybot's panel. The backdrop art is the
 * workspace: its net slide is nothing, however deep it sits; every picture layer slides once.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-pictureshift.sh}
 */
public class PictureShiftTest {

    private static int passed = 0, failed = 0;

    private static final Map<String, List<String>> TREE = new HashMap<>();

    public static void main(String[] args) {
        // the shape of activity_faditor_editor.xml's player_container
        put("container", "fx_below_group", "waveform", "text", "transcript", "reopen_tab", "puppet");
        put("fx_below_group", "canvas_frame", "player", "fx_preview", "video_layer");
        put("video_layer", "inner_video");

        List<String> movers = PictureShift.movers("container",
                v -> TREE.getOrDefault(v, new ArrayList<>()),
                v -> Arrays.asList("canvas_frame", "transcript", "reopen_tab", "puppet").contains(v),
                v -> v.equals("fx_below_group"));

        eq("the backdrop holds still", 0, slides(movers, "canvas_frame"));
        eq("the video slides once", 1, slides(movers, "player"));
        eq("the effects surface slides once", 1, slides(movers, "fx_preview"));
        eq("a picture layer slides as one piece", 1, slides(movers, "video_layer"));
        eq("inside it, once", 1, slides(movers, "inner_video"));
        eq("the visualizer slides once", 1, slides(movers, "waveform"));
        eq("the words slide once", 1, slides(movers, "text"));
        eq("the transcript drawer holds", 0, slides(movers, "transcript"));
        eq("its tab holds", 0, slides(movers, "reopen_tab"));
        eq("the puppet strip holds", 0, slides(movers, "puppet"));
        eq("the wrapper itself is left at its place", false, movers.contains("fx_below_group"));

        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void put(String parent, String... kids) { TREE.put(parent, Arrays.asList(kids)); }

    /** How many slides reach a view: its own, plus every mover it sits inside. */
    private static int slides(List<String> movers, String view) {
        int n = 0;
        for (String v = view; v != null; v = parentOf(v)) if (movers.contains(v)) n++;
        return n;
    }

    private static String parentOf(String view) {
        for (Map.Entry<String, List<String>> e : TREE.entrySet()) if (e.getValue().contains(view)) return e.getKey();
        return null;
    }

    private static void eq(String what, Object want, Object got) {
        if (want.equals(got)) passed++;
        else { failed++; System.out.println("FAIL " + what + ": wanted " + want + ", got " + got); }
    }
}
