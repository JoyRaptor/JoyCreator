import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * STU-6a round 3: the EXPORT renders the effect chain at the full frame size, whatever the
 * playing preview does. The preview's playback size lives in PreviewWorkSize and the playing
 * flag; this holds that
 * <ul>
 *   <li>only the live preview's two classes read PreviewWorkSize, previewPlaying or
 *       setPreviewPlaying (nothing under export/, nothing else in the app);</li>
 *   <li>AdjustmentLayerGlEffect (the export's spine and adjustment-layer effect chain) sizes its
 *       work from the frame media3 hands it: configure() returns the input size unchanged, and
 *       every pass's uTexel is one pixel of that size.</li>
 * </ul>
 * A planted copy of each fault is run through the same checks first, so a check that can never
 * fail is itself a failure.
 */
public class ExportWorkSizeTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failures++;
    }

    static final Pattern PREVIEW_SIZE = Pattern.compile("\\bPreviewWorkSize\\b|\\bpreviewPlaying\\b|\\bsetPreviewPlaying\\b");
    static final String[] PREVIEW_OWNERS = {
            "compositor/PreviewWorkSize.java",
            "compositor/FxPreviewTextureView.java",
            "compositor/FxLivePreviewController.java"};

    /** Files (other than the preview's own) that read the playback size or flag. */
    static List<String> readers(List<Path> files) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path f : files) {
            String name = f.toString().replace('\\', '/');
            boolean owner = false;
            for (String o : PREVIEW_OWNERS) if (name.endsWith("/ui/faditor/" + o)) owner = true;
            if (owner) continue;
            if (PREVIEW_SIZE.matcher(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).find()) out.add(name);
        }
        return out;
    }

    /** True when the export effect works at exactly the size it is given. */
    static boolean fullSize(String src) {
        boolean configure = Pattern.compile(
                "public Size configure\\(int inputWidth, int inputHeight\\) \\{\\s*"
                        + "width = Math\\.max\\(1, inputWidth\\);\\s*"
                        + "height = Math\\.max\\(1, inputHeight\\);\\s*"
                        + "return new Size\\(width, height\\);").matcher(src).find();
        int texel = 0, fullTexel = 0;
        java.util.regex.Matcher m = Pattern.compile("\"uTexel\",([^;]*);").matcher(src);
        while (m.find()) {
            texel++;
            if (m.group(1).trim().equals("1f / width, 1f / height)")) fullTexel++;
        }
        return configure && texel > 0 && texel == fullTexel;
    }

    public static void main(String[] args) throws Exception {
        Path app = Paths.get("app/src");
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(app)) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        check(files.size() > 1000, "scanned " + files.size() + " app sources");
        Path effect = Paths.get("app/src/main/java/com/fadcam/ui/faditor/export/AdjustmentLayerGlEffect.java");
        String fx = new String(Files.readAllBytes(effect), StandardCharsets.UTF_8);

        // The checks catch their faults (planted, in memory).
        Path planted = Files.createTempFile("ExportPlanted", ".java");
        Files.write(planted, "class X { int w = PreviewWorkSize.choose(1, 1, 1, 1, true, false, false)[0]; }"
                .getBytes(StandardCharsets.UTF_8));
        List<Path> withPlant = new ArrayList<>(files);
        withPlant.add(planted);
        check(readers(withPlant).size() == readers(files).size() + 1,
                "self-check: an export-side read of PreviewWorkSize is caught");
        Files.delete(planted);
        check(!fullSize(fx.replace("width = Math.max(1, inputWidth);",
                        "width = Math.max(1, Math.min(inputWidth, 1080));")),
                "self-check: an export chain that shrinks its frame is caught");
        check(!fullSize(fx.replaceFirst("\"uTexel\", 1f / width, 1f / height\\)",
                        "\"uTexel\", 2f / width, 2f / height)")),
                "self-check: an export uTexel that is not one frame pixel is caught");

        // The real code.
        List<String> r = readers(files);
        check(r.isEmpty(), "only the live preview reads the playback size or flag" + (r.isEmpty() ? "" : ": " + r));
        check(fullSize(fx), "AdjustmentLayerGlEffect works at the input frame's size, uTexel one frame pixel");

        System.out.println(failures == 0 ? "ALL PASS" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
