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

    /** Every file and what it says, whatever id new work was given. */
    private static void said(File dir, String at, java.util.Map<String, String> out) throws IOException {
        for (File f : dir.listFiles()) {
            String rel = at + f.getName();
            if (rel.equals(".joycreator")) continue;
            if (f.isDirectory()) said(f, rel + "/", out);
            else if (rel.endsWith(".joybrush")) out.put(rel, entry(Files.readAllBytes(f.toPath()), "document.json").replaceAll("\"id\"\\s*:\\s*\"(?!draw-9)[^\"]*\"", "new"));
            else out.put(rel, new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).replaceAll("\"id\"\\s*:\\s*\"(?!p-1\")[^\"]*\"", "new"));
        }
    }

    /** A folder on a phone that closes the app at one of its steps: nothing more reaches the disk, and nobody tidies up. */
    private static final class Dying implements JoyFs {
        static final class Closed extends Error { }
        private final JoyFs fs;
        private int left;
        Dying(JoyFs fs, int steps) { this.fs = fs; left = steps; }
        private void step() { if (left-- <= 0) { left = 0; throw new Closed(); } }
        @Override public List<Entry> list(String d) throws IOException { if (left <= 0) step(); return fs.list(d); }
        @Override public Entry stat(String r) throws IOException { if (left <= 0) step(); return fs.stat(r); }
        @Override public InputStream open(String r) throws IOException { if (left <= 0) step(); return fs.open(r); }
        @Override public boolean rename(String r, String n) throws IOException { step(); return fs.rename(r, n); }
        @Override public boolean move(String r, String p) throws IOException { step(); return fs.move(r, p); }
        @Override public void mkdirs(String d) throws IOException { step(); fs.mkdirs(d); }
        @Override public boolean delete(String r) throws IOException { step(); return fs.delete(r); }
        @Override public java.io.OutputStream create(String r) throws IOException {
            step();
            java.io.OutputStream to = fs.create(r);
            return new java.io.OutputStream() {
                @Override public void write(int b) throws IOException { step(); to.write(b); }
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    if (left <= 0) step();
                    to.write(b, off, len / 2);
                    to.flush();
                    step();
                    to.write(b, off + len / 2, len - len / 2);
                }
                @Override public void close() throws IOException { to.close(); if (left <= 0) step(); }
            };
        }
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

    private static byte[] pack(File root, long made) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        FolderBackup.write(new FileJoyFs(root), FolderBackup.survey(new FileJoyFs(root), made), b, null);
        return b.toByteArray();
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

    private static byte[] drawing(String id, String layer) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            byte[] type = "application/x-joybrush".getBytes(StandardCharsets.UTF_8);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(type);
            ZipEntry m = new ZipEntry("mimetype");
            m.setMethod(ZipEntry.STORED); m.setSize(type.length); m.setCompressedSize(type.length); m.setCrc(crc.getValue());
            z.putNextEntry(m); z.write(type); z.closeEntry();
            z.putNextEntry(new ZipEntry("document.json"));
            z.write(("{\"id\":\"" + id + "\",\"layers\":[{\"id\":\"" + layer + "\"}]}").getBytes(StandardCharsets.UTF_8)); z.closeEntry();
        }
        return b.toByteArray();
    }

    private static String entry(byte[] zip, String name) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) if (e.getName().equals(name)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = z.read(buf)) > 0) o.write(buf, 0, n);
                return new String(o.toByteArray(), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static FolderBackup.Result restore(File into, byte[] zip) throws IOException {
        FileJoyFs fs = new FileJoyFs(into);
        JoyFolder jf = JoyFolder.open(fs);
        FolderBackup.Contents c = FolderBackup.readContents(new ByteArrayInputStream(zip));
        if (c == null) return null;
        FolderBackup.Plan plan = FolderBackup.plan(fs, c);
        return FolderBackup.restore(jf, plan, () -> new ByteArrayInputStream(zip), null);
    }

    /** Where {@code what} stands in the backup's bytes, counted from {@code from}. */
    private static int find(byte[] in, String what, int from) {
        byte[] w = what.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (int i = from; i + w.length <= in.length; i++) {
            int k = 0;
            while (k < w.length && in[i + k] == w[k]) k++;
            if (k == w.length) return i;
        }
        return -1;
    }

    /** EDGE-b: a damaged place loses the file it is in and no other, and says so. */
    private static void damaged() throws Exception {
        java.util.Random rnd = new java.util.Random(7);
        File was = java.nio.file.Files.createTempDirectory("joydam").toFile();
        for (String n : new String[]{"Clips/a.txt", "Clips/b.txt", "Clips/c.txt", "Clips/d.txt"}) {
            StringBuilder b = new StringBuilder(n + "\n");
            for (int i = 0; i < 40000; i++) b.append((char) (32 + rnd.nextInt(90)));
            put(was, n, b.toString(), 1_700_000_000_000L);
        }
        byte[] zip = backup(was, 1_800_000_000_000L);
        String[] hits = {"its words", "its start", "cut short"};
        for (int h = 0; h < 3; h++) {
            byte[] bad = zip.clone();
            int names = find(zip, "Clips/a.txt", 0);
            int b = -1;
            // the file's own header, not the list at the front (which is packed) or the one at the end
            for (int at = find(zip, "Clips/b.txt", 0); at >= 0 && b < 0; at = find(zip, "Clips/b.txt", at + 1)) if (zip[at - 30] == 'P' && zip[at - 28] == 3) b = at;
            check(names > 0 && b > names, "damage " + hits[h] + ": the file is found in the backup");
            if (h == 0) for (int i = 0; i < 64; i++) bad[b + 9000 + i] ^= 0x5a;
            if (h == 1) for (int i = 4; i < 26; i++) bad[b - 30 + i] = (byte) 0xff;
            if (h == 2) bad = java.util.Arrays.copyOf(bad, b + 9000);
            File into = java.nio.file.Files.createTempDirectory("joydamto").toFile();
            FolderBackup.Result r;
            try {
                r = restore(into, bad);
            } catch (IOException e) {
                check(false, "damage " + hits[h] + ": the restore went on (" + e + ")");
                continue;
            }
            boolean a1 = new File(into, "Clips/a.txt").length() == new File(was, "Clips/a.txt").length();
            boolean c1 = java.util.Arrays.equals(read(into, "Clips/c.txt"), read(was, "Clips/c.txt"));
            boolean d1 = java.util.Arrays.equals(read(into, "Clips/d.txt"), read(was, "Clips/d.txt"));
            check(a1 && !new File(into, "Clips/b.txt").exists(), "damage " + hits[h] + ": the file before it is back, the damaged one is not left half-written");
            if (h < 2) check(c1 && d1, "damage " + hits[h] + ": the files after it are back, whole");
            check(r.lost.contains("Clips/b.txt") && r.lost.size() == (h < 2 ? 1 : 3), "damage " + hits[h] + ": what is lost is named " + r.lost);
        }
    }

    private static byte[] read(File root, String rel) throws IOException {
        File f = new File(root, rel);
        return f.isFile() ? java.nio.file.Files.readAllBytes(f.toPath()) : new byte[0];
    }

    public static void main(String[] args) throws Exception {
        damaged();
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
        check(plan != null && plan.count(FolderBackup.Action.BESIDE) == 2
                && plan.count(FolderBackup.Action.SAME) == 1, "the plan: both that differ come back beside, whichever is newer; one is the same");
        JoyFolder liveJf = JoyFolder.open(new FileJoyFs(live));   // opening may write the roles file itself
        String rolesBefore = text(live, ".joycreator/folders.json");
        FolderBackup.Result r3 = plan == null ? null : FolderBackup.restore(liveJf, plan, () -> new ByteArrayInputStream(zip), null);
        check(r3 != null, "the restore ran");
        check("dino painted on after the backup".equals(text(live, "Dino.joybrush")), "a file newer here is not touched");
        check("{\"name\":\"Promo\",\"old\":1}".equals(text(live, "Promo.joyproject")), "a file older here is not replaced either");
        String stamp = ReadableNames.stamp(made, TimeZone.getDefault());
        check("dino drawing".equals(text(live, "Dino (backup " + stamp + ").joybrush")), "the backup's drawing comes back beside the newer one here");
        String beside = "Promo (backup " + ReadableNames.stamp(made, TimeZone.getDefault()) + ").joyproject";
        check(text(live, beside) != null, "the backup's newer copy comes back beside it as " + beside);
        check(rolesBefore != null && !rolesBefore.equals("{roles}") && rolesBefore.equals(text(live, ".joycreator/folders.json")), "the folder's own files are only ever added when missing");
        check("made since".equals(text(live, "Mine.joybrush")), "work made since the backup stays");
        check("clip bytes".equals(text(live, "Assets/clip.mp4")), "a missing file comes back");

        FolderBackup.Contents again = FolderBackup.readContents(new ByteArrayInputStream(zip));
        FolderBackup.Plan p5 = again == null ? null : FolderBackup.plan(new FileJoyFs(live), again);
        check(p5 != null && p5.count(FolderBackup.Action.BESIDE) == 0 && p5.count(FolderBackup.Action.ADD) == 0,
                "restoring the same backup twice does not pile up copies");

        // 3a. BAK-2: files moved or renamed since the backup are here, only elsewhere
        File old = tmp("before"), tidy = tmp("tidied");
        put(old, "clip.mp4", "the same film", T0);
        put(old, "logo.png", "one logo", T0);
        put(old, "Client A/logo.png", "one logo", T0);
        put(old, "Promo.joyproject", "{\"id\":\"p-1\",\"name\":\"Promo\",\"v\":1}", T0);
        Files.write(new File(old, "Dino.joybrush").toPath(), drawing("draw-9", "layer-1"));
        put(tidy, "Films/holiday.mp4", "the same film", T0 + 5000);              // moved and renamed
        put(tidy, "logo.png", "one logo", T0);                                    // the other one was deleted
        put(tidy, "Client B/Launch.joyproject", "{\"id\":\"p-1\",\"name\":\"Launch\",\"v\":2}", T0 + 5000);   // renamed and worked on
        new File(tidy, "Client B").mkdirs();
        Files.write(new File(tidy, "Client B/Rex.joybrush").toPath(), drawing("draw-9", "layer-2"));
        byte[] tz = pack(old, T0 + 1000);
        for (int go = 0; go < 2; go++) {
            FolderBackup.restore(JoyFolder.open(new FileJoyFs(tidy)), FolderBackup.plan(new FileJoyFs(tidy),
                    FolderBackup.readContents(new ByteArrayInputStream(tz))), () -> new ByteArrayInputStream(tz), null);
        }
        String ts = ReadableNames.stamp(T0 + 1000, TimeZone.getDefault());
        check(text(tidy, "clip.mp4") == null, "a film moved since the backup is not brought back a second time");
        check("one logo".equals(text(tidy, "Client A/logo.png")), "one of two alike, deleted since, does come back");
        String pb = text(tidy, "Promo (backup " + ts + ").joyproject");
        check(text(tidy, "Promo.joyproject") == null && pb != null && pb.contains("\"v\": 1") && !pb.contains("p-1"),
                "a project renamed since: the backup's comes back as a project of its own, or no list would show it");
        check(text(tidy, "Dino.joybrush") == null && new File(tidy, "Dino (backup " + ts + ").joybrush").isFile(), "a drawing renamed since, the same");
        check(text(tidy, "Client B/Launch.joyproject").contains("p-1"), "the renamed one is as it was");
        check(new File(tidy, "").list().length == 6 + (new File(tidy, ".joycreator").exists() ? 1 : 0), "and a second restore adds nothing: " + java.util.Arrays.toString(tidy.list()));

        // closed in the middle of a file: what is left of the writing holds all of it, but it is not the file (12-23)
        File half = tmp("half");
        new File(half, "Client A").mkdirs();
        put(half, "Client A/logo.png.joytmp", "one logo", T0 + 5000);
        put(half, "clip.mp4.joyold", "the same film", T0 + 5000);
        FolderBackup.restore(JoyFolder.open(new FileJoyFs(half)), FolderBackup.plan(new FileJoyFs(half),
                FolderBackup.readContents(new ByteArrayInputStream(tz))), () -> new ByteArrayInputStream(tz), null);
        check("one logo".equals(text(half, "Client A/logo.png")) && "the same film".equals(text(half, "clip.mp4")),
                "a restore cut off while writing a file brings that file back the next time");

        // closed at any moment at all, twice over, then let finish: the same folder as a restore nobody touched
        java.util.Map<String, String> whole = new java.util.TreeMap<>();
        int steps = 0;
        String wrong = null;
        for (int n = -1; n < 4000; n++) {
            File at = tmp("cut" + n);
            put(at, "Films/holiday.mp4", "the same film", T0 + 5000);
            put(at, "Client B/Launch.joyproject", "{\"id\":\"p-1\",\"name\":\"Launch\",\"v\":2}", T0 + 5000);
            put(at, "logo.png", "a newer logo", T0 + 5000);
            Files.write(new File(at, "Dino.joybrush").toPath(), drawing("draw-9", "layer-2"));
            boolean cut = false;
            for (int go = 0; go < (n < 0 ? 1 : 3); go++) {
                Dying fs = new Dying(new FileJoyFs(at), n < 0 || go == 2 ? Integer.MAX_VALUE : n);
                try {
                    FolderBackup.restore(JoyFolder.open(fs), FolderBackup.plan(fs, FolderBackup.readContents(new ByteArrayInputStream(tz))),
                            () -> new ByteArrayInputStream(tz), null);
                } catch (Dying.Closed closed) {
                    cut = true;
                }
            }
            JoyFolder.open(new FileJoyFs(at));
            java.util.Map<String, String> got = new java.util.TreeMap<>();
            said(at, "", got);
            if (n < 0) whole = got;
            else if (!cut) break;
            else {
                steps++;
                if (!whole.equals(got) && wrong == null) wrong = "closed at step " + n + ": " + got + " not " + whole;
            }
        }
        check(steps > 12 && wrong == null, "a restore closed at any of its " + steps + " steps, and again, ends as one nobody closed" + (wrong == null ? "" : ": " + wrong));

        // 3b. work beside gets an id of its own, or no list shows it (edge hunt 12-22)
        File was = tmp("ids"), phone = tmp("newphone");
        put(was, "Untitled.joyproject", "{\"id\":\"same-id\",\"name\":\"Untitled\",\"timeline\":{\"clips\":[{\"id\":\"c1\"}]}}", T0);
        put(phone, "Untitled.joyproject", "{\"id\":\"same-id\",\"name\":\"Untitled\",\"edited\":true}", made + 9000);
        Files.write(new File(was, "Drawing 1.joybrush").toPath(), drawing("draw-1", "layer-7"));
        Files.write(new File(phone, "Drawing 1.joybrush").toPath(), drawing("draw-1", "other"));
        put(was, "Rec 12:30.txt".replace(':', File.separatorChar == '\\' ? '.' : ':'), "a name with a colon", T0);
        restore(phone, backup(was, made));
        String pj = text(phone, "Untitled (backup " + stamp + ").joyproject");
        com.google.gson.JsonObject po = pj == null ? null : com.google.gson.JsonParser.parseString(pj).getAsJsonObject();
        check(po != null && !"same-id".equals(po.get("id").getAsString()) && ("Untitled (backup " + stamp + ")").equals(po.get("name").getAsString())
                && pj.contains("\"c1\""), "a project beside yours is a project of its own, named by its date, its clips as they were");
        File dj = new File(phone, "Drawing 1 (backup " + stamp + ").joybrush");
        String inside = dj.isFile() ? entry(Files.readAllBytes(dj.toPath()), "document.json") : null;
        check(inside != null && !inside.contains("draw-1") && inside.contains("\"id\":\"layer-7\""), "a drawing beside yours has its own id, its layers as they were " + inside);
        check(dj.isFile() && new String(Files.readAllBytes(dj.toPath()), StandardCharsets.ISO_8859_1).indexOf("mimetypeapplication/x-joybrush") == 30,
                "and still starts with its plain type mark, as Joy Brush writes it");
        check(text(phone, "Untitled.joyproject").contains("edited"), "yours is as it was");
        check(FolderBackup.safe("Meetings/Rec 12:30.m4a") && !FolderBackup.safe("a/../b"), "a name with a colon is backed up; a climbing path is not");

        // 3c. Move: the folder's own file is never the one removed (edge hunt 12-22)
        String root = "/storage/emulated/0/Documents/Joy Creator", own = root + "/Clips/big.mp4";
        check(!MoveRule.mayRemove(own, own, root, false), "Move: the original IS the folder's file: kept");
        check(!MoveRule.mayRemove("/sdcard/Documents/joy creator/Clips/BIG.mp4", own, root, false), "Move: the same file by another spelling: kept");
        check(!MoveRule.mayRemove(own, root + "/Imports/big.mp4", root, true), "Move: another file of the folder: kept");
        check(!MoveRule.mayRemove(null, own, root, false), "Move: nobody says where it is, and the copy was there before: kept");
        check(MoveRule.mayRemove("/storage/emulated/0/DCIM/big.mp4", own, root, false), "Move: a real second one in the camera folder goes");
        check(MoveRule.mayRemove(null, own, root, true), "Move: copied just now from an app that does not say where: goes");
        check(MoveRule.mayRemove(root + " old/big.mp4", own, root, true), "Move: a folder whose name only starts the same is outside");

        // 4. a file that appears after the plan was made is not written over
        File race = tmp("race");
        FolderBackup.Contents c4 = FolderBackup.readContents(new ByteArrayInputStream(zip));
        FolderBackup.Plan p4 = c4 == null ? null : FolderBackup.plan(new FileJoyFs(race), c4);
        put(race, "Dino.joybrush", "drawn while the restore waited", made + 5000);
        if (p4 != null) FolderBackup.restore(JoyFolder.open(new FileJoyFs(race)), p4, () -> new ByteArrayInputStream(zip), null);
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
