import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectBundle;
import com.fadcam.ui.faditor.project.ProjectConsolidator;
import com.fadcam.ui.faditor.project.ProjectIntake;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * HYG5-b, STATE row "Zip export / import of a project": the REAL ProjectBundle. A project that is not consolidated
 * is refused; once consolidated it exports to a zip (manifest first, media inside, undo history left home) and the
 * zip imports as a NEW project with its own id whose clips read the same bytes, the original untouched. A zip with a
 * path out of the folder writes nothing outside it.
 */
public class BundleRoundTripTest {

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

    static Clip clip(File f) { return new Clip(android.net.Uri.parse("file://" + f.getAbsolutePath().replace('\\', '/')), 5_000L); }

    public static void main(String[] args) throws Exception {
        final File root = Files.createTempDirectory("bundle-roundtrip").toFile();
        final android.content.ContentResolver files = new android.content.ContentResolver() {
            @Override public java.io.InputStream openInputStream(android.net.Uri uri) {
                try { return new FileInputStream(new File(uri.getPath())); } catch (Exception e) { return null; }
            }
        };
        android.content.Context ctx = new android.content.Context() {
            @Override public File getFilesDir() { return root; }
            @Override public android.content.ContentResolver getContentResolver() { return files; }
        };
        ProjectStorage storage = new ProjectStorage(ctx);

        File a = write(new File(root, "outside/garden.mp4"), "the GARDEN take");
        File b = write(new File(root, "outside/beach.mp4"), "the BEACH take");
        FaditorProject p = new FaditorProject("Trip");
        p.getTimeline().addClip(clip(a));
        p.getTimeline().addClip(clip(b));
        check(storage.save(p), "the project is saved");

        File zip = new File(root, "out/Trip.zip");
        zip.getParentFile().mkdirs();
        ProjectBundle.ExportResult e0 = ProjectBundle.exportToZip(ctx, p.getId(), zip);
        check(!e0.ok && e0.error != null && e0.error.contains("onsolidate"), "a project with outside files is refused: " + e0.error);

        ProjectConsolidator.Result cr = ProjectConsolidator.consolidate(ctx, p, null);
        check(cr.ok && cr.copied == 2, "consolidated, two files copied (" + cr.copied + ")");
        File dir = storage.projectDir(p.getId());
        write(new File(dir, "undo_history.json"), "{\"steps\":[]}");

        ProjectBundle.ExportResult e1 = ProjectBundle.exportToZip(ctx, p.getId(), zip);
        check(e1.ok, "the consolidated project exports (" + e1.error + ")");
        List<String> names = new ArrayList<>();
        try (ZipFile z = new ZipFile(zip)) { z.stream().forEach(en -> names.add(en.getName().replace('\\', '/'))); }
        check(!names.isEmpty() && names.get(0).contains("manifest"), "the manifest comes first: " + (names.isEmpty() ? "-" : names.get(0)));
        check(names.contains("project.json"), "project.json is in the zip");
        check(names.stream().filter(n -> n.startsWith("media/")).count() == 2, "both media files are in the zip: " + names);
        check(e1.manifest != null && "Trip".equals(e1.manifest.projectName), "the manifest names the project");

        String origJson = text(new File(dir, "project.json"));
        ProjectBundle.ImportResult i1 = ProjectBundle.importFromFile(ctx, zip);
        check(i1.ok, "the zip imports (" + i1.error + ")");
        check(i1.ok && !p.getId().equals(i1.newProjectId), "as a NEW project with its own id");
        if (i1.ok) {
            FaditorProject q = i1.project;
            check("Trip".equals(q.getName()), "named as the original");
            check(q.getTimeline().getClips().size() == 2, "with both clips");
            File newDir = storage.projectDir(i1.newProjectId);
            File[] media = new File(newDir, "media").listFiles();
            check(media != null && media.length == 2, "its own media folder holds both files");
            List<String> bytes = new ArrayList<>();
            if (media != null) for (File m : media) bytes.add(text(m));
            check(bytes.contains("the GARDEN take") && bytes.contains("the BEACH take"), "with the same bytes");
            check(!new File(newDir, "undo_history.json").exists(), "the undo history stayed home");
            ProjectBundle.ImportResult i2 = ProjectBundle.importFromFile(ctx, zip);
            check(i2.ok && !i2.newProjectId.equals(i1.newProjectId), "a second import is a third project, not an overwrite");
        }
        check(origJson.equals(text(new File(dir, "project.json"))), "the original project's file is untouched");

        // A zip that tries to write outside its folder.
        File evil = new File(root, "out/evil.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(evil))) {
            zos.putNextEntry(new ZipEntry("project.json"));
            zos.write(text(new File(dir, "project.json")).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("../../escaped.txt"));
            zos.write("should never land".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        ProjectBundle.importFromFile(ctx, evil);
        File projects = new File(root, "faditor/projects");
        check(!new File(projects.getParentFile(), "escaped.txt").exists() && !new File(root, "escaped.txt").exists(),
                "a path out of the folder wrote nothing outside it");

        // A project that is very large, or a small zip that swells: asked about, counted as it is unpacked, never the end of the phone.
        final long mb = 1024L * 1024;
        File swells = new File(root, "out/swells.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(swells))) {
            zos.putNextEntry(new ZipEntry("project.json"));
            zos.write(text(new File(dir, "project.json")).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("media/nothing.bin"));
            byte[] zeros = new byte[1024 * 1024];
            for (int i = 0; i < 40; i++) zos.write(zeros);
            zos.closeEntry();
        }
        check(swells.length() < mb, "40 MB of nothing in a zip of " + swells.length() + " bytes");
        int before = projects.list().length;
        android.net.Uri small = android.net.Uri.fromFile(swells);
        ProjectBundle.ImportResult r = ProjectBundle.importFromZip(ctx, small, new ProjectIntake(swells.length(), 20 * mb, null, 2048 * mb));
        check(!r.ok && !r.saidNo && r.error != null && r.error.contains("room"), "no room for what comes out of it: " + r.error);
        final List<String> asked = new ArrayList<>();
        ProjectIntake.Ask no = (bytes, atLeast, free) -> { asked.add(bytes / mb + (atLeast ? "+" : "")); return false; };
        ProjectIntake.Ask yes = (bytes, atLeast, free) -> { asked.add(bytes / mb + (atLeast ? "+" : "")); return true; };
        r = ProjectBundle.importFromZip(ctx, small, new ProjectIntake(swells.length(), 900 * mb, no, 32 * mb));
        check(!r.ok && r.saidNo && asked.toString().equals("[8+]"), "asked at once when it swells; no: " + asked + " " + r.error);
        String[] left = new File(root, "faditor/incoming").list();
        check(projects.list().length == before && (left == null || left.length == 0), "and nothing of it is kept");
        asked.clear();
        r = ProjectBundle.importFromZip(ctx, small, new ProjectIntake(swells.length(), 900 * mb, yes, 32 * mb));
        check(r.ok && asked.size() == 1, "yes: asked once, and it is in: " + asked + " " + r.error);
        asked.clear();
        r = ProjectBundle.importFromZip(ctx, small, new ProjectIntake(3000 * mb, 9000 * mb, yes, 2048 * mb));
        check(r.ok && asked.toString().equals("[3000]"), "a large file is asked about before it is unpacked: " + asked);
        r = ProjectBundle.importFromZip(ctx, small, new ProjectIntake(3000 * mb, 2000 * mb, yes, 2048 * mb));
        check(!r.ok && r.error.contains("2.9 GB") && asked.size() == 1, "one that can't fit isn't asked about: " + r.error);
        asked.clear();
        r = ProjectBundle.importFromZip(ctx, android.net.Uri.fromFile(zip), new ProjectIntake(zip.length(), 300 * mb, no, 2048 * mb));
        check(r.ok && asked.isEmpty(), "an ordinary project comes in unasked, on a nearly full phone too: " + r.error);
        File cut = new File(root, "faditor/incoming/cut-short/media");
        cut.mkdirs();
        write(new File(cut, "half.mp4"), "half");
        ProjectBundle.importFromFile(ctx, zip);
        check(!cut.exists(), "what an import cut short left behind is cleared by the next one");
        File many = new File(root, "out/many.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(many))) {
            for (int i = 0; i < 50_100; i++) zos.putNextEntry(new ZipEntry("d/"));
        } catch (java.util.zip.ZipException sameName) {
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(many))) {
                for (int i = 0; i < 50_100; i++) { zos.putNextEntry(new ZipEntry("backups/" + i)); zos.closeEntry(); }
            }
        }
        r = ProjectBundle.importFromZip(ctx, android.net.Uri.fromFile(many), new ProjectIntake(many.length(), 9000 * mb, yes, 2048 * mb));
        check(!r.ok && r.error.contains("50000 files"), "tens of thousands of files are no project: " + r.error);

        System.out.println("BundleRoundTripTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
