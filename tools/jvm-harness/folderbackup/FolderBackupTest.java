package com.fadcam.joyfolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * BAK-1 (2026-12-18): the whole-folder backup and its restore, on real folders (FileJoyFs). Plain javac:
 * bash tools/jvm-harness/run-folderbackup.sh
 */
public final class FolderBackupTest {

    private static int failed = 0, passed = 0;

    private static void check(boolean ok, String what) {
        if (ok) { passed++; System.out.println("PASS " + what); }
        else { failed++; System.out.println("FAIL " + what); }
    }

    private static File tmp(String name) throws IOException {
        return Files.createTempDirectory("folderbackup-" + name).toFile();
    }

    private static void put(File root, String rel, String text, long modified) throws IOException {
        File f = new File(root, rel);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        f.setLastModified(modified);
    }

    private static String text(File root, String rel) throws IOException {
        File f = new File(root, rel);
        return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
    }

    private static final long T0 = 1_765_000_000_000L;   // a fixed moment, whole seconds

    /** A folder like a person's: work, supplies, earlier versions, and the folder's own bookkeeping. */
    private static File sample() throws IOException {
        File root = tmp("src");
        put(root, "Dino.joybrush", "dino drawing", T0);
        put(root, "Promo.joyproject", "{\"name\":\"Promo\"}", T0);
        put(root, "Assets/clip.mp4", "clip bytes", T0);
        put(root, "Supplies/Looks/Gold.text.json", "{gold}", T0);
        put(root, ".joycreator/Versions/Dino.joybrush/2026-12-09 21.40 Dino.joybrush", "older dino", T0);
        put(root, ".joycreator/folders.json", "{roles}", T0);
        put(root, ".joycreator/index.json", "{index}", T0);
        put(root, ".joycreator/trash.json", "{trash}", T0);
        put(root, ".joycreator/Trash/old.png", "binned", T0);
        put(root, ".joycreator/Writing/export.mp4", "half an export", T0);
        put(root, "Half.joybrush.joytmp", "temp", T0);
        return root;
    }

    private static byte[] backup(File root, long now) throws IOException {
        FileJoyFs fs = new FileJoyFs(root);
        FolderBackup.Contents c = FolderBackup.survey(fs, now);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (c != null) FolderBackup.write(fs, c, out, null);
        return out.toByteArray();
    }

    private static List<String> entries(byte[] zip) throws IOException {
        List<String> names = new ArrayList<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) names.add(e.getName());
        }
        return names;
    }

    private static FolderBackup.Result restore(File into, byte[] zip) throws IOException {
        FileJoyFs fs = new FileJoyFs(into);
        JoyFolder jf = JoyFolder.open(fs);
        FolderBackup.Contents c = FolderBackup.readContents(new ByteArrayInputStream(zip));
        if (c == null) return null;
        FolderBackup.Plan plan = FolderBackup.plan(fs, c);
        return FolderBackup.restore(jf, plan, new ByteArrayInputStream(zip), null);
    }

    public static void main(String[] args) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        long made = T0 + 3_600_000L;

        // 1. what goes in
        File src = sample();
        byte[] zip = backup(src, made);
        List<String> names = entries(zip);
        check(!names.isEmpty() && FolderBackup.MANIFEST.equals(names.get(0)), "the backup's first entry is its list of contents " + names);
        check(names.contains("Dino.joybrush") && names.contains("Promo.joyproject") && names.contains("Assets/clip.mp4")
                && names.contains("Supplies/Looks/Gold.text.json"), "work, media and supplies are in the backup");
        check(names.contains(".joycreator/Versions/Dino.joybrush/2026-12-09 21.40 Dino.joybrush")
                && names.contains(".joycreator/folders.json"), "earlier versions and the folder's roles are in the backup");
        check(!names.contains(".joycreator/Trash/old.png") && !names.contains(".joycreator/trash.json")
                && !names.contains(".joycreator/index.json") && !names.contains(".joycreator/Writing/export.mp4")
                && !names.contains("Half.joybrush.joytmp"), "Trash, the index, half-written files and temp files are left out");
        FolderBackup.Contents read = FolderBackup.readContents(new ByteArrayInputStream(zip));
        check(read != null && read.made == made && read.items.size() == names.size() - 1, "its list holds every file in it and when it was made");

        // 2. into an empty folder (a new phone): everything comes back as it was
        File fresh = tmp("fresh");
        FolderBackup.Result r = restore(fresh, zip);
        check(r != null && r.added == names.size() - 1 && r.beside == 0 && r.keptHere == 0, "an empty folder gets every file back " + (r == null ? "null" : r.added));
        check("dino drawing".equals(text(fresh, "Dino.joybrush")) && "clip bytes".equals(text(fresh, "Assets/clip.mp4"))
                && "older dino".equals(text(fresh, ".joycreator/Versions/Dino.joybrush/2026-12-09 21.40 Dino.joybrush")),
                "the restored files hold the backup's bytes");

        // 3. never replaces a file
        File live = tmp("live");
        put(live, "Dino.joybrush", "dino painted on after the backup", made + 60_000);   // newer here, differs
        put(live, "Promo.joyproject", "{\"name\":\"Promo\",\"old\":1}", T0 - 86_400_000L); // older here, differs
        put(live, "Supplies/Looks/Gold.text.json", "{gold}", T0);                      // the same
        put(live, ".joycreator/folders.json", "{other roles}", T0 - 1000);             // bookkeeping, differs
        put(live, "Mine.joybrush", "made since", made + 1000);                         // not in the backup
        FolderBackup.Contents c3 = FolderBackup.readContents(new ByteArrayInputStream(zip));
        FolderBackup.Plan plan = c3 == null ? null : FolderBackup.plan(new FileJoyFs(live), c3);
        check(plan != null && plan.count(FolderBackup.Action.KEEP_HERE) == 1 && plan.count(FolderBackup.Action.BESIDE) == 1
                && plan.count(FolderBackup.Action.SAME) == 1, "the plan: one newer here kept, one newer in the backup beside, one the same");
        JoyFolder liveJf = JoyFolder.open(new FileJoyFs(live));   // opening may write the roles file itself
        String rolesBefore = text(live, ".joycreator/folders.json");
        FolderBackup.Result r3 = plan == null ? null : FolderBackup.restore(liveJf, plan, new ByteArrayInputStream(zip), null);
        check(r3 != null, "the restore ran");
        check("dino painted on after the backup".equals(text(live, "Dino.joybrush")), "a file newer here is not touched");
        check("{\"name\":\"Promo\",\"old\":1}".equals(text(live, "Promo.joyproject")), "a file older here is not replaced either");
        String beside = "Promo (backup " + ReadableNames.stamp(made, TimeZone.getDefault()) + ").joyproject";
        check("{\"name\":\"Promo\"}".equals(text(live, beside)), "the backup's newer copy comes back beside it as " + beside);
        check(rolesBefore != null && !rolesBefore.equals("{roles}") && rolesBefore.equals(text(live, ".joycreator/folders.json")), "the folder's own files are only ever added when missing");
        check("made since".equals(text(live, "Mine.joybrush")), "work made since the backup stays");
        check("clip bytes".equals(text(live, "Assets/clip.mp4")), "a missing file comes back");

        // 4. a file that appears after the plan was made is not written over
        File race = tmp("race");
        FolderBackup.Contents c4 = FolderBackup.readContents(new ByteArrayInputStream(zip));
        FolderBackup.Plan p4 = c4 == null ? null : FolderBackup.plan(new FileJoyFs(race), c4);
        put(race, "Dino.joybrush", "drawn while the restore waited", made + 5000);
        if (p4 != null) FolderBackup.restore(JoyFolder.open(new FileJoyFs(race)), p4, new ByteArrayInputStream(zip), null);
        check(p4 != null && "drawn while the restore waited".equals(text(race, "Dino.joybrush")), "a file that appeared since the plan is not written over");

        // 5. a zip that climbs out of the folder, and a zip that is no backup
        ByteArrayOutputStream evil = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(evil)) {
            z.putNextEntry(new ZipEntry(FolderBackup.MANIFEST));
            String m = "{\"format\":1,\"made\":" + made + ",\"items\":[{\"path\":\"../escape.txt\",\"size\":4,\"modified\":" + T0
                    + "},{\"path\":\"ok.md\",\"size\":2,\"modified\":" + T0 + "}]}";
            z.write(m.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("../escape.txt")); z.write("evil".getBytes(StandardCharsets.UTF_8)); z.closeEntry();
            z.putNextEntry(new ZipEntry("ok.md")); z.write("ok".getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        }
        File box = tmp("box");
        File inner = new File(box, "folder");
        inner.mkdirs();
        restore(inner, evil.toByteArray());
        check(!new File(box, "escape.txt").exists() && "ok".equals(text(inner, "ok.md")), "a path that climbs out of the folder is refused, the rest restored");
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(plain)) {
            z.putNextEntry(new ZipEntry("photo.jpg")); z.write(1); z.closeEntry();
        }
        check(FolderBackup.readContents(new ByteArrayInputStream(plain.toByteArray())) == null, "a zip that is no backup is not read as one");

        // 6. names and routes
        check(("Joy Creator backup " + ReadableNames.stamp(made, TimeZone.getDefault()) + ".zip").equals(FolderBackup.suggestedName(made, TimeZone.getDefault())),
                "the backup is named by its date: " + FolderBackup.suggestedName(made, TimeZone.getDefault()));
        check(ShareInRoute.of("Promo.joy", "application/octet-stream") == ShareInRoute.Home.PROJECT, "a .joy package goes to the project import");
        check(ShareInRoute.of("Dino.joybrush", null) == ShareInRoute.Home.DRAWING, "a drawing still lands as a drawing");
        check(ShareInRoute.of("Joy Creator backup 2026-12-18 14.03.zip", "application/zip") == ShareInRoute.Home.UNSUPPORTED, "a backup shared in is not filed as media");

        // 7. the weekly reminder
        long W = BackupSchedule.WEEK_MS, D = BackupSchedule.DAY_MS;
        check(!BackupSchedule.due(true, made, made - 6 * D, 0, 0), "no reminder before a week since the last backup");
        check(BackupSchedule.due(true, made, made - W, 0, 0), "a reminder a week after the last backup");
        check(!BackupSchedule.due(false, made, made - 3 * W, 0, 0), "never with the reminder off");
        check(!BackupSchedule.due(true, made, made - 3 * W, 0, made - D / 2), "at most once a day");
        check(BackupSchedule.due(true, made, 0, made - W, 0) && !BackupSchedule.due(true, made, 0, made - D, 0),
                "with no backup yet, a week after Joy Creator first saw the folder");
        check(!BackupSchedule.due(true, made, 0, 0, 0), "not before it knows when the folder was first seen");

        System.out.println("FolderBackupTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
