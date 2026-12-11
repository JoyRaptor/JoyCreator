import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.StyleSpan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectConsolidator;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * HYG5-b, STATE row "Fonts consolidated into the project" (they used to die on uninstall): the REAL
 * ProjectConsolidator copies a title's font and a word's own font (a style span) into the project's fonts folder,
 * points the text at the copies, and the copies hold when the originals are gone. Two different fonts with the same
 * file name each keep their own copy.
 */
public class FontConsolidateTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) { passes++; System.out.println("ok   " + what); } else { fails++; System.out.println("FAIL " + what); }
    }

    static File write(File f, String text) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(text.getBytes(StandardCharsets.UTF_8)); }
        return f;
    }

    static String text(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    static String path(File f) { return f.getAbsolutePath().replace('\\', '/'); }

    static File fileOf(String family) {
        String p = family.substring(5);
        if (p.startsWith("//")) p = p.substring(2);
        return new File(p);
    }

    public static void main(String[] args) throws Exception {
        final File root = Files.createTempDirectory("font-consolidate").toFile();
        android.content.Context ctx = new android.content.Context() {
            @Override public File getFilesDir() { return root; }
        };
        File title = write(new File(root, "outside/fonts-a/Brush.ttf"), "the BRUSH font, folder a");
        File word = write(new File(root, "outside/fonts-b/Brush.ttf"), "a DIFFERENT font that is also called Brush.ttf");
        File third = write(new File(root, "outside/Mono.otf"), "the MONO font");

        FaditorProject p = new FaditorProject("Fonts travel");
        TextOverlayItem a = new TextOverlayItem("Hello there", 0xFFFFFFFF, .5f, .5f, .1f, 0f);
        a.setFontFamily("file:" + path(title));
        StyleSpan sp = new StyleSpan(0, 5);
        sp.fontFamily = "file:" + path(word);
        a.getOrCreateStyleSpans().add(sp);
        p.getTimeline().addTextOverlay(a);
        TextOverlayItem b = new TextOverlayItem("Second title", 0xFFFFFFFF, .5f, .8f, .1f, 0f);
        b.setFontFamily("file:" + path(third));
        p.getTimeline().addTextOverlay(b);
        TextOverlayItem c = new TextOverlayItem("Built-in font", 0xFFFFFFFF, .5f, .2f, .1f, 0f);
        c.setFontFamily("sans-serif");
        p.getTimeline().addTextOverlay(c);

        ProjectConsolidator.Result r = ProjectConsolidator.consolidate(ctx, p, null);
        check(r.ok, "consolidate reports ok (" + r.error + ")");
        check(r.failed == 0, "nothing failed, was " + r.failed);
        check(r.copied == 3, "three font files copied, was " + r.copied);

        File fonts = new File(root, "faditor/projects/" + p.getId() + "/fonts");
        File[] in = fonts.listFiles();
        check(in != null && in.length == 3, "three files in the project's fonts folder, found " + (in == null ? 0 : in.length));

        String fa = a.getFontFamily(), fs = a.getStyleSpans().get(0).fontFamily, fb = b.getFontFamily();
        check(fa.startsWith("file:") && path(fileOf(fa)).startsWith(path(fonts)), "the title's font now points inside the project: " + fa);
        check(fs.startsWith("file:") && path(fileOf(fs)).startsWith(path(fonts)), "the word's own font points inside the project: " + fs);
        check(fb.startsWith("file:") && path(fileOf(fb)).startsWith(path(fonts)), "the second title's font points inside the project");
        check("sans-serif".equals(c.getFontFamily()), "a built-in font name is left as it is");
        check(!fileOf(fa).equals(fileOf(fs)), "two fonts both called Brush.ttf keep two copies");

        String wantA = text(title), wantS = text(word), wantB = text(third);
        // the originals go (an uninstall, a cleared download folder): the project's copies still hold the same bytes
        check(title.delete() && word.delete() && third.delete(), "the original font files are deleted");
        check(fileOf(fa).isFile() && wantA.equals(text(fileOf(fa))), "the title still has its own font's bytes");
        check(fileOf(fs).isFile() && wantS.equals(text(fileOf(fs))), "the word still has its own font's bytes");
        check(fileOf(fb).isFile() && wantB.equals(text(fileOf(fb))), "the second title still has its font's bytes");

        System.out.println("FontConsolidateTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
