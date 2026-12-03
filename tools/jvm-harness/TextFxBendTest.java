import java.nio.file.Files;
import java.nio.file.Path;

/**
 * TEXT-1 (audit 12-03): a title with an effect exported unbent, because the FX drawing (TextFxRaster) applied the corner
 * pin but never the bend. The bend must run through the same SpriteMeshDraw as the plain words, pin inside bend, for the
 * export AND the preview's picture. Reads the sources (no Android on the host).
 * Usage: java TextFxBendTest [source root]
 */
public class TextFxBendTest {
    static int failed = 0, ran = 0;
    static void check(boolean ok, String what) {
        ran++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length > 0 ? args[0] : ".");
        String raster = Files.readString(root.resolve("app/src/main/java/com/fadcam/ui/faditor/export/TextFxRaster.java"));
        String effect = Files.readString(root.resolve("app/src/main/java/com/fadcam/ui/faditor/export/TextFxGlEffect.java"));
        int mesh = raster.indexOf("item.hasMesh()");
        int pin = raster.indexOf("item.cornerPinMatrix");
        check(mesh >= 0 && raster.contains("SpriteMeshDraw") && raster.contains("item.getMesh()"),
                "the FX drawing bends a bent title with SpriteMeshDraw");
        check(mesh >= 0 && raster.contains("item.meshLocalTime(timelineMs)"), "the bend runs on the title's own clock");
        check(mesh >= 0 && pin > mesh, "the pin is applied inside the bend (the bend block comes first)");
        check(raster.contains("c.restore();\n                textBmp.recycle();\n                return true;"),
                "a bent title restores the canvas and frees its picture");
        check(effect.contains("meshDraw)"), "the export reuses one bender across frames");
        check(raster.contains("PREVIEW_BENDER"), "the preview's picture shares one bender, not one per frame");
        check(effect.contains("item.hasTextLook() && !item.hasMesh() && !triedTexture"),
                "a bent look title skips the flat GPU-texture route and takes the bending picture route");
        System.out.println("TextFxBend: " + (ran - failed) + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }
}
