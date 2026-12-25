import com.fadcam.joyfolder.SpaceParts;
import com.fadcam.joyfolder.ConsolidatePlan;
import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.Fingerprint;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyPack;
import com.fadcam.joyfolder.PackFolders;
import com.fadcam.joyfolder.PackManager;
import com.fadcam.joyfolder.SpaceErrors;
import com.fadcam.joyfolder.TrashBatch;
import com.fadcam.joyfolder.FolderRoles;
import com.fadcam.joyfolder.HalfRename;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.ShareInCopy;
import com.fadcam.joyfolder.ShareInRoute;
import com.fadcam.joyfolder.Suggestions;
import com.fadcam.joyfolder.UsageMap;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;

/**
 * Tests for the Joy Creator folder core (studiokit/src/main/java/com/fadcam/joyfolder).
 * Plain Java, no Gradle: see run.sh. Every test runs against a real temporary folder.
 */
public final class JoyFolderTests {

    private static int passed, failed;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    // 2026-10-13 14:32:00 UTC
    private static final long T = 1791901920000L;

    static void indexScanFresh() throws Exception {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        com.fadcam.joyfolder.FolderIndex fresh = new com.fadcam.joyfolder.FolderIndex();
        check(!fresh.scannedWithin(60_000L), "a new index has not been scanned");
        jf.index.scan(fs);
        check(jf.index.scannedWithin(60_000L), "fresh within a minute of a scan");
        check(!jf.index.scannedWithin(0L), "not fresh for a zero window");
    }

    public static void main(String[] args) throws Exception {
        run("space: every part is seen, the bar is full and never wider, small ones too (films and space)", JoyFolderTests::spaceBar);
        run("space: which part a file is, and how long can still be filmed", JoyFolderTests::spaceWords);
        run("index: a whole-folder scan is fresh right after it, and not before the first (LIB-trash one walk)", JoyFolderTests::indexScanFresh);
        run("index: a clip another app took out is copied again, a moved one is found, one look a folder (JF-gone)", JoyFolderTests::indexGone);
        run("index: a subfolder deleted during the read is gone, the rest is read; one listing a folder (LIB-MESS)", JoyFolderTests::indexFolderGoes);
        run("trash: a full phone still trashes and remembers the folder (LIB-MESS)", JoyFolderTests::trashFullDisk);
        run("trash: a full phone, then the app closed: still knows the folder (LIB-MESS)", JoyFolderTests::trashFullDiskThenClosed);
        run("trash: the first thing ever trashed, on a full phone (LIB-MESS)", JoyFolderTests::trashFirstOnFullDisk);
        run("names: put back, moved and undone under the very same name, however long or odd (LIB-HUNT)", JoyFolderTests::exactNames);
        run("names: a name made only of signs keeps its ending; the same name typed untidily is no change (LIB-HUNT)", JoyFolderTests::namesOfSigns);
        run("trash: put back when its folder is gone, or something else has the folder's name (LIB-HUNT)", JoyFolderTests::restoreFolderGone);
        run("trash: a put back that stops half way leaves it in Trash under its own entry (LIB-HUNT)", JoyFolderTests::restoreHalfWay);
        run("trash: 300 files out of 2,000 and back, without listing the folder for each (LIB-HUNT)", JoyFolderTests::trashManyLooks);
        run("trash: many at once, some gone, one refused, folder lost half way: every file is in one place (LIB-HUNT)", JoyFolderTests::trashManyTrouble);
        run("kill: a rename or move cut short is found by its contents, never mistaken for a twin (LIB-KILL)", JoyFolderTests::killedRename);
        run("kill: a change of capitals cut short goes back to its own name (LIB-KILL)", JoyFolderTests::killedCapitals);
        run("kill: a half copy in a folder not in the index yet is cleared, whole files stay (LIB-KILL)", JoyFolderTests::killedShare);
        run("names: illegal characters, dots, length", JoyFolderTests::namesSanitize);
        run("names: code-like detection", JoyFolderTests::namesCodeLike);
        run("names: share-in and recordings", JoyFolderTests::namesShareIn);
        run("names: unique ignores case", JoyFolderTests::namesUnique);
        run("kinds: endings and bases", JoyFolderTests::kinds);
        run("packs: manifest, sockets, unknown kept, unsafe paths refused", JoyFolderTests::packs);
        run("pack manager: update replaces the folder, old one to Recently Deleted, one undo step", JoyFolderTests::packUpdate);
        run("packs: installed shelf by socket, order, missing files, later levels", JoyFolderTests::packShelf);
        run("pack manager: list, remove to Trash and put back, update wording, only pack folders", JoyFolderTests::packManager);
        run("pack folders: the contract (names, safe paths, homes, hidden staging)", JoyFolderTests::packFolders);
        run("large share-in: progress, no half file on failure, plain out-of-space words", JoyFolderTests::largeShareIn);
        run("share-in: an empty file is said, and nothing is kept", JoyFolderTests::shareEmpty);
        run("share-in: no size given: the same file twice is kept once", JoyFolderTests::shareNoSize);
        run("share-in: the size given is wrong", JoyFolderTests::shareWrongSize);
        run("share-in: no name, no type or the wrong type: named by what is in it", JoyFolderTests::shareNamedByBytes);
        run("share-in: permission taken back part way", JoyFolderTests::shareTakenBack);
        run("share-in: a name read off a link", JoyFolderTests::shareLinkNames);
        run("space: move unused to Trash (stale use, partial failure, plain summary)", JoyFolderTests::trashBatch);
        run("atomic write: two handles on one folder writing the same file never fail (index.json)", JoyFolderTests::twoWritersOneFile);
        run("placement: the three rules", JoyFolderTests::placement);
        run("share-in routes: drawings, looks, packs, media unchanged", JoyFolderTests::shareInRoutes);
        run("share-in homes: drawing at the top, look in Supplies/Looks, clash gets a number", JoyFolderTests::shareInHomes);
        run("roles: adopt by name, drop when gone", JoyFolderTests::roles);
        run("fingerprint: content identity, sampling", JoyFolderTests::fingerprint);
        run("index: hidden skipped, moved file found again", JoyFolderTests::index);
        run("index: plugin folder is one item", JoyFolderTests::indexPlugin);
        run("atomic write and crash recovery", JoyFolderTests::atomic);
        run("trash: trash, restore, clash, expiry", JoyFolderTests::trash);
        run("trash: listing newest first, empty", JoyFolderTests::trashList);
        run("consolidate: box, exports, shared, recordings", JoyFolderTests::consolidate);
        run("consolidate: leave shared, name clashes", JoyFolderTests::consolidateClash);
        run("consolidate: gathering twice never nests", JoyFolderTests::consolidateTwice);
        run("usage: unused and shared", JoyFolderTests::usage);
        run("suggestions: earned folders", JoyFolderTests::suggestions);
        run("suggestions: never for the main work (half or more)", JoyFolderTests::suggestionsNotForMainWork);
        run("suggestions: recordings known by name, moved into Recordings", JoyFolderTests::suggestionsByName);
        run("folder: prepareDir and addFile", JoyFolderTests::prepareAndAdd);
        run("atomic write from a stream", JoyFolderTests::atomicFromStream);
        run("crash recovery reaches subfolders", JoyFolderTests::atomicInSubfolder);
        run("trash: a lost log is rebuilt from the Trash folder", JoyFolderTests::trashLogRebuilt);
        run("trash: an item whose log line was never written", JoyFolderTests::trashUnlisted);
        run("unused films: a damaged project still keeps the films it names", JoyFolderTests::damagedCopyNames);
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ── names ────────────────────────────────────────────────────────────

    static void namesSanitize() {
        eq("Lecture 3 part 2.mp4", ReadableNames.sanitize("Lecture 3: part/2.mp4").replace("  ", " "));
        eq("a b", ReadableNames.sanitize("a\tb"));
        eq("hidden", ReadableNames.sanitize("..hidden"));
        eq("trailing", ReadableNames.sanitize("trailing..."));
        eq("Untitled", ReadableNames.sanitize("  ?? "));
        String longName = ReadableNames.sanitize(repeat("x", 300) + ".brush.json");
        check(longName.length() <= 120, "long name capped: " + longName.length());
        check(longName.endsWith(".brush.json"), "ending kept when capped");
        String chinese = ReadableNames.sanitize(repeat("\u4F60", 110) + ".mp4");
        check((chinese + " 2.tmp").getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 255, "a long Chinese name fits a phone's 255 bytes");
        check(chinese.endsWith(".mp4"), "and keeps its ending");
        String faces = ReadableNames.sanitize("x" + repeat("\uD83D\uDE00", 90) + ".mp4");
        check(Character.isLowSurrogate(faces.charAt(faces.length() - 5)), "an emoji is never cut in half");
    }

    static void namesCodeLike() {
        for (String s : new String[]{"1000004521", "3f2a9c1e-7b2d-4c1a-9e8f-0a1b2c3d4e5f", "a1b2c3d4e5f6a7b8",
                "image", "IMAGE (3)", "download", "file_12", "untitled", "Xk29fj39Dk2lq0Pz7Ww1"}) {
            check(ReadableNames.looksCodeLike(s), "code-like: " + s);
        }
        for (String s : new String[]{"Dino walk", "IMG_20261013_143200", "Screenshot_20261013-143200",
                "Intro music", "PXL_20261013_143200123", "My cat"}) {
            check(!ReadableNames.looksCodeLike(s), "human: " + s);
        }
    }

    static void namesShareIn() {
        eq("From ChatGPT 2026-10-13 14.32.png", ReadableNames.forShareIn("1000004521.png", "ChatGPT", T, UTC, null));
        eq("Shared 2026-10-13 14.32.png", ReadableNames.forShareIn("image", null, T, UTC, ".png"));
        eq("My cat.jpg", ReadableNames.forShareIn("My cat.jpg", "Gallery", T, UTC, ".jpg"));
        eq("Soft pencil.brush.json", ReadableNames.forShareIn("Soft pencil.brush.json", "Drive", T, UTC, null));
        eq("Screen recording 2026-10-13 14.32.mp4", ReadableNames.recording("Screen recording", T, UTC, ".mp4"));
    }

    static void namesUnique() {
        Set<String> taken = new HashSet<>(Arrays.asList("photo.jpg", "photo 2.jpg", "soft pencil.brush.json"));
        eq("Photo 3.jpg", ReadableNames.unique(taken, "Photo.jpg"));   // keeps the case the user typed
        eq("Soft pencil 2.brush.json", ReadableNames.unique(taken, "Soft pencil.brush.json"));
        eq("new.png", ReadableNames.unique(taken, "new.png"));
    }

    static void packs() {
        JoyPack p = JoyPack.parse("{\"format\":\"joy.pack/1\",\"id\":\"someone.neon\",\"name\":\"Neon nights\","
                + "\"author\":\"Someone\",\"version\":\"2.1\",\"needs\":\"1\",\"contents\":["
                + "{\"socket\":\"text-look\",\"file\":\"looks/Pink tube.text.json\"},"
                + "{\"socket\":\"Font\",\"file\":\"fonts/tube.ttf\"},"
                + "{\"socket\":\"hologram-room\",\"file\":\"later/thing.json\"},"
                + "{\"socket\":\"brush\"}]}");
        eq("someone.neon", p.id);
        eq("Neon nights", p.name);
        eq(3, p.contents.size());   // the entry with no file is skipped
        eq(1, p.of("text-look").size());
        eq(1, p.of("font").size());   // sockets are matched without regard to case
        eq(1, p.waiting().size());    // a socket this app does not know is kept, and waits
        eq("hologram-room", p.waiting().get(0).socket);
        check(p.usable() && !p.held, "level 1 is usable, not held");
        check(!JoyPack.parse("{\"id\":\"x\",\"needs\":\"7\"}").usable(), "a pack for a later app waits");
        check(JoyPack.parse("{\"id\":\"x\",\"held\":true}").held, "a held built-in pack is held");
        eq("x", JoyPack.parse("{\"id\":\"x\"}").name);   // no name: its id
        for (String bad : new String[]{"../evil.txt", "a/../../b", "/etc/x", "C:/x"}) {
            boolean refused = false;
            try {
                JoyPack.parse("{\"id\":\"x\",\"contents\":[{\"socket\":\"brush\",\"file\":\"" + bad + "\"}]}");
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            check(refused, "a file path out of the pack is refused: " + bad);
        }
        for (String bad : new String[]{"[]", "not json", "{\"name\":\"no id\"}"}) {
            boolean refused = false;
            try {
                JoyPack.parse(bad);
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            check(refused, "not a manifest: " + bad);
        }
    }

    /** The pack folder contract (PACK-1 / FILE-1): where a pack and its files live, and what is never a pack. */
    static void packFolders() {
        eq("Supplies/Packs", PackFolders.DIR);
        eq("Supplies/Packs/Film titles", PackFolders.packDir("Film titles"));
        // readable, safe, never empty
        eq("Neon nights", PackFolders.folderName("Neon nights"));
        eq("Pack", PackFolders.folderName(""));
        eq("Pack", PackFolders.folderName(null));
        eq("Pack", PackFolders.folderName("..."));
        check(!PackFolders.folderName("a/b:c*d").contains("/") && !PackFolders.folderName("a/b:c*d").contains(":"),
                "illegal characters are taken out of a pack folder's name");
        check(!PackFolders.folderName(".hidden pack").startsWith("."), "a pack folder never starts with a dot");

        // what is a pack folder and what is hidden work
        check(PackFolders.isPackFolderName("Film titles"), "a readable folder may be a pack");
        check(!PackFolders.isPackFolderName(".Film titles.installing"), "a dot folder is staging, not a pack");
        check(!PackFolders.isPackFolderName(".Film titles.replaced"), "the set-aside folder is not a pack");
        check(!PackFolders.isPackFolderName("Film titles.installing"), "an installing folder is not a pack even without the dot");
        check(!PackFolders.isPackFolderName(""), "empty is not a pack");

        // a pack's own files stay inside its folder
        String dir = PackFolders.packDir("Film titles");
        eq("Supplies/Packs/Film titles/looks/Dark Steel.text.json", PackFolders.entryPath(dir, "looks/Dark Steel.text.json"));
        eq("Supplies/Packs/Film titles/looks/a.text.json", PackFolders.entryPath(dir, "./looks//a.text.json"));
        eq("Supplies/Packs/Film titles/fonts/x.ttf", PackFolders.entryPath(dir, "fonts\\x.ttf"));
        for (String bad : new String[]{"../evil.txt", "a/../../b", "/etc/x", "C:/x", "", "  ", "..", "looks/../../x"}) {
            check(PackFolders.entryPath(dir, bad) == null, "refused: '" + bad + "'");
        }
        check(PackFolders.entryPath(dir, null) == null && PackFolders.entryPath(null, "a") == null, "null in, null out");
        // the same rule JoyPack uses when it reads a manifest
        for (String ok : new String[]{"looks/a.text.json", "cover.png"}) {
            check(PackFolders.entryPath(dir, ok) != null, "allowed: " + ok);
        }

        // the person's own copy goes where the rest of Supplies keeps that kind; the pack never overwrites it
        eq("Supplies/Looks", PackFolders.homeFor("text-look"));
        eq("Supplies/Looks", PackFolders.homeFor("vis-look"));
        eq("Supplies/Looks", PackFolders.homeFor("vis-part"));
        eq("Supplies/Looks", PackFolders.homeFor("grade"));
        eq("Supplies/Looks", PackFolders.homeFor("caption-style"));
        eq("Supplies/Brushes", PackFolders.homeFor("brush"));
        eq("Supplies/Papers", PackFolders.homeFor("paper"));
        eq("Supplies/Palettes", PackFolders.homeFor("palette"));
        eq("Supplies/Fonts", PackFolders.homeFor("font"));
        eq("Supplies/Fonts", PackFolders.homeFor("FONT"));      // matched without regard to case, like JoyPack
        check(PackFolders.homeFor("hologram-room") == null, "a socket this app does not know yet has no home (kept in the pack)");
        check(PackFolders.homeFor(null) == null, "null socket");
        // every socket JoyPack says it can use has a home, so no known kind is left homeless
        for (String socket : JoyPack.SOCKETS) check(PackFolders.homeFor(socket) != null, "known socket has a home: " + socket);

        // the file a shared pack is named
        eq("Film titles 1.0.joypack", PackFolders.shareFileName("Film titles", "1.0"));
        eq("Film titles.joypack", PackFolders.shareFileName("Film titles", ""));
        eq("Film titles.joypack", PackFolders.shareFileName("Film titles", null));
    }

    static void packManager() throws IOException {
        FileJoyFs fs = tempFs();
        eq(0, PackManager.list(fs).size());   // no packs folder at all
        write(fs, "Supplies/Packs/B pack/joypack.json", "{\"id\":\"b\",\"name\":\"B pack\",\"version\":\"1.2\",\"author\":\"Ann\",\"contents\":["
                + "{\"socket\":\"vis-look\",\"file\":\"Two.vis.json\"},{\"socket\":\"font\",\"file\":\"Tube.ttf\"},"
                + "{\"socket\":\"hologram\",\"file\":\"x.holo\"}]}");
        write(fs, "Supplies/Packs/B pack/Two.vis.json", "{}");
        write(fs, "Supplies/Packs/B pack/Tube.ttf", "font");
        write(fs, "Supplies/Packs/a pack/joypack.json", "{\"id\":\"a\",\"name\":\"A pack\",\"contents\":[]}");
        write(fs, "Supplies/Packs/Later/joypack.json", "{\"id\":\"l\",\"needs\":\"9\",\"contents\":[]}");
        write(fs, "Supplies/Packs/Broken/joypack.json", "not json");
        write(fs, "Supplies/Packs/.Staging.installing/joypack.json", "{\"id\":\"s\",\"name\":\"S\"}");
        write(fs, "Supplies/Packs/loose.vis.json", "{}");
        List<PackManager.Row> rows = PackManager.list(fs);
        eq(4, rows.size());   // a pack, B pack, Broken, Later: not the staging folder or the loose file
        eq("Supplies/Packs/a pack", rows.get(0).dir);   // folder order, ignoring case
        eq("Supplies/Packs/B pack", rows.get(1).dir);
        eq("B pack", rows.get(1).name());
        eq("1.2", rows.get(1).pack.version);
        eq(2, rows.get(1).usableItems);
        eq(1, rows.get(1).waitingItems);
        check(rows.get(1).state == PackManager.State.READY, "ready");
        check(rows.get(1).bytes > 4, "size counted");
        eq(3, rows.get(1).files);
        check(rows.get(3).state == PackManager.State.NEEDS_NEWER, "later level says so");
        check(rows.get(2).state == PackManager.State.UNREADABLE, "broken manifest still listed, so it can be removed");
        eq("Broken", rows.get(2).name());
        // what a pack holds, per kind, in one fixed order; a kind this app does not know is not counted here
        eq("{vis-look=1, font=1}", rows.get(1).holds().toString());
        eq("{}", rows.get(2).holds().toString());
        FileJoyFs fs2 = tempFs();
        write(fs2, "Supplies/Packs/Many/joypack.json", "{\"id\":\"m\",\"name\":\"Many\",\"cover\":\"art/cover.png\",\"contents\":["
                + "{\"socket\":\"font\",\"file\":\"a.ttf\"},{\"socket\":\"text-look\",\"file\":\"a.json\"},"
                + "{\"socket\":\"font\",\"file\":\"b.ttf\"},{\"socket\":\"grade\",\"file\":\"g.cube\"}]}");
        PackManager.Row many = null;
        for (PackManager.Row r : PackManager.list(fs2)) if (r.dir.endsWith("/Many")) many = r;
        eq("{text-look=1, font=2, grade=1}", many.holds().toString());
        eq("Supplies/Packs/Many/art/cover.png", many.coverPath());
        check(rows.get(1).coverPath() == null, "no cover, no preview");
        write(fs2, "Supplies/Packs/Sneaky/joypack.json", "{\"id\":\"sn\",\"name\":\"Sneaky\",\"cover\":\"../../x.png\",\"contents\":[]}");
        for (PackManager.Row r : PackManager.list(fs2)) if (r.dir.endsWith("/Sneaky")) check(r.coverPath() == null, "a cover that climbs out is ignored");

        // update wording
        JoyPack inc = JoyPack.parse("{\"id\":\"b\",\"name\":\"B pack\",\"version\":\"1.10\"}");
        check(PackManager.change(fs, inc) == PackManager.Change.UPDATE, "1.10 is newer than 1.2");
        eq("1.2", PackManager.installedVersion(fs, inc));
        check(PackManager.change(fs, JoyPack.parse("{\"id\":\"b\",\"version\":\"1.2\"}")) == PackManager.Change.SAME, "same");
        check(PackManager.change(fs, JoyPack.parse("{\"id\":\"b\",\"version\":\"1.1\"}")) == PackManager.Change.OLDER, "older");
        check(PackManager.change(fs, JoyPack.parse("{\"id\":\"zz\",\"version\":\"1\"}")) == PackManager.Change.NEW, "new");
        check(PackManager.compareVersions("2", "10") < 0 && PackManager.compareVersions("1.0", "1") == 0
                && PackManager.compareVersions("1.2", "1.2.1") < 0 && PackManager.compareVersions("", "1") < 0, "version order");

        // remove: to the usual Trash, with Put back; the person's own copies are never touched
        write(fs, "Supplies/Looks/Mine.text.json", "{}");
        JoyFolder jf = JoyFolder.open(fs);
        String trashed = PackManager.remove(jf, "Supplies/Packs/B pack", T);
        check(fs.stat("Supplies/Packs/B pack") == null, "pack folder gone from Packs");
        check(jf.trashed().contains(trashed), "it is in Trash");
        check(fs.stat("Supplies/Looks/Mine.text.json") != null, "the person's own copy stays");
        eq(3, PackManager.list(fs).size());
        eq("Supplies/Packs/B pack", PackManager.putBack(jf, trashed));
        check(fs.stat("Supplies/Packs/B pack/Two.vis.json") != null, "put back whole");
        eq(4, PackManager.list(fs).size());

        // only a pack folder directly inside Packs can be removed
        for (String bad : new String[]{"Supplies", "Supplies/Packs", "Supplies/Looks", "Supplies/Packs/B pack/x", "Supplies/Packs/loose.vis.json",
                "Supplies/Packs/.Staging.installing", "Supplies/Packs/../Looks", "Supplies/Packs/Nope", "", null}) {
            boolean refused = false;
            try {
                PackManager.remove(jf, bad, T);
            } catch (IOException e) {
                refused = true;
            }
            check(refused, "refused: " + bad);
        }
        check(fs.stat("Supplies/Looks/Mine.text.json") != null, "refusals changed nothing");
    }

    static java.util.Map<String, byte[]> packFiles(String id, String version, String... namesAndTexts) {
        java.util.Map<String, byte[]> m = new java.util.LinkedHashMap<>();
        m.put("joypack.json", ("{\"id\":\"" + id + "\",\"name\":\"B pack\",\"version\":\"" + version + "\",\"contents\":[]}")
                .getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i + 1 < namesAndTexts.length; i += 2) m.put(namesAndTexts[i], namesAndTexts[i + 1].getBytes(StandardCharsets.UTF_8));
        return m;
    }

    static void packUpdate() throws IOException {
        FileJoyFs fs = tempFs();
        write(fs, "Supplies/Packs/B pack/joypack.json", "{\"id\":\"b\",\"name\":\"B pack\",\"version\":\"1.0\",\"contents\":[]}");
        write(fs, "Supplies/Packs/B pack/old.vis.json", "old");
        write(fs, "Supplies/Packs/A pack/joypack.json", "{\"id\":\"a\",\"name\":\"A pack\",\"version\":\"1.0\",\"contents\":[]}");
        write(fs, "Supplies/Looks/Mine.text.json", "mine");
        JoyFolder jf = JoyFolder.open(fs);

        PackManager.Updated u = PackManager.update(jf, packFiles("b", "1.1", "new.vis.json", "new"), T);
        eq("Supplies/Packs/B pack", u.dir);
        eq("1.1", PackManager.list(fs).get(1).pack.version);
        check(fs.stat("Supplies/Packs/B pack/new.vis.json") != null, "new file in place");
        check(fs.stat("Supplies/Packs/B pack/old.vis.json") == null, "old file gone from the pack");
        check(jf.trashed().contains(u.trashName), "the old folder is in Recently Deleted");
        check(fs.stat("Supplies/Looks/Mine.text.json") != null, "the person's own copy is untouched");
        eq("1.0", PackManager.list(fs).get(0).pack.version);   // the other pack is untouched
        eq(2, PackManager.list(fs).size());
        check(fs.list("Supplies/Packs").size() == 2, "no staging or set-aside folder left behind");

        // one undo step brings the old version back whole
        eq("Supplies/Packs/B pack", PackManager.undoUpdate(jf, u));
        eq("1.0", PackManager.list(fs).get(1).pack.version);
        check(fs.stat("Supplies/Packs/B pack/old.vis.json") != null, "old file back");
        check(fs.stat("Supplies/Packs/B pack/new.vis.json") == null, "new file gone");
        check(!jf.trashed().contains(u.trashName), "old folder left Recently Deleted");
        eq(2, PackManager.list(fs).size());

        // a pack that is not installed, or no manifest, or an unsafe path: refused, nothing changed
        int inTrash = jf.trashed().size();   // the undone new version waits there too: nothing is ever lost
        for (java.util.Map<String, byte[]> bad : java.util.Arrays.asList(
                packFiles("zz", "2"), new java.util.LinkedHashMap<String, byte[]>(),
                packFiles("b", "2", "../escape.txt", "x"))) {
            boolean refused = false;
            try {
                PackManager.update(jf, bad, T);
            } catch (IOException e) {
                refused = true;
            }
            check(refused, "update refused");
        }
        check(fs.stat("Supplies/Packs/B pack/old.vis.json") != null && jf.trashed().size() == inTrash, "refusals changed nothing");
    }

    static void packShelf() throws IOException {
        FileJoyFs fs = tempFs();
        eq(0, com.fadcam.joyfolder.PackShelf.installed(fs, "vis-look").size());   // no packs folder at all
        write(fs, "Supplies/Packs/B pack/joypack.json", "{\"id\":\"b\",\"name\":\"B pack\",\"contents\":["
                + "{\"socket\":\"vis-look\",\"file\":\"looks/Two.vis.json\"},"
                + "{\"socket\":\"vis-look\",\"file\":\"looks/Gone.vis.json\"},"
                + "{\"socket\":\"font\",\"file\":\"fonts/Tube.ttf\"}]}");
        write(fs, "Supplies/Packs/B pack/looks/Two.vis.json", "{}");
        write(fs, "Supplies/Packs/B pack/fonts/Tube.ttf", "font");
        write(fs, "Supplies/Packs/a pack/joypack.json", "{\"id\":\"a\",\"name\":\"A pack\",\"contents\":["
                + "{\"socket\":\"vis-look\",\"file\":\"One.vis.json\"}]}");
        write(fs, "Supplies/Packs/a pack/One.vis.json", "{}");
        write(fs, "Supplies/Packs/Later/joypack.json", "{\"id\":\"l\",\"needs\":\"9\",\"contents\":["
                + "{\"socket\":\"vis-look\",\"file\":\"x.vis.json\"}]}");
        write(fs, "Supplies/Packs/Later/x.vis.json", "{}");
        write(fs, "Supplies/Packs/Broken/joypack.json", "not json");
        write(fs, "Supplies/Packs/No manifest/y.vis.json", "{}");
        write(fs, "Supplies/Packs/loose.vis.json", "{}");
        List<com.fadcam.joyfolder.PackShelf.Found> looks = com.fadcam.joyfolder.PackShelf.installed(fs, "vis-look");
        eq(2, looks.size());   // the missing file, the later level, the broken and manifest-less packs are left out
        eq("Supplies/Packs/a pack/One.vis.json", looks.get(0).rel);   // folder order, ignoring case
        eq("Supplies/Packs/B pack/looks/Two.vis.json", looks.get(1).rel);
        eq("B pack", looks.get(1).pack.name);
        eq("Supplies/Packs/B pack", looks.get(1).packDir);
        eq("Two", looks.get(1).label());
        List<com.fadcam.joyfolder.PackShelf.Found> both = com.fadcam.joyfolder.PackShelf.installed(fs,
                new HashSet<>(Arrays.asList("vis-look", "font")));
        eq(3, both.size());
        eq("Tube", both.get(2).label());
        check(com.fadcam.joyfolder.PackShelf.manifest(fs, "Supplies/Packs/Broken") == null, "a broken manifest reads as none");
    }

    static void kinds() {
        eq(FileKind.BRUSH, FileKind.of("Soft pencil.brush.json"));
        eq(FileKind.DOCUMENT, FileKind.of("notes.json"));
        eq(FileKind.SPRITE_SHEET, FileKind.of("Star guy.sprite.json"));
        eq(FileKind.LOOK, FileKind.of("Teal orange.CUBE"));
        eq(FileKind.LOOK, FileKind.of("Sound City.vis.json"));   // a VisLab look
        eq(FileKind.LOOK, FileKind.of("Fire Aurora.vispart.json"));   // a VisLab part, beside the looks
        eq(FileKind.LOOK, FileKind.of("Dust.text.json"));   // a TextLab look
        eq("Dust", FileKind.baseOf("Dust.text.json"));
        eq(FileKind.IMAGE, FileKind.of("Dust.5x4.sprite.png"));   // its moving preview is a picture
        com.fadcam.joyfolder.SheetName n = com.fadcam.joyfolder.SheetName.parse("My Title 2.5x4.sprite.png");
        check(n != null && n.base.equals("My Title 2") && n.cols == 5 && n.rows == 4 && n.frames() == 20, "sheet grid read from its name");
        check(com.fadcam.joyfolder.SheetName.parse("Dust.png") == null, "a plain picture is not a sheet");
        com.fadcam.joyfolder.SheetName w = com.fadcam.joyfolder.SheetName.parse("Dust.5x4.sprite.WEBP");
        check(w != null && w.cols == 5 && w.rows == 4 && w.ext.equals("webp") && w.base.equals("Dust"), "a WebP sheet");
        eq("png", com.fadcam.joyfolder.SheetName.parse("Dust.5x4.sprite.png").ext);
        eq("Dust.5x4.sprite.webp", com.fadcam.joyfolder.SheetName.of("Dust", 5, 4, "webp"));
        eq("Dust.5x4.sprite.png", com.fadcam.joyfolder.SheetName.of("Dust", 5, 4));
        check(com.fadcam.joyfolder.SheetName.parse("Dust.5x4.sprite.jpg") == null, "only PNG and WebP sheets");
        check(com.fadcam.joyfolder.SheetName.parse("Dust.0x4.sprite.png") == null, "an empty grid is not a sheet");
        check(com.fadcam.joyfolder.SheetName.parse("Star guy.sprite.json") == null, "a Sprite Lab sheet file is not a moving picture");
        eq("Dust.5x4.sprite.png", com.fadcam.joyfolder.SheetName.of("Dust", 5, 4));
        eq(FileKind.PROJECT, FileKind.of("Lecture 3.joyproject"));
        eq(FileKind.VIDEO, FileKind.of("Take 1.MP4"));
        eq(FileKind.OTHER, FileKind.of("README"));
        eq(FileKind.OTHER, FileKind.of(".json"));
        eq("Soft pencil", FileKind.baseOf("Soft pencil.brush.json"));
        eq(".brush.json", FileKind.endingOf("Soft pencil.brush.json"));
        eq("Lecture 3 720p", FileKind.baseOf("Lecture 3 720p.mp4"));
        eq("Brushes", FileKind.BRUSH.suppliesFolder);
    }

    // ── placement ────────────────────────────────────────────────────────

    static void placement() {
        FolderRoles none = new FolderRoles();
        // Rule 1: belongs to a work -> where the work lives.
        eq("", dir(Placement.What.SHARE_IN, "Lecture 3.joyproject", none));
        eq("Client A", dir(Placement.What.SHARE_IN, "Client A/Promo.joyproject", none));
        eq("Client A", dir(Placement.What.IMPORT, "Client A/Promo.joyproject", none));
        eq("Client A", dir(Placement.What.EXPORT, "Client A/Promo.joyproject", none));
        eq("Client A", dir(Placement.What.VOICEOVER, "Client A/Promo.joyproject", none));
        // Rule 2: belongs to nothing -> its folder if any, else the top.
        eq("", dir(Placement.What.SHARE_IN, null, none));
        eq("", dir(Placement.What.RECORDING, null, none));
        FolderRoles some = new FolderRoles();
        some.set(FolderRoles.Role.ASSETS, "Assets");
        some.set(FolderRoles.Role.RECORDINGS, "Takes");
        some.set(FolderRoles.Role.EXPORTS, "Exports");
        eq("Assets", dir(Placement.What.SHARE_IN, null, some));
        eq("Takes", dir(Placement.What.RECORDING, null, some));
        // ...but a share-in with a work open still follows the work, Assets or not (owner's rule).
        eq("Client A", dir(Placement.What.SHARE_IN, "Client A/Promo.joyproject", some));
        // Rule 3: a folder made to collect a kind wins for that kind.
        eq("Exports", dir(Placement.What.EXPORT, "Client A/Promo.joyproject", some));
        eq("Takes", dir(Placement.What.VOICEOVER, "Client A/Promo.joyproject", some));
        // New work lands in the folder being browsed.
        eq("Client B", Placement.dirFor(Placement.What.NEW_WORK, null, "Client B", null, some).dir);
        // Supplies always have a home, made on first use.
        Placement.Result s = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.BRUSH, none);
        eq("Supplies/Brushes", s.dir);
        eq(FolderRoles.Role.SUPPLIES, s.createsRole);
        Placement.Result f = Placement.dirFor(Placement.What.FINISHED, null, null, null, none);
        eq("Finished", f.dir);
        eq(FolderRoles.Role.FINISHED, f.createsRole);
    }

    static String dir(Placement.What what, String work, FolderRoles roles) {
        return Placement.dirFor(what, work, null, null, roles).dir;
    }

    static void roles() throws IOException {
        FileJoyFs fs = tempFs();
        fs.mkdirs("recordings");
        fs.mkdirs("Client A");
        FolderRoles r = new FolderRoles();
        check(r.reconcile(fs), "adopting changes something");
        eq("recordings", r.get(FolderRoles.Role.RECORDINGS));
        eq(null, r.get(FolderRoles.Role.ASSETS));
        // Renamed away: role dropped, things go to the top again.
        check(fs.rename("recordings", "Takes"), "rename");
        check(r.reconcile(fs), "drop changes something");
        eq(null, r.get(FolderRoles.Role.RECORDINGS));
        // Assigned by the user to any name, kept across reconciles.
        r.set(FolderRoles.Role.RECORDINGS, "Takes");
        check(!r.reconcile(fs), "stable");
        eq("Takes", FolderRoles.fromJson(r.toJson()).get(FolderRoles.Role.RECORDINGS));
    }

    // ── fingerprint and index ────────────────────────────────────────────

    static void fingerprint() throws IOException {
        FileJoyFs fs = tempFs();
        write(fs, "a.txt", "hello");
        write(fs, "b.txt", "hello");
        write(fs, "c.txt", "hellO");
        eq(Fingerprint.of(fs, "a.txt"), Fingerprint.of(fs, "b.txt"));
        check(!Fingerprint.of(fs, "a.txt").equals(Fingerprint.of(fs, "c.txt")), "different content");
        eq(5L, Fingerprint.sizeOf(Fingerprint.of(fs, "a.txt")));
        byte[] big = new byte[1_000_000];
        new Random(7).nextBytes(big);
        writeBytes(fs, "big.bin", big);
        big[500_000] ^= 1;   // inside the middle sample
        writeBytes(fs, "big2.bin", big);
        check(!Fingerprint.of(fs, "big.bin").equals(Fingerprint.of(fs, "big2.bin")), "middle sample sees a change");
        eq(-1L, Fingerprint.sizeOf("nonsense"));
    }

    /** JF-gone (12-23): a file taken out of the folder by another app is not "already there", a moved one is found. */
    static void indexGone() throws IOException {
        final FileJoyFs disk = tempFs();
        final int[] lists = {0};
        final boolean[] away = {false};
        JoyFs fs = (JoyFs) java.lang.reflect.Proxy.newProxyInstance(JoyFs.class.getClassLoader(), new Class<?>[]{JoyFs.class}, (p, m, a) -> {
            if (away[0]) throw new IOException("the folder is out of reach");
            if (m.getName().equals("list")) lists[0]++;
            try {
                return m.invoke(disk, a);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
        JoyFolder jf = JoyFolder.open(fs);
        for (int i = 0; i < 40; i++) write(disk, "Clip " + (10 + i) + ".mp4", "clip-bytes-" + (10 + i));
        jf.index.scan(fs);
        String gone = jf.index.fingerprintOf(fs, "Clip 10.mp4"), moved = jf.index.fingerprintOf(fs, "Clip 11.mp4");
        // another app deletes one, moves one, and cuts one short
        disk.delete("Clip 10.mp4");
        disk.mkdirs("Holiday");
        check(disk.move("Clip 11.mp4", "Holiday"), "move");
        String cut = jf.index.fingerprintOf(fs, "Clip 12.mp4");
        disk.delete("Clip 12.mp4");
        write(disk, "Clip 12.mp4", "clip");
        eq("Clip 10.mp4", jf.index.find(fs, "Clip 10.mp4", gone));   // the old answer: believed to be there
        FolderIndex.Look look = new FolderIndex.Look();
        eq(null, jf.index.findThere(fs, "Clip 10.mp4", gone, look));
        eq("Holiday/Clip 11.mp4", jf.index.findThere(fs, "Clip 11.mp4", moved, look));
        eq(null, jf.index.findThere(fs, "Clip 12.mp4", cut, look));
        // a file this job writes is seen by the same job
        write(disk, "Clip 10.mp4", "clip-bytes-10");
        jf.index.put("Clip 10.mp4", 13, disk.stat("Clip 10.mp4").modified, gone, "mirror");
        look.changed();
        eq("Clip 10.mp4", jf.index.findThere(fs, "Clip 10.mp4", gone, look));
        // forty clips in one folder: one look at it, not forty
        FolderIndex.Look one = new FolderIndex.Look();
        for (int i = 13; i < 40; i++) jf.index.fingerprintOf(fs, "Clip " + (10 + i) + ".mp4");
        lists[0] = 0;
        for (int i = 13; i < 40; i++) {
            String n = "Clip " + (10 + i) + ".mp4";
            eq(n, jf.index.findThere(fs, n, jf.index.fingerprintOf(fs, n), one));
        }
        eq(1, lists[0]);
        // the folder out of reach: said, and nothing forgotten
        away[0] = true;
        int knew = jf.index.items().size();
        boolean threw = false;
        try {
            jf.index.findThere(fs, "Clip 20.mp4", jf.index.fingerprintOf(fs, "Clip 20.mp4"), new FolderIndex.Look());
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "an unreachable folder is an error, not 'gone'");
        eq(knew, jf.index.items().size());
        away[0] = false;
        eq("Clip 20.mp4", jf.index.findThere(fs, "Clip 20.mp4", jf.index.fingerprintOf(fs, "Clip 20.mp4"), new FolderIndex.Look()));
    }

    /** The disk with things going wrong: {@code trouble} is asked before each call and may throw. */
    interface Trouble { void before(String call, Object[] args) throws IOException; }

    private static JoyFs troubled(JoyFs disk, Trouble t) {
        return (JoyFs) java.lang.reflect.Proxy.newProxyInstance(JoyFs.class.getClassLoader(), new Class<?>[]{JoyFs.class}, (p, m, a) -> {
            t.before(m.getName(), a);
            try {
                return m.invoke(disk, a);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    /** LIB-MESS (12-23): a subfolder another app deletes while the folder is read is gone; the rest is still read. */
    static void indexFolderGoes() throws IOException {
        final FileJoyFs disk = tempFs();
        final int[] looks = {0};
        final String[] locked = {null};
        JoyFs fs = troubled(disk, (call, a) -> {
            if (call.equals("stat") || call.equals("list")) looks[0]++;
            if (call.equals("list") && a[0].equals("Going")) {
                disk.delete("Going/x.mp4");
                disk.delete("Going");
                throw new IOException("Joy Creator folder gave no answer");   // what Android says of a folder that has just gone
            }
            if (call.equals("list") && a[0].equals(locked[0])) throw new IOException("no answer");
        });
        write(disk, "A/a.mp4", "a");
        write(disk, "Going/x.mp4", "x");
        write(disk, "Z/z.mp4", "z");
        FolderIndex idx = new FolderIndex();
        idx.scan(fs);
        List<String> paths = new ArrayList<>();
        for (FolderIndex.Item it : idx.items()) paths.add(it.path);
        eq(Arrays.asList("A/a.mp4", "Z/z.mp4"), paths);
        // one listing for each folder: a folder of thousands is not listed again for each of the three pack files
        looks[0] = 0;
        idx.scan(fs);
        check(looks[0] <= 3, "three folders, three looks (" + looks[0] + ")");
        // a folder that IS there and gives no answer is still an error, and nothing is forgotten
        locked[0] = "Z";
        boolean threw = false;
        try {
            idx.scan(fs);
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "a folder that can't be read is not an empty one");
        eq(2, idx.items().size());
    }

    /** LIB-MESS: on a full phone the Trash list can't be written; the file still goes to Trash and still knows its folder. */
    static void trashFullDisk() throws IOException {
        final FileJoyFs disk = tempFs();
        final boolean[] full = {false};
        JoyFs fs = troubled(disk, (call, a) -> {
            if (full[0] && (call.equals("create") || call.equals("writeNew"))) throw new IOException("write failed: ENOSPC (No space left on device)");
        });
        JoyFolder jf = JoyFolder.open(fs);
        write(disk, "Clips/Summer/a.mp4", "a");
        write(disk, "Clips/Summer/b.mp4", "b");
        write(disk, "Clips/Summer/c.mp4", "c");
        jf.trash("Clips/Summer/c.mp4", T);
        full[0] = true;
        String a = null;
        try {
            a = jf.trash("Clips/Summer/a.mp4", T);
        } catch (IOException e) {
            check(false, "moved to Trash and then called a failure: " + e.getMessage());
            return;
        }
        check(disk.stat("Clips/Summer/a.mp4") == null && disk.stat(JoyFolder.TRASH + "/" + a) != null, "it is in Trash");
        eq("Clips/Summer/a.mp4", jf.trashItems().get(0).from);
        eq(2, jf.trashItems().size());
        // still full: it can be put back, where it was
        eq("Clips/Summer/a.mp4", jf.restore(a));
        eq(1, jf.trashItems().size());
        a = jf.trash("Clips/Summer/a.mp4", T);
        // room again: the next change writes down both
        full[0] = false;
        jf.trash("Clips/Summer/b.mp4", T);
        JoyFolder again = JoyFolder.open(disk);
        eq(3, again.trashItems().size());
        for (JoyFolder.TrashItem t : again.trashItems()) check(t.from.startsWith("Clips/Summer/"), "knows its folder: " + t.from);
    }

    /** No room at all, and the app is closed before there is any: the place it came from is on the disk, not in memory. */
    static void trashFullDiskThenClosed() throws IOException {
        final FileJoyFs disk = tempFs();
        final boolean[] full = {false};
        JoyFs fs = troubled(disk, (call, a) -> {
            if (!full[0]) return;
            if (call.equals("delete")) full[0] = false;   // whatever is given up makes a little room
            if (call.equals("create") || call.equals("writeNew")) throw new IOException("write failed: ENOSPC (No space left on device)");
        });
        JoyFolder jf = JoyFolder.open(fs);
        write(disk, "Clips/Summer/a.mp4", "a");
        jf.saveIndex();
        full[0] = true;
        jf.trash("Clips/Summer/a.mp4", T);
        eq("Clips/Summer/a.mp4", JoyFolder.open(disk).trashItems().get(0).from);
    }

    /** The first thing ever trashed, on a full phone: the Trash folder can't be made then, so it is there before. */
    static void trashFirstOnFullDisk() throws IOException {
        for (boolean ready : new boolean[]{true, false}) {   // false: a folder from before this, with the room but no Trash
            final FileJoyFs disk = tempFs();
            final boolean[] full = {false};
            JoyFs fs = troubled(disk, (call, a) -> {
                if (!full[0]) return;
                if (call.equals("delete")) full[0] = false;
                if (call.equals("mkdirs") && disk.stat(String.valueOf(a[0])) == null) throw new IllegalStateException("Failed to mkdir");
                if (call.equals("create") || call.equals("writeNew")) throw new IOException("write failed: ENOSPC (No space left on device)");
            });
            JoyFolder jf = JoyFolder.open(fs);
            write(disk, "Clips/a.mp4", "a");
            jf.keepRoom();
            check(disk.stat(JoyFolder.TRASH) != null, "the Trash folder is there before it is needed");
            if (!ready) disk.delete(JoyFolder.TRASH);
            full[0] = true;
            jf.trash("Clips/a.mp4", T);
            eq("Clips/a.mp4", JoyFolder.open(disk).trashItems().get(0).from);
        }
    }

    /** LIB-HUNT (12-24): Trash and Put back, a move and an Undo gave a long or odd name back changed; a project that uses it then missed it. */
    static void exactNames() throws IOException {
        String[] odd = {"long " + repeat("\u00E9", 90) + ".jpg", "Dino  walk.mp4", repeat("x", 150) + ".mp4", ".hidden take.mp4",
                "\uD83D\uDC69\u200D\uD83D\uDC67 party \uD83C\uDF89.jpg", "no ending", "\u062A\u0633\u062C\u064A\u0644.mp4"};
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        for (String n : odd) {
            write(fs, "Clips/" + n, n);
            eq("Clips/" + n, jf.restore(jf.trash("Clips/" + n, T)));
            eq("Other/" + n, jf.moveFile("Clips/" + n, "Other"));
            String renamed = jf.renameFile("Other/" + n, "plain");
            eq("Other/" + n, jf.renameBack(renamed, n));
            eq(n, read(fs, "Other/" + n));
        }
        // a name somebody took meanwhile: both stay
        write(fs, "Clips/Dino  walk.mp4", "newer");
        String moved = jf.moveFile("Other/Dino  walk.mp4", "Clips");
        check(!moved.equals("Clips/Dino  walk.mp4") && read(fs, "Clips/Dino  walk.mp4").equals("newer"), "never over the other: " + moved);
        eq("Dino  walk.mp4", read(fs, moved));
        write(fs, "Clips/" + odd[2], "newer");
        moved = jf.moveFile("Other/" + odd[2], "Clips");
        check(Placement.nameOf(moved).length() <= 130 && read(fs, moved).equals(odd[2]) && read(fs, "Clips/" + odd[2]).equals("newer"), "a long taken one still fits: " + moved);
    }

    static void killedRename() throws IOException {
        for (String to : new String[]{"Clips/Fox.mp4", "Trip/Day 1/Dino.mp4", "Clips/Dino 2.mp4"}) {
            FileJoyFs fs = tempFs();
            JoyFolder jf = JoyFolder.open(fs);
            write(fs, "Clips/Dino.mp4", "roar");
            write(fs, "Other/twin.mp4", "roar");    // the very same film, there before
            write(fs, "Other/size.mp4", "rawr");
            jf.index.scan(fs);
            String note = HalfRename.note(jf, "Clips/Dino.mp4");
            eq(null, HalfRename.after(jf, note));   // killed before the file moved
            fs.mkdirs(Placement.parentOf(to));
            check(new File(fs.root(), "Clips/Dino.mp4").renameTo(new File(fs.root(), to)), "moved");
            JoyFolder next = JoyFolder.open(fs);    // the app starts again
            eq(to, HalfRename.after(next, note));
            eq(to, HalfRename.after(next, note));   // killed once more while finishing
            eq("roar", read(fs, to));
        }
        // gone altogether, only the twin left: never called the twin
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "a.mp4", "roar");
        write(fs, "twin.mp4", "roar");
        jf.index.scan(fs);
        String note = HalfRename.note(jf, "a.mp4");
        fs.delete("a.mp4");
        eq(null, HalfRename.after(JoyFolder.open(fs), note));
        eq(null, HalfRename.after(jf, "not a note"));
    }

    static void killedCapitals() throws IOException {
        FileJoyFs fs = tempFs();
        write(fs, "Clips/Lecture.mp4", "words");
        JoyFolder jf = JoyFolder.open(fs);
        jf.index.scan(fs);
        String note = HalfRename.note(jf, "Clips/Lecture.mp4");
        check(fs.rename("Clips/Lecture.mp4", "lecture renaming.mp4"), "the first of its two steps");
        eq(null, HalfRename.after(JoyFolder.open(fs), note));
        eq("words", read(fs, "Clips/Lecture.mp4"));
        check(fs.stat("Clips/lecture renaming.mp4") == null, "the in-between name is gone");
    }

    static void killedShare() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        String dir = jf.prepareDir(ShareInRoute.placementOf(ShareInRoute.Home.LOOK), null, null, ShareInRoute.kindOf(ShareInRoute.Home.LOOK));
        check(!dir.isEmpty(), "a folder of its own: " + dir);
        write(fs, Placement.join(dir, "whole.vis.json"), "whole");
        write(fs, Placement.join(dir, "half.vis.json.joytmp"), "ha");   // killed here: the index was never saved
        long began = System.currentTimeMillis() + 5000;             // the next run of the app
        write(fs, Placement.join(dir, "now.vis.json.joytmp"), "being copied by that run");
        check(new File(fs.root(), Placement.join(dir, "now.vis.json.joytmp")).setLastModified(began + 1000), "newer");
        eq(1, JoyFolder.open(fs).clearHalfCopies(dir, began));
        eq(null, fs.stat(Placement.join(dir, "half.vis.json.joytmp")));
        check(fs.stat(Placement.join(dir, "now.vis.json.joytmp")) != null, "one being made is left alone");
        eq(0, JoyFolder.open(fs).clearHalfCopies("No such folder", began));
        eq("whole", read(fs, Placement.join(dir, "whole.vis.json")));
    }

    static void namesOfSigns() throws IOException {
        for (String n : new String[]{"???.mp4", "....mp4", " :: .mp4"}) eq("Untitled.mp4", ReadableNames.sanitize(n));
        eq("Untitled.palette.json", ReadableNames.sanitize("**.palette.json"));
        eq("Dino.mp4", ReadableNames.sanitize("Dino?.mp4"));
        eq("Dino.mp4", ReadableNames.sanitize("Dino. .mp4"));
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Dino.mp4", "d");
        eq("Dino.mp4", jf.renameFile("Dino.mp4", "Dino?"));
        eq("Untitled.mp4", jf.renameFile("Dino.mp4", "???"));
        eq("Dino walk.mp4", jf.renameFile("Untitled.mp4", "Dino  walk "));
    }

    static void restoreFolderGone() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Trip/Day 1/a.mp4", "a");
        write(fs, "Trip/Day 1/b.mp4", "b");
        String a = jf.trash("Trip/Day 1/a.mp4", T), b = jf.trash("Trip/Day 1/b.mp4", T);
        fs.delete("Trip");
        eq("Trip/Day 1/a.mp4", jf.restore(a));   // made again
        fs.delete("Trip");
        write(fs, "Trip", "a file of that name");
        eq("b.mp4", jf.restore(b));              // that folder can't be: the top, not "couldn't" for good
        eq("b", read(fs, "b.mp4"));
        eq("a file of that name", read(fs, "Trip"));
        eq(0, jf.trashItems().size());
    }

    static void restoreHalfWay() throws IOException {
        for (boolean throwing : new boolean[]{false, true}) {
            final FileJoyFs disk = tempFs();
            final boolean[] bad = {false};
            JoyFs fs = new FileJoyFs(disk.root()) {
                @Override public boolean rename(String rel, String to) {
                    if (bad[0] && !to.contains("json")) {   // the file itself; the Trash list still saves
                        if (throwing) throw new SecurityException("Permission Denial: writing");
                        return false;
                    }
                    return super.rename(rel, to);
                }
            };
            JoyFolder jf = JoyFolder.open(fs);
            write(disk, "Clips/a.mp4", "a");
            String t = jf.trash("Clips/a.mp4", T);
            bad[0] = true;
            boolean said = false;
            try {
                jf.restore(t);
            } catch (IOException | RuntimeException e) {
                said = true;
            }
            bad[0] = false;
            check(said, "a put back that did not happen is told");
            check(disk.stat(JoyFolder.TRASH + "/" + t) != null, "called a failure, so it is still in Trash");
            check(disk.list("Clips").isEmpty(), "and not in its folder under a Trash name");
            eq("Clips/a.mp4", jf.restore(t));
            eq("a", read(disk, "Clips/a.mp4"));
        }
    }

    static void trashManyLooks() throws IOException {
        final FileJoyFs disk = tempFs();
        final int[] looks = {0};
        // as a phone's picked folder answers: every look-up lists the whole folder it is in
        JoyFs fs = troubled(disk, (call, a) -> {
            if (call.equals("list") || call.equals("stat") || call.equals("rename") || call.equals("move")) looks[0]++;
        });
        JoyFolder jf = JoyFolder.open(fs);
        List<String> rels = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            write(disk, "Many/p " + i + ".jpg", "" + i);
            if (i < 300) rels.add("Many/p " + i + ".jpg");
        }
        looks[0] = 0;
        JoyFolder.Many went = jf.trashMany(rels, T);
        eq(300, went.done.size());
        check(looks[0] < 60, "looks for 300 files to Trash: " + looks[0]);
        eq(1700, disk.list("Many").size());
        eq(300, JoyFolder.open(disk).trashItems().size());
        looks[0] = 0;
        JoyFolder.Many back = jf.restoreMany(new ArrayList<>(went.done.values()));
        eq(300, back.done.size());
        check(looks[0] < 60, "looks for 300 files back: " + looks[0]);
        eq(2000, disk.list("Many").size());
        for (int i = 0; i < 300; i++) eq("" + i, read(disk, "Many/p " + i + ".jpg"));
        eq(0, JoyFolder.open(disk).trashItems().size());
    }

    static void trashManyTrouble() throws IOException {
        final FileJoyFs disk = tempFs();
        final int[] left = {Integer.MAX_VALUE};
        JoyFs fs = troubled(disk, (call, a) -> {
            if (!call.equals("moveAs")) return;
            if (String.valueOf(a[0]).contains("refused")) throw new IOException("no");
            if (--left[0] < 0) throw new SecurityException("Permission Denial");
        });
        JoyFolder jf = JoyFolder.open(fs);
        for (String n : new String[]{"A/same.jpg", "B/same.jpg", "A/refused.jpg", "A/c.jpg", "A/d.jpg"}) write(disk, n, n);
        JoyFolder.Many m = jf.trashMany(Arrays.asList("A/same.jpg", "A/gone.jpg", "B/same.jpg", "A/refused.jpg"), T);
        eq(2, m.done.size());
        eq(Collections.singletonList("A/gone.jpg"), m.gone);
        eq("[A/refused.jpg]", m.failed.keySet().toString());
        eq("A/refused.jpg", read(disk, "A/refused.jpg"));
        List<String> from = new ArrayList<>();
        for (JoyFolder.TrashItem t : JoyFolder.open(disk).trashItems()) from.add(t.from);
        Collections.sort(from);
        eq(Arrays.asList("A/same.jpg", "B/same.jpg"), from);
        // the folder is taken away after the first of two
        left[0] = 1;
        m = jf.trashMany(Arrays.asList("A/c.jpg", "A/d.jpg"), T);
        eq(1, m.done.size());
        eq(1, m.failed.size());
        left[0] = Integer.MAX_VALUE;
        eq(3, JoyFolder.open(disk).trashItems().size());
        // back: one lost its folder, one has its name taken, one is gone from Trash
        disk.delete("B");
        write(disk, "A/same.jpg", "newer");
        List<String> names = JoyFolder.open(disk).trashed();
        String c = null;
        for (String n : names) if (n.endsWith("c.jpg")) c = n;
        disk.delete(JoyFolder.TRASH + "/" + c);
        jf = JoyFolder.open(disk);
        m = jf.restoreMany(names);
        eq(2, m.done.size());
        eq(Collections.singletonList(c), m.gone);
        eq("newer", read(disk, "A/same.jpg"));
        eq("A/same.jpg", read(disk, "A/same 2.jpg"));
        eq("B/same.jpg", read(disk, "B/same.jpg"));
        // all chosen under a folder that can't be read at all: nothing called gone, nothing moved
        JoyFs away = troubled(disk, (call, a) -> {
            if (call.equals("list") && "A".equals(a[0])) throw new IOException("Joy Creator folder is not reachable");
        });
        m = JoyFolder.open(away).trashMany(Arrays.asList("A/d.jpg", "B/same.jpg"), T);
        eq("[A/d.jpg]", m.failed.keySet().toString());
        eq(1, m.done.size());
        check(m.gone.isEmpty(), "out of reach is not gone");
        eq("A/d.jpg", read(disk, "A/d.jpg"));
    }

    static void index() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Take 1.mp4", "take-one-bytes");
        write(fs, "Take 2.mp4", "take-two-bytes");   // same size, different bytes
        write(fs, "notes.txt.joytmp", "half");
        write(fs, ".hidden.txt", "x");
        jf.index.scan(fs);
        List<String> paths = new ArrayList<>();
        for (FolderIndex.Item it : jf.index.items()) paths.add(it.path);
        eq(Arrays.asList("Take 1.mp4", "Take 2.mp4"), paths);
        String fp = jf.index.fingerprintOf(fs, "Take 1.mp4");
        // The user moves and renames it in a file manager.
        fs.mkdirs("Recordings");
        check(fs.move("Take 1.mp4", "Recordings"), "move");
        check(fs.rename("Recordings/Take 1.mp4", "Opening.mp4"), "rename");
        jf.index.scan(fs);
        eq("Recordings/Opening.mp4", jf.index.find(fs, "Take 1.mp4", fp));
        eq("Take 2.mp4", jf.index.find(fs, "Take 2.mp4", jf.index.fingerprintOf(fs, "Take 2.mp4")));
        // A different file now sitting at the old path is not mistaken for it.
        write(fs, "Take 1.mp4", "imposter-bytes");
        jf.index.scan(fs);
        eq("Recordings/Opening.mp4", jf.index.find(fs, "Take 1.mp4", fp));
        // Gone for good.
        fs.delete("Recordings/Opening.mp4");
        jf.index.scan(fs);
        eq(null, jf.index.find(fs, "Take 1.mp4", fp));
        // Survives a save and reload.
        jf.saveIndex();
        JoyFolder again = JoyFolder.open(fs);
        check(again.index.get("Take 2.mp4") != null, "index reloaded");
    }

    static void indexPlugin() throws IOException {
        FileJoyFs fs = tempFs();
        write(fs, "Supplies/Plugins/Beat sync/plugin.json", "{}");
        write(fs, "Supplies/Plugins/Beat sync/beat-sync.js", "x");
        write(fs, "Supplies/Brushes/Chalk.brush.json", "{}");
        FolderIndex idx = new FolderIndex();
        idx.scan(fs);
        List<String> paths = new ArrayList<>();
        for (FolderIndex.Item it : idx.items()) paths.add(it.path + (it.plugin ? " [plugin]" : ""));
        eq(Arrays.asList("Supplies/Brushes/Chalk.brush.json", "Supplies/Plugins/Beat sync [plugin]"), paths);
    }

    // ── atomic writes ────────────────────────────────────────────────────

    static void atomic() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        jf.writeAtomic("Lecture 3.joyproject", "v1".getBytes(StandardCharsets.UTF_8));
        jf.writeAtomic("Lecture 3.joyproject", "v2".getBytes(StandardCharsets.UTF_8));
        eq("v2", read(fs, "Lecture 3.joyproject"));
        eq(Collections.singletonList("Lecture 3.joyproject"), topFiles(fs));

        // Crash after the old copy was set aside but before the new one moved in: the temp is complete.
        write(fs, "A.joyproject.joyold", "old");
        write(fs, "A.joyproject.joytmp", "new");
        // Crash after the new one moved in, before the old copy was deleted.
        write(fs, "B.joyproject", "new");
        write(fs, "B.joyproject.joyold", "old");
        // Crash while writing the temp of an existing file: keep the existing file.
        write(fs, "C.joyproject", "kept");
        write(fs, "C.joyproject.joytmp", "half");
        // Crash after setting the old copy aside with no temp left: put the old one back.
        write(fs, "D.joyproject.joyold", "old");
        JoyFolder.open(fs);
        eq("new", read(fs, "A.joyproject"));
        eq("new", read(fs, "B.joyproject"));
        eq("kept", read(fs, "C.joyproject"));
        eq("old", read(fs, "D.joyproject"));
        eq(Arrays.asList("A.joyproject", "B.joyproject", "C.joyproject", "D.joyproject", "Lecture 3.joyproject"),
                topFiles(fs));
    }

    // ── trash ────────────────────────────────────────────────────────────

    static void trash() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Client A/Promo.joyproject", "promo");
        String name = jf.trash("Client A/Promo.joyproject", T);
        check(fs.stat("Client A/Promo.joyproject") == null, "gone from where it was");
        check(fs.stat(JoyFolder.TRASH + "/" + name) != null, "in Trash");
        eq(Collections.singletonList(name), jf.trashed());
        eq("Client A/Promo.joyproject", jf.restore(name));
        eq("promo", read(fs, "Client A/Promo.joyproject"));
        eq(0, jf.trashed().size());
        // Restoring when the name has been reused puts it beside, never over.
        String again = jf.trash("Client A/Promo.joyproject", T);
        write(fs, "Client A/Promo.joyproject", "newer");
        eq("Client A/Promo 2.joyproject", jf.restore(again));
        eq("newer", read(fs, "Client A/Promo.joyproject"));
        // Two items with the same name trashed in the same minute both survive.
        write(fs, "x/a.png", "1");
        write(fs, "y/a.png", "2");
        String t1 = jf.trash("x/a.png", T);
        String t2 = jf.trash("y/a.png", T);
        check(!t1.equals(t2), "distinct trash names");
        // Expiry.
        eq(0, jf.emptyOld(T + 29L * 24 * 3600 * 1000));
        eq(2, jf.emptyOld(T + 31L * 24 * 3600 * 1000));
        eq(0, jf.trashed().size());
    }

    static void trashList() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Old.joyproject", "1");
        write(fs, "Client A/New.png", "2");
        jf.trash("Old.joyproject", T);
        jf.trash("Client A/New.png", T + 60_000);
        List<JoyFolder.TrashItem> items = jf.trashItems();
        eq(2, items.size());
        eq("New.png", items.get(0).originalName());       // newest first
        eq("Client A/New.png", items.get(0).from);
        eq(T + 60_000, items.get(0).at);
        eq(1L, jf.trashSize(items.get(0).name));
        for (JoyFolder.TrashItem t : items) eq(jf.trashSize(t.name), jf.trashSizes().get(t.name));
        // The user's own Trash setting: anything older than a minute goes, the newest stays.
        eq(1, jf.emptyOlderThan(T + 90_000, 60_000));
        eq(1, jf.trashItems().size());
        check(jf.deleteFromTrash(items.get(0).name), "deleted one for good");
        check(!jf.deleteFromTrash(items.get(0).name), "already gone");
        eq(-1L, jf.trashSize(items.get(0).name));
        write(fs, "Again.png", "3");
        jf.trash("Again.png", T);
        write(fs, "More.png", "4");
        jf.trash("More.png", T);
        eq(2, jf.emptyTrash());
        eq(0, jf.trashItems().size());
        eq(0, fs.list(JoyFolder.TRASH).size());
    }

    // ── work-loss audit 2026-11-10 ───────────────────────────────────────

    static void atomicFromStream() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        String big = repeat("0123456789abcdef", 40_000);   // 640 KB: more than one buffer
        jf.writeAtomicFrom("Dino walk.joybrush", in("v1"));
        jf.writeAtomicFrom("Dino walk.joybrush", in(big));
        eq(big, read(fs, "Dino walk.joybrush"));
        eq(Collections.singletonList("Dino walk.joybrush"), topFiles(fs));
        // A source that fails part-way leaves the file that was there.
        try {
            jf.writeAtomicFrom("Dino walk.joybrush", new java.io.InputStream() {
                int sent;
                @Override public int read() throws IOException {
                    if (sent++ < 10) return 'x';
                    throw new IOException("source went away");
                }
            });
            check(false, "a failing source must throw");
        } catch (IOException expected) {
        }
        eq(big, read(fs, "Dino walk.joybrush"));
        // The half-written temp is cleared the next time the folder opens.
        JoyFolder.open(fs);
        eq(Collections.singletonList("Dino walk.joybrush"), topFiles(fs));
    }

    static void atomicInSubfolder() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        // A project kept in a folder the person made, known to the index.
        jf.writeAtomic("Client A/Promo.joyproject", "v1".getBytes(StandardCharsets.UTF_8));
        jf.index.scan(fs);
        jf.saveIndex();
        // The next save was cut off after the old copy was set aside, before the new one moved in.
        check(fs.rename("Client A/Promo.joyproject", "Promo.joyproject.joyold"), "test setup");
        write(fs, "Client A/Promo.joyproject.joytmp", "v2");
        check(fs.stat("Client A/Promo.joyproject") == null, "the project is missing from the folder");
        JoyFolder.open(fs);
        eq("v2", read(fs, "Client A/Promo.joyproject"));
        check(fs.stat("Client A/Promo.joyproject.joyold") == null, "old copy cleared");
        check(fs.stat("Client A/Promo.joyproject.joytmp") == null, "temp cleared");
    }

    static void trashLogRebuilt() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "Old.joyproject", "1");
        write(fs, "Client A/Sketch.joybrush", "2");
        String a = jf.trash("Old.joyproject", T);
        String b = jf.trash("Client A/Sketch.joybrush", T);
        // The log is damaged (a cut-off write, a sync conflict).
        write(fs, JoyFolder.HIDDEN + "/trash.json", "{\"items\":[{\"name\":");
        List<String> listed = jf.trashed();
        check(listed.contains(a) && listed.contains(b), "both are still listed: " + listed);
        // Trashing something else must not forget them.
        write(fs, "New.png", "3");
        String c = jf.trash("New.png", System.currentTimeMillis());
        listed = jf.trashed();
        eq(3, listed.size());
        check(listed.contains(a) && listed.contains(b) && listed.contains(c), "all three listed: " + listed);
        // Where it came from is gone with the log, so it goes back to the top under its own name.
        eq("Sketch.joybrush", jf.restore(b));
        eq("2", read(fs, "Sketch.joybrush"));
        // It counts as trashed now: the keeping time starts over rather than ending at once.
        eq(0, jf.emptyOlderThan(System.currentTimeMillis() + 60_000, 24L * 3600 * 1000));
        check(jf.trashed().contains(a), "a rebuilt item is kept for the whole keeping time");
    }

    static void trashUnlisted() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        write(fs, "One.png", "1");
        jf.trash("One.png", T);
        // A file that reached Trash while its log line never did.
        write(fs, JoyFolder.TRASH + "/2026-10-13 14.32 Two.png", "2");
        List<JoyFolder.TrashItem> items = jf.trashItems();
        eq(2, items.size());
        boolean found = false;
        for (JoyFolder.TrashItem it : items) if ("Two.png".equals(it.originalName())) found = true;
        check(found, "listed under the name it had");
        // Trashing once more lists each item once.
        write(fs, "Three.png", "3");
        jf.trash("Three.png", T);
        eq(3, jf.trashItems().size());
        eq(3, jf.emptyTrash());
        eq(0, fs.list(JoyFolder.TRASH).size());
    }

    // ── consolidate ──────────────────────────────────────────────────────

    static void consolidate() {
        FolderRoles roles = new FolderRoles();
        roles.set(FolderRoles.Role.RECORDINGS, "Recordings");
        UsageMap usage = new UsageMap();
        String work = "Lecture 3.joyproject";
        List<String> used = Arrays.asList("Board.png", "Recordings/Take 4.mp4", "Logo.png");
        for (String f : used) usage.add(work, f);
        usage.add("Lecture 2.joyproject", "Logo.png");
        List<String> all = Arrays.asList(work, "Board.png", "Logo.png", "Lecture 3.mp4", "Lecture 3 720p.mp4",
                "Lecture 2.joyproject", "Lecture 30 notes.mp4", "Recordings/Take 4.mp4", "Rain.wav");
        Set<String> dirs = new HashSet<>(Collections.singletonList("Recordings"));

        ConsolidatePlan.Options opts = new ConsolidatePlan.Options();
        ConsolidatePlan p = ConsolidatePlan.plan(work, used, all, dirs, usage, roles, opts);
        eq("Lecture 3", p.boxDir);
        check(!p.boxExists, "box is new");
        eq(Arrays.asList(
                "Lecture 3.joyproject -> Lecture 3/Lecture 3.joyproject",
                "Board.png -> Lecture 3/Board.png",
                "Lecture 3.mp4 -> Lecture 3/Lecture 3.mp4",
                "Lecture 3 720p.mp4 -> Lecture 3/Lecture 3 720p.mp4",
                "Logo.png -> Assets/Logo.png"), moveStrings(p));
        eq(Collections.singletonList("Logo.png"), p.sharedFiles);
        eq(Collections.singletonList("Recordings/Take 4.mp4"), p.recordingsLeft);
        check(p.createsAssets, "makes Assets");

        opts.moveRecordings = true;
        ConsolidatePlan p2 = ConsolidatePlan.plan(work, used, all, dirs, usage, roles, opts);
        check(moveStrings(p2).contains("Recordings/Take 4.mp4 -> Lecture 3/Take 4.mp4"), "recordings come along when ticked");
    }

    static void consolidateClash() {
        FolderRoles roles = new FolderRoles();
        roles.set(FolderRoles.Role.ASSETS, "Assets");
        UsageMap usage = new UsageMap();
        String work = "Client A/Promo.joyproject";
        usage.add(work, "Client A/a.png");
        usage.add(work, "b/a.png");
        usage.add(work, "Assets/Music.mp3");
        usage.add("Other.joyproject", "Assets/Music.mp3");
        List<String> all = Arrays.asList(work, "Client A/a.png", "b/a.png", "Client A/Promo/a.png", "Assets/Music.mp3");
        Set<String> dirs = new HashSet<>(Arrays.asList("Client A", "Client A/Promo", "b", "Assets"));
        ConsolidatePlan.Options opts = new ConsolidatePlan.Options();
        opts.shared = ConsolidatePlan.SharedChoice.LEAVE;
        List<String> used = Arrays.asList("Client A/a.png", "b/a.png", "Assets/Music.mp3");
        ConsolidatePlan p = ConsolidatePlan.plan(work, used, all, dirs, usage, roles, opts);
        eq("Client A/Promo", p.boxDir);
        check(p.boxExists, "existing box reused");
        eq(Arrays.asList(
                "Client A/Promo.joyproject -> Client A/Promo/Promo.joyproject",
                "Client A/a.png -> Client A/Promo/a 2.png",
                "b/a.png -> Client A/Promo/a 3.png"), moveStrings(p));
        eq(Collections.singletonList("Assets/Music.mp3"), p.sharedFiles);
        check(!p.createsAssets, "left where it is");
    }

    static void consolidateTwice() {
        FolderRoles roles = new FolderRoles();
        UsageMap usage = new UsageMap();
        String work = "Lecture 3/Lecture 3.joyproject";
        usage.add(work, "Lecture 3/Board.png");
        usage.add(work, "Late.png");
        List<String> all = Arrays.asList(work, "Lecture 3/Board.png", "Late.png");
        Set<String> dirs = new HashSet<>(Collections.singletonList("Lecture 3"));
        ConsolidatePlan p = ConsolidatePlan.plan(work, Arrays.asList("Lecture 3/Board.png", "Late.png"),
                all, dirs, usage, roles, new ConsolidatePlan.Options());
        eq("Lecture 3", p.boxDir);
        eq(Collections.singletonList("Late.png -> Lecture 3/Late.png"), moveStrings(p));
    }

    static void usage() {
        UsageMap u = new UsageMap();
        u.add("A.joyproject", "x.png");
        u.add("B.joyproject", "x.png");
        u.add("A.joyproject", "y.png");
        List<String> all = Arrays.asList("A.joyproject", "x.png", "y.png", "z.png", "Supplies/Brushes/Chalk.brush.json");
        eq(Arrays.asList("z.png", "Supplies/Brushes/Chalk.brush.json"), u.unused(all));
        eq(Collections.singletonList("x.png"), u.usedByAtLeast(all, 2));
        check(u.usedByOthers("x.png", "A.joyproject"), "shared");
        check(!u.usedByOthers("y.png", "A.joyproject"), "not shared");
    }

    static void suggestions() {
        FolderIndex idx = new FolderIndex();
        for (int i = 1; i <= 19; i++) idx.put("Screen recording " + i + ".mp4", 10, 1, null, "recording");
        for (int i = 1; i <= 25; i++) idx.put("Clip " + i + ".mp4", 10, 1, null, null);
        FolderRoles roles = new FolderRoles();
        Set<FolderRoles.Role> dismissed = new HashSet<>();
        eq(0, Suggestions.check(idx, roles, dismissed).size());
        idx.put("Screen recording 20.mp4", 10, 1, null, "recording");
        List<Suggestions.Suggestion> s = Suggestions.check(idx, roles, dismissed);
        eq(1, s.size());
        eq(FolderRoles.Role.RECORDINGS, s.get(0).role);
        eq(20, s.get(0).files.size());
        dismissed.add(FolderRoles.Role.RECORDINGS);
        eq(0, Suggestions.check(idx, roles, dismissed).size());
        dismissed.clear();
        roles.set(FolderRoles.Role.RECORDINGS, "Recordings");
        eq(0, Suggestions.check(idx, roles, dismissed).size());
    }

    static void suggestionsNotForMainWork() {
        // Someone who mostly records: recordings are their work, not clutter. No folder offered.
        FolderIndex idx = new FolderIndex();
        for (int i = 1; i <= 60; i++) idx.put("Screen recording " + i + ".mp4", 10, 1, null, "recording");
        for (int i = 1; i <= 10; i++) idx.put("Clip " + i + ".mp4", 10, 1, null, null);
        Set<FolderRoles.Role> none = new HashSet<>();
        eq(0, Suggestions.check(idx, new FolderRoles(), none).size());
        // Exactly half is still their main work.
        for (int i = 11; i <= 60; i++) idx.put("Clip " + i + ".mp4", 10, 1, null, null);
        eq(0, Suggestions.check(idx, new FolderRoles(), none).size());
        idx.put("Clip 61.mp4", 10, 1, null, null);
        eq(1, Suggestions.check(idx, new FolderRoles(), none).size());
    }

    static void suggestionsByName() {
        // The recorder writes straight into the folder, so its files are known by name, not origin.
        FolderIndex idx = new FolderIndex();
        for (int i = 1; i <= 20; i++) idx.put("Camera 2026-10-13 23." + (10 + i) + ".mp4", 10, 1, null, null);
        for (int i = 1; i <= 21; i++) idx.put("Picture " + i + ".png", 10, 1, null, null);
        idx.put("Old/Camera 2026-01-01 10.00.mp4", 10, 1, null, null);
        idx.put("Recordings/Camera 2026-10-13 23.11.mp4", 10, 1, null, null);
        Set<FolderRoles.Role> none = new HashSet<>();
        eq(0, Suggestions.check(idx, new FolderRoles(), none).size());
        List<Suggestions.Suggestion> s = Suggestions.check(idx, new FolderRoles(), none, n -> n.startsWith("Camera "));
        eq(1, s.size());
        eq(20, s.get(0).files.size());
        List<String> all = new ArrayList<>();
        for (FolderIndex.Item it : idx.items()) all.add(it.path);
        ConsolidatePlan p = Suggestions.plan(s.get(0), all);
        eq("Recordings", p.boxDir);
        eq(20, p.moves.size());
        boolean clashRenamed = false;
        for (ConsolidatePlan.Move m : p.moves) {
            check(m.to.startsWith("Recordings/"), "into Recordings: " + m);
            if (m.from.equals("Camera 2026-10-13 23.11.mp4")) clashRenamed = !m.to.equals("Recordings/Camera 2026-10-13 23.11.mp4");
        }
        check(clashRenamed, "a name already in Recordings gets a number");
    }

    static void prepareAndAdd() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        String dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.BRUSH);
        eq("Supplies/Brushes", dir);
        eq("Supplies", jf.roles.get(FolderRoles.Role.SUPPLIES));
        check(fs.stat("Supplies/Brushes").dir, "folder made");
        eq("Supplies", JoyFolder.open(fs).roles.get(FolderRoles.Role.SUPPLIES));   // persisted
        String a = jf.addFile("", "photo.jpg", in("one"), "share-in");
        String b = jf.addFile("", "Photo.jpg", in("two"), "share-in");
        eq("photo.jpg", a);
        eq("Photo 2.jpg", b);
        eq("share-in", jf.index.get(b).origin);
        check(jf.index.get(b).fingerprint != null, "fingerprinted on add");
        eq("", jf.prepareDir(Placement.What.RECORDING, null, null, null));
    }

    /** FILE-1, large share-ins: a big copy reports progress, never keeps a half file, and says "out of room" in plain words. */
    static void largeShareIn() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        // 5 MB streamed through: progress rises, ends at the full size, and arrives a few times, not 20 000
        final int size = 5 * 1024 * 1024 + 123;
        byte[] data = new byte[size];
        for (int i = 0; i < size; i++) data[i] = (byte) (i * 31);
        final java.util.List<Long> seen = new java.util.ArrayList<>();
        String rel = jf.addFile("", "big clip.mp4", new java.io.ByteArrayInputStream(data), "share-in", seen::add);
        eq("big clip.mp4", rel);
        eq((long) size, fs.stat(rel).size);
        check(seen.size() >= 4 && seen.size() <= 8, "progress is reported a handful of times: " + seen.size());
        boolean rising = true;
        for (int i = 1; i < seen.size(); i++) rising &= seen.get(i) > seen.get(i - 1);
        check(rising, "progress only goes up");
        eq((long) size, seen.get(seen.size() - 1));

        // a source that fails part way (here: no room left) leaves no half-written file and the error survives
        java.io.InputStream failing = new java.io.InputStream() {
            long given = 0;
            @Override public int read() throws IOException { throw new IOException("unused"); }
            @Override public int read(byte[] b, int off, int len) throws IOException {
                if (given > 600 * 1024) throw new IOException("write failed: ENOSPC (No space left on device)");
                int n = Math.min(len, 128 * 1024);
                given += n;
                return n;
            }
        };
        IOException thrown = null;
        try {
            jf.addFile("", "second.mp4", failing, "share-in");
        } catch (IOException e) {
            thrown = e;
        }
        check(thrown != null, "the failure is not swallowed");
        check(fs.stat("second.mp4") == null, "no half file under the real name");
        boolean tmpLeft = false;
        for (JoyFs.Entry e : fs.list("")) tmpLeft |= e.name.endsWith(".tmp") || e.name.startsWith("second");
        check(!tmpLeft, "no temporary file left behind");
        check(thrown != null && SpaceErrors.isOutOfSpace(thrown), "the failure is recognised as out of space");
        check(SpaceErrors.plain(thrown).startsWith("the phone ran out of room"), "and said plainly: " + SpaceErrors.plain(thrown));

        // out-of-space is found through a cause chain, and other errors keep their own words
        check(SpaceErrors.isOutOfSpace(new RuntimeException("wrapper", new IOException("No space left on device"))), "cause chain");
        check(SpaceErrors.isOutOfSpace(new IOException("Not enough storage space")), "another phrasing");
        check(!SpaceErrors.isOutOfSpace(new IOException("couldn't read the shared file")), "an ordinary failure is not 'out of room'");
        eq("couldn't read the shared file", SpaceErrors.plain(new IOException("couldn't read the shared file")));
        eq("an unknown problem", SpaceErrors.plain(new IOException()));
        eq("an unknown problem", SpaceErrors.plain(null));
        // LIB-HUNT: a file that has gone, and work inside the folder, in words that fit
        eq("it isn't there any more", SpaceErrors.plain(new java.io.FileNotFoundException("/storage/emulated/0/a.jpg: open failed: ENOENT (No such file or directory)")));
        check(SpaceErrors.plain(new java.io.FileNotFoundException("/a.jpg: open failed: EACCES (Permission denied)")).startsWith("the app it came from"), "refused, not gone");
        check(!SpaceErrors.plainHere(new IOException("ENOSPC")).contains("share"), "nothing was shared");
        eq("your Joy Creator folder can't be reached right now", SpaceErrors.plainHere(new SecurityException("Permission Denial")));
        eq("\u201Ca.jpg\u201D wasn't saved: why", ShareInRoute.notSavedWords(Arrays.asList("a.jpg"), "why"));
        // files that failed for different reasons: each with its own, not all with the first one's
        java.util.Map<String, java.util.List<String>> why = new java.util.LinkedHashMap<>();
        why.put("it is empty", Arrays.asList("a.jpg"));
        why.put("only part came", Arrays.asList("b.jpg", "c.jpg"));
        eq("3 weren't saved. a.jpg: it is empty. b.jpg, c.jpg: only part came", ShareInRoute.notSavedWords(why));
        why.remove("it is empty");
        eq("2 weren't saved: b.jpg, c.jpg. Why: only part came", ShareInRoute.notSavedWords(why));
        eq("2 weren't saved: a.jpg, b.jpg. Why: why", ShareInRoute.notSavedWords(Arrays.asList("a.jpg", "b.jpg"), "why"));
        // a refused read says so in plain words, never the system's "has no access to content://..." (12-09)
        String refused = SpaceErrors.plain(new SecurityException("com.fadcam.beta has no access to content://media/external/images/media/1"));
        check(refused.startsWith("the app it came from didn't let Joy Creator read it"), "refused read in plain words: " + refused);
        check(!refused.contains("content://"), "no link on screen");
        check(SpaceErrors.isRefusedRead(new RuntimeException("wrapper", new SecurityException("x"))), "refused read through a cause chain");
        check(!SpaceErrors.isRefusedRead(new IOException("couldn't read the shared file")), "an ordinary failure is not a refused read");
    }

    /** FILE-1, Space's "Move unused to Trash": a file now in use is left alone; one failure does not stop or hide the rest. */
    static void trashBatch() throws Exception {
        // plan: ticked only, and never a file a project uses NOW
        java.util.List<String> paths = java.util.Arrays.asList("a.mp4", "b.mp4", "c.mp4", "d.mp4");
        java.util.Set<String> usedNow = new java.util.HashSet<>(java.util.Arrays.asList("b.mp4"));
        TrashBatch.Plan plan = TrashBatch.plan(paths, new boolean[]{true, true, false, true}, usedNow);
        eq("[a.mp4, d.mp4]", plan.toTrash.toString());
        eq("[b.mp4]", plan.inUse.toString());
        eq("[]", TrashBatch.plan(paths, new boolean[]{false, false, false, false}, usedNow).toTrash.toString());
        eq("[a.mp4, b.mp4]", TrashBatch.plan(paths, new boolean[]{true, true}, null).toTrash.toString());   // short tick list, no use list

        // run: three real files plus one that is gone; the middle one fails to move; the others still go and the index is saved
        final FileJoyFs real = tempFs();
        for (String n : new String[]{"one.mp4", "two bad.mp4", "three.mp4"}) {
            try (java.io.OutputStream o = real.create(n)) { o.write(new byte[]{1, 2, 3}); }
        }
        JoyFs flaky = (JoyFs) java.lang.reflect.Proxy.newProxyInstance(JoyFs.class.getClassLoader(), new Class[]{JoyFs.class},
                (proxy, method, args) -> {
                    try {
                        if (method.getName().equals("moveAs") && args != null && String.valueOf(args[0]).contains("bad")) {
                            throw new IOException("write failed: ENOSPC (No space left on device)");
                        }
                        return method.invoke(real, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        JoyFolder jf = JoyFolder.open(flaky);
        jf.index.scan(jf.fs);
        TrashBatch.Result r = TrashBatch.run(jf, java.util.Arrays.asList("one.mp4", "gone.mp4", "two bad.mp4", "three.mp4"), T);
        eq("[one.mp4, three.mp4]", r.moved.toString());
        eq(1, r.missing);
        eq(1, r.failed.size());
        check(r.failed.get(0).equals("two bad.mp4"), "the failing file is named: " + r.failed);
        check(r.failedWhy.get(0).startsWith("the phone ran out of room"), "and why, in plain words: " + r.failedWhy.get(0));
        check(real.stat("one.mp4") == null && real.stat("three.mp4") == null, "the two that could move are out of the folder");
        check(real.stat("two bad.mp4") != null, "the one that could not move is still where it was, not lost");
        eq(2, JoyFolder.open(real).trashItems().size());   // both are listed in Trash after a fresh open: the log and index were saved

        // the sentence
        String said = TrashBatch.summary(r, 1);
        check(said.contains("2 files moved to Trash"), said);
        check(said.contains("1 file was left because a project uses it now"), said);
        check(said.contains("Couldn't move two bad.mp4") && said.contains("Nothing was lost"), said);
        eq("1 file moved to Trash. Put them back from Settings \u2192 Trash.", TrashBatch.summary(oneMoved(), 0));
        eq("Nothing needed moving.", TrashBatch.summary(new TrashBatch.Result(), 0));
        check(TrashBatch.summary(new TrashBatch.Result(), 3).equals("3 files were left because a project uses them now."), "all in use");
    }

    private static TrashBatch.Result oneMoved() {
        TrashBatch.Result r = new TrashBatch.Result();
        r.moved.add("x.mp4");
        return r;
    }

    /**
     * STU-7 (11-23) saw "Could not move .joycreator/index.json.joytmp into place" during an export. The folder is opened
     * more than once (each screen and service has its own handle), and the write lock was per handle, so two handles
     * writing the same file at once took each other's temp file. One lock for the process fixes it.
     */
    static void twoWritersOneFile() throws Exception {
        final FileJoyFs real = tempFs();
        final JoyFolder a = JoyFolder.open(real);
        final JoyFolder b = JoyFolder.open(tempHandleOn(real));
        final java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        Thread[] ts = new Thread[2];
        for (int t = 0; t < 2; t++) {
            final JoyFolder jf = t == 0 ? a : b;
            final byte[] body = (t == 0 ? "from-a-" : "from-b-").getBytes(StandardCharsets.UTF_8);
            ts[t] = new Thread(() -> {
                try { for (int i = 0; i < 400 && failure.get() == null; i++) jf.writeAtomic(".joycreator/index.json", body); }
                catch (Throwable e) { failure.compareAndSet(null, e); }
            });
        }
        for (Thread t : ts) t.start();
        for (Thread t : ts) t.join();
        check(failure.get() == null, "two handles writing one file: " + failure.get());
        String now = new String(a.readAll(".joycreator/index.json"), StandardCharsets.UTF_8);
        check(now.equals("from-a-") || now.equals("from-b-"), "the file is one whole write, not a mix: " + now);
    }

    /** A second, independent handle on the same directory (as a second screen or service gets). */
    private static FileJoyFs tempHandleOn(FileJoyFs fs) throws IOException {
        return new FileJoyFs(fs.root());
    }

    // ── one shared file, however it arrives (ShareInCopy, 12-25) ─────────

    static byte[] fileOf(int size, int seed, int... head) {
        byte[] b = new byte[size];
        for (int i = 0; i < size; i++) b[i] = (byte) (i * 31 + seed);
        for (int i = 0; i < head.length; i++) b[i] = (byte) head[i];
        return b;
    }

    static ShareInCopy.Got shareIn(JoyFolder jf, String name, String typeEnding, long size, byte[] data) throws IOException {
        return ShareInCopy.bring(jf, "", name, typeEnding, "Files", T, UTC, size,
                () -> new java.io.ByteArrayInputStream(data), false, null);
    }

    static int filesIn(FileJoyFs fs) throws IOException {
        int n = 0;
        for (JoyFs.Entry e : fs.list("")) if (!e.dir) n++;
        return n;
    }

    static void shareEmpty() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        for (long said : new long[]{0, -1, 900}) {
            String why = null;
            try {
                shareIn(jf, "Holiday.mp4", ".mp4", said, new byte[0]);
            } catch (IOException e) {
                why = SpaceErrors.plain(e);
            }
            check(why != null && why.contains("empty"), "said to be " + said + " bytes: says it is empty: " + why);
            eq(0, filesIn(fs));
        }
        eq("Holiday.mp4", shareIn(jf, "Holiday.mp4", null, 0, fileOf(500, 1)).rel);   // said to be 0, but it is not
    }

    static void shareNoSize() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        for (int size : new int[]{700, 400 * 1024}) {
            byte[] data = fileOf(size, 7);
            int before = filesIn(fs);
            ShareInCopy.Got one = shareIn(jf, "Beach.jpg", ".jpg", -1, data), two = shareIn(jf, "Beach.jpg", ".jpg", -1, data);
            check(!one.already && two.already, "the second is known (" + size + ")");
            eq(one.rel, two.rel);
            eq(before + 1, filesIn(fs));
            check(jf.index.get(one.rel) != null, "still in the folder's list");
            check(shareIn(jf, "Again.jpg", ".jpg", size, data).already, "and with a size too");
            // the same size, one byte different (in the big one, between the parts that are sampled): another file, kept
            byte[] near = data.clone();
            near[size > 200 * 1024 ? 100 * 1024 : 5] ^= 1;
            check(!shareIn(jf, "Near.jpg", ".jpg", -1, near).already, "nearly the same is another file (" + size + ")");
            eq(before + 2, filesIn(fs));
        }
    }

    static void shareWrongSize() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        // more came than was said: all of it came, so it is kept
        eq("Long.jpg", shareIn(jf, "Long.jpg", null, 100, fileOf(900, 1)).rel);
        // less came than was said: half a file, and not kept
        String why = null;
        try {
            shareIn(jf, "Short.jpg", null, 5000, fileOf(900, 2));
        } catch (IOException e) {
            why = SpaceErrors.plain(e);
        }
        check(why != null && why.contains("part of it"), "says only part came: " + why);
        eq(1, filesIn(fs));
        // the same for a large one, whose middle and end are looked at first (emulator 51785276027: "File ended early")
        why = null;
        try {
            shareIn(jf, "Half film.mp4", null, 500_000, fileOf(100_000, 4));
        } catch (IOException e) {
            why = SpaceErrors.plain(e);
        }
        check(why != null && why.contains("part of it"), "a large one too: " + why);
        eq(1, filesIn(fs));
        // an original that is to be removed goes only for a copy of exactly the size it said
        boolean threw = false;
        try {
            ShareInCopy.bring(jf, "", "Move.jpg", null, null, T, UTC, 100,
                    () -> new java.io.ByteArrayInputStream(fileOf(900, 3)), true, null);
        } catch (IOException e) {
            threw = true;
        }
        check(threw, "a move is stricter");
        eq(1, filesIn(fs));
    }

    static final int[] PNG = {0x89, 'P', 'N', 'G', 13, 10, 26, 10}, JPG = {0xFF, 0xD8, 0xFF, 0xE0},
            MP4 = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'}, M4A = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'M', '4', 'A', ' '},
            HEIC = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c'}, MP3 = {'I', 'D', '3', 4, 0},
            WAV = {'R', 'I', 'F', 'F', 1, 1, 1, 1, 'W', 'A', 'V', 'E'}, WEBP = {'R', 'I', 'F', 'F', 1, 1, 1, 1, 'W', 'E', 'B', 'P'};

    static void shareNamedByBytes() throws IOException {
        JoyFolder jf = JoyFolder.open(tempFs());
        eq("Holiday.mp4", shareIn(jf, "Holiday", null, -1, fileOf(600, 1, MP4)).rel);             // no type
        eq("Holiday.png", shareIn(jf, "Holiday", ".jpg", -1, fileOf(600, 2, PNG)).rel);           // the wrong type
        eq("Dr. Smith talk.mp4", shareIn(jf, "Dr. Smith talk", ".mp4", -1, fileOf(600, 3, MP4)).rel);   // a dot in the name is no ending
        eq("Clip.jpg", shareIn(jf, "Clip.tmp", null, -1, fileOf(600, 4, JPG)).rel);               // an ending that says nothing
        eq("Film.mp4", shareIn(jf, "Film.jpg", ".jpg", -1, fileOf(600, 5, MP4)).rel);             // a film called a picture
        eq("Old.avi", shareIn(jf, "Old.avi", ".avi", -1, fileOf(600, 6)).rel);                    // nothing we know: left as it is
        eq("Cat.JPEG", shareIn(jf, "Cat.JPEG", ".jpg", -1, fileOf(600, 7, PNG)).rel);         // a picture either way: its own name
        eq("Tune.m4a", shareIn(jf, "Tune.m4a", ".mp4", -1, fileOf(600, 8, MP4)).rel);             // sound in a film's wrapping
        eq("Mystery", shareIn(jf, "Mystery", null, -1, fileOf(600, 9)).rel);
        eq("From Files 2026-10-13 14.32.jpg", shareIn(jf, "", null, -1, fileOf(600, 10, JPG)).rel);
        eq("My. notes.md", shareIn(jf, "My. notes", ".md", -1, fileOf(600, 11)).rel);
        Object[][] kinds = {{PNG, ".png"}, {JPG, ".jpg"}, {MP4, ".mp4"}, {M4A, ".m4a"}, {HEIC, ".heic"}, {MP3, ".mp3"}, {WAV, ".wav"}, {WEBP, ".webp"},
                {new int[]{'G', 'I', 'F', '8', '9', 'a'}, ".gif"}, {new int[]{0x1A, 0x45, 0xDF, 0xA3}, ".mkv"}, {new int[]{'O', 'g', 'g', 'S'}, ".ogg"},
                {new int[]{'f', 'L', 'a', 'C'}, ".flac"}, {new int[]{'%', 'P', 'D', 'F'}, null}, {new int[0], null}};
        for (Object[] k : kinds) {
            byte[] b = fileOf(64, 12, (int[]) k[0]);
            eq(k[1], ShareInCopy.endingOf(b, b.length));
            ShareInCopy.endingOf(b, 3);   // a very short file is no trouble
        }
        // and where it goes: a film with no ending, called just "a file", is not turned away
        eq(ShareInRoute.Home.MEDIA, ShareInRoute.of("1000004521", "application/octet-stream", ".mp4"));
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("1000004521", "application/octet-stream", null));
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("Invoice.pdf", "application/pdf", null));
    }

    static void shareTakenBack() throws IOException {
        FileJoyFs fs = tempFs();
        JoyFolder jf = JoyFolder.open(fs);
        byte[] data = fileOf(900 * 1024, 1, MP4);
        for (int after : new int[]{0, 700 * 1024}) {      // before the first byte, and well into it
            for (long said : new long[]{-1, data.length}) {
                RuntimeException threw = null;
                try {
                    ShareInCopy.bring(jf, "", "Film.mp4", null, null, T, UTC, said, () -> new java.io.ByteArrayInputStream(data) {
                        @Override public synchronized int read(byte[] b, int off, int len) {
                            if (pos >= after) throw new SecurityException("Permission Denial: opening provider");
                            return super.read(b, off, Math.min(len, after - pos));
                        }
                    }, false, null);
                } catch (RuntimeException e) {
                    threw = e;
                }
                check(threw != null && SpaceErrors.plain(threw).startsWith("the app it came from"), "said plainly, after " + after);
                eq(0, filesIn(fs));
            }
        }
        // the app closed the pipe under us, or the card can't hold it: no system words
        for (String m : new String[]{"read failed: EIO (I/O error)", "write failed: EPIPE (Broken pipe)", "write failed: EFBIG (File too large)",
                "Remote side detected error: permission taken back",
                "Remote error: permission taken back", "Remote side is dead"}) {
            String said = SpaceErrors.plain(new IOException(m));
            check(!said.contains("failed: E") && !said.contains("Remote "), "no system words: " + said);
        }
    }

    static void shareLinkNames() {
        eq("Beach.jpg", ShareInCopy.nameInLink("primary:DCIM/Camera/Beach.jpg"));
        eq("Beach.jpg", ShareInCopy.nameInLink("Beach.jpg"));
        eq("", ShareInCopy.nameInLink("image:1234"));
        eq("", ShareInCopy.nameInLink("1234"));
        eq("", ShareInCopy.nameInLink(null));
    }

    // ── share-in routes (DR4-c) ──────────────────────────────────────────

    static void shareInRoutes() {
        ShareInRoute.Home d = ShareInRoute.Home.DRAWING, l = ShareInRoute.Home.LOOK, m = ShareInRoute.Home.MEDIA;
        // drawings, by name, whatever type the sender declared
        // An app sharing very many files at once: 200 photos on purpose go straight in, and the list stays short.
        eq(false, ShareInRoute.askFirst(200));
        eq(true, ShareInRoute.askFirst(501));
        java.util.List<String> photos = new java.util.ArrayList<>();
        for (int i = 1; i <= 200; i++) photos.add("p" + i);
        eq("p1\np2\np3\np4\np5\np6\nand 194 more", ShareInRoute.named(photos));
        eq("p1\np2\np3\np4\np5\np6\np7", ShareInRoute.named(photos.subList(0, 7)));
        eq(d, ShareInRoute.of("Dino walk.joybrush", "application/octet-stream"));
        eq(d, ShareInRoute.of("Dino walk.JOYBRUSH", "application/zip"));
        eq(d, ShareInRoute.of("1000004521.joybrush", null));
        // looks: every look ending FileKind lists
        for (String n : new String[]{"Neon.vis.json", "Pink tube.text.json", "Warm.grade.json", "Lower third.caption.json",
                "Beat.waveform.json", "Part.vispart.json", "Teal orange.cube"}) {
            eq(l, ShareInRoute.of(n, "application/octet-stream"));
        }
        // packs go to the pack screen
        eq(ShareInRoute.Home.PACK, ShareInRoute.of("Neon nights.joypack", "application/zip"));
        // pictures, clips and sounds are the old share-in, with or without a name that says so
        eq(m, ShareInRoute.of("My cat.jpg", "image/jpeg"));
        eq(m, ShareInRoute.of("1000004521", "image/png"));
        eq(m, ShareInRoute.of("clip.mp4", "video/mp4"));
        eq(m, ShareInRoute.of("tune", "audio/mpeg"));
        eq(m, ShareInRoute.of("scan.png", "application/octet-stream"));
        eq(m, ShareInRoute.of("something", null));   // nothing known at all: as before
        // BIM-g: brush files are never filed as media, even with no type at all; the refusal says where they go
        for (String n : new String[]{"Inks.abr", "Pen.BRUSH", "Set.brushset", "Pen.kpp", "Pack.bundle", "Soft.myb"}) {
            eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of(n, null));
            eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of(n, "application/octet-stream"));
        }
        eq(false, ShareInRoute.isBrushFile(".abr"));
        eq(false, ShareInRoute.isBrushFile(null));
        eq(true, ShareInRoute.leftAloneWords(java.util.Arrays.asList("Inks.abr")).endsWith("Brushes, then Import."));
        eq(false, ShareInRoute.leftAloneWords(java.util.Arrays.asList("Invoice.pdf")).contains("Import"));
        // things Joy Creator does not keep here
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("Invoice.pdf", "application/pdf"));
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("notes.json", "application/json"));
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of("archive.zip", "application/zip"));
        // a bare ending is not a name
        eq(ShareInRoute.Home.UNSUPPORTED, ShareInRoute.of(".joybrush", "application/octet-stream"));
    }

    static void shareInHomes() throws Exception {
        FolderRoles none = new FolderRoles();
        eq("", ShareInRoute.dirFor(ShareInRoute.Home.DRAWING, null, none));
        eq("Supplies/Looks", ShareInRoute.dirFor(ShareInRoute.Home.LOOK, null, none));
        // a drawing or look never follows an open project; media still does
        eq("", ShareInRoute.dirFor(ShareInRoute.Home.DRAWING, "Client A/Promo.joyproject", none));
        eq("Supplies/Looks", ShareInRoute.dirFor(ShareInRoute.Home.LOOK, "Client A/Promo.joyproject", none));
        eq("Client A", ShareInRoute.dirFor(ShareInRoute.Home.MEDIA, "Client A/Promo.joyproject", none));
        eq(null, ShareInRoute.dirFor(ShareInRoute.Home.PACK, null, none));
        // a Supplies folder the user named differently is honoured
        FolderRoles named = new FolderRoles();
        named.set(FolderRoles.Role.SUPPLIES, "My supplies");
        eq("My supplies/Looks", ShareInRoute.dirFor(ShareInRoute.Home.LOOK, null, named));

        // end to end on a real folder: lands readable, shows in the index as the right kind, a clash is numbered
        JoyFolder jf = JoyFolder.open(tempFs());
        String ldir = jf.prepareDir(ShareInRoute.placementOf(ShareInRoute.Home.LOOK), null, null,
                ShareInRoute.kindOf(ShareInRoute.Home.LOOK));
        eq("Supplies/Looks", ldir);
        String name = ReadableNames.forShareIn("Neon.vis.json", "Drive", T, UTC, null);
        eq("Neon.vis.json", name);
        String a = jf.addFile(ldir, name, new ByteArrayInputStream("{\"a\":1}".getBytes(StandardCharsets.UTF_8)), "share-in");
        String b = jf.addFile(ldir, name, new ByteArrayInputStream("{\"a\":2}".getBytes(StandardCharsets.UTF_8)), "share-in");
        eq("Supplies/Looks/Neon.vis.json", a);
        eq("Supplies/Looks/Neon 2.vis.json", b);
        eq(FileKind.LOOK, FileKind.of(Placement.nameOf(b)));
        String ddir = jf.prepareDir(ShareInRoute.placementOf(ShareInRoute.Home.DRAWING), null, null,
                ShareInRoute.kindOf(ShareInRoute.Home.DRAWING));
        eq("", ddir);
        String dn = ReadableNames.forShareIn("1000004521.joybrush", "WhatsApp", T, UTC, null);
        eq("From WhatsApp 2026-10-13 14.32.joybrush", dn);
        String dr = jf.addFile(ddir, dn, new ByteArrayInputStream(new byte[]{1, 2, 3}), "share-in");
        eq(FileKind.DRAWING, FileKind.of(Placement.nameOf(dr)));
    }

    // ── helpers ──────────────────────────────────────────────────────────

    interface Body { void run() throws Exception; }

    static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("FAIL  " + name + "\n      " + t);
        }
    }

    /** A project's copy cut off half way (a phone that switched off, a sync that stopped) is no reason to offer its films. */
    static void damagedCopyNames() {
        List<String> all = Arrays.asList("Clips/beach.mp4", "Recordings/Mum's birthday & cake.mp4", "Clips/other.mp4", "Clips/last.mp4");
        String whole = "{\"clips\":[],\"joyFolder\":{\"files\":{\"Clips/beach.mp4\":{},\"Recordings/Mum\\u0027s birthday \\u0026 cake.mp4\":{},"
                + "\"Clips/last.mp4\":{\"size\":12";
        eq(Arrays.asList("Clips/beach.mp4", "Recordings/Mum's birthday & cake.mp4", "Clips/last.mp4"), UsageMap.namedIn(whole, all));
        eq(Arrays.asList("Clips/beach.mp4"), UsageMap.namedIn(whole.substring(0, whole.indexOf("Mum")), all));
        eq(new ArrayList<String>(), UsageMap.namedIn("", all));
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static FileJoyFs tempFs() throws IOException {
        File dir = Files.createTempDirectory("joyfolder").toFile();
        dir.deleteOnExit();
        return new FileJoyFs(dir);
    }

    static void write(JoyFs fs, String rel, String text) throws IOException {
        writeBytes(fs, rel, text.getBytes(StandardCharsets.UTF_8));
    }

    static void writeBytes(JoyFs fs, String rel, byte[] b) throws IOException {
        try (OutputStream out = fs.create(rel)) {
            out.write(b);
        }
    }

    static void spaceBar() {
        long gb = 1L << 30;
        long[][] all = {{18 * gb, 7 * gb, 4 * gb, 3 * gb, 0, 0, 0, 2 * gb, 41 * gb}, {1, 1, 1, 1, 1, 1, 1, 1, 200 * gb},
                {0, 0, 0, 0, 0, 0, 0, 0, 5}, {5, 0, 0, 0, 0, 0, 0, 0, 0}, {1, 900 * gb, 2, 900 * gb, 3, 4, 5, 6, 0}};
        for (long[] b : all) {
            for (float width : new float[]{900, 200, 60, 40}) {
                float[] w = SpaceParts.widths(b, width, 3, 4);
                float sum = 0;
                int n = 0;
                for (int i = 0; i < b.length; i++) {
                    check((b[i] > 0) == (w[i] > 0), "a part that is there has a width, one that is not has none");
                    check(b[i] == 0 || width < 100 || w[i] >= 3.999f, "wide enough to see: " + w[i]);
                    if (b[i] > 0) { sum += w[i]; n++; }
                }
                check(Math.abs(sum + 3 * (n - 1) - width) < 0.1, "fills the bar: " + sum + " of " + width);
            }
        }
        eq(0f, SpaceParts.widths(new long[9], 900, 3, 4)[0]);
    }

    static void spaceWords() {
        eq(SpaceParts.Part.PROJECTS, SpaceParts.partOf("a.joyproject", "recording", true));
        eq(SpaceParts.Part.EXPORTS, SpaceParts.partOf("a.mp4", "export", true));
        eq(SpaceParts.Part.FILMS, SpaceParts.partOf("Camera 2026-12-09 11.30.mp4", null, true));
        eq(SpaceParts.Part.FILMS, SpaceParts.partOf("a.mp4", "recording", false));
        eq(SpaceParts.Part.PICTURES, SpaceParts.partOf("a.mp4", null, false));
        eq(SpaceParts.Part.OTHER, SpaceParts.partOf("a.xyz", null, false));
        SpaceParts p = new SpaceParts();
        p.add(SpaceParts.Part.OTHER, -5);
        p.add(SpaceParts.Part.OTHER, 7);
        eq(7L, p.of(SpaceParts.Part.OTHER));
        eq(SpaceParts.Unit.UNKNOWN, SpaceParts.unit(-1));
        eq(SpaceParts.Unit.NONE, SpaceParts.unit(59));
        eq(SpaceParts.Unit.MINUTES, SpaceParts.unit(3599));
        eq(59, SpaceParts.count(3599));
        eq(SpaceParts.Unit.HOURS, SpaceParts.unit(172_799));
        eq(47, SpaceParts.count(172_799));
        eq(2, SpaceParts.count(172_800));
    }

    static String read(FileJoyFs fs, String rel) throws IOException {
        return new String(Files.readAllBytes(new File(fs.root(), rel).toPath()), StandardCharsets.UTF_8);
    }

    static List<String> topFiles(JoyFs fs) throws IOException {
        List<String> out = new ArrayList<>();
        for (JoyFs.Entry e : fs.list("")) if (!e.dir) out.add(e.name);
        Collections.sort(out);
        return out;
    }

    static List<String> moveStrings(ConsolidatePlan p) {
        List<String> out = new ArrayList<>();
        for (ConsolidatePlan.Move m : p.moves) out.add(m.toString());
        return out;
    }

    static ByteArrayInputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }
}
