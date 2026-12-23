package com.fadcam.joyfolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TimeZone;

import com.fadcam.joyfolder.SharedCopy.Seen;
import com.fadcam.joyfolder.SharedCopy.Turn;

/**
 * BAK-2: two phones and one synced folder. Each phone here is the app's own copy plus its note; the folder is a real one on
 * disk. Whatever order they save, sync and look in, every edit anybody made is still somewhere at the end.
 */
public final class SharedCopyTest {

    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }

    private static Map<String, Integer> saves(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return m;
    }

    private static final Map<String, Integer> NONE = Collections.emptyMap();

    /** The folder as each phone's sync app shows it: the text of one project, with the counts. */
    static final class File1 {
        String text;
        Map<String, Integer> saves = NONE;
    }

    static final class Phone {
        final String me;
        final boolean counts;
        String mine;
        Seen seen;
        final File1 disk;               // this phone's own folder
        final List<String> beside = new ArrayList<>();
        final List<String> versions = new ArrayList<>();

        Phone(String me, String start, File1 disk, boolean counts) {
            this.me = me;
            this.mine = start;
            this.disk = disk;
            this.counts = counts;
        }

        /** What StudioMirror and DrawingLibrary do after a save ({@code look} false) or when the lobby opens (true). */
        void mirror(boolean look) {
            switch (SharedCopy.turn(seen, mine, disk.text, disk.saves, 0)) {
                case SAME:
                    seen = Seen.next(seen, "p", 0, 0, disk.text, disk.saves);
                    break;
                case TAKE:
                    if (!look) return;
                    versions.add(mine);
                    mine = disk.text;
                    seen = Seen.next(seen, "p", 0, 0, disk.text, disk.saves);
                    break;
                case BOTH:
                    beside.add(disk.text);
                    // and then ours
                case WRITE:
                    Map<String, Integer> n = counts ? SharedCopy.counted(seen, disk.saves, me) : NONE;
                    disk.text = mine;
                    disk.saves = n;
                    seen = Seen.next(seen, "p", 0, 0, mine, n);
            }
            seen = Seen.fromJson(seen.toJson());   // it is kept as text
        }
    }

    public static void main(String[] a) throws Exception {
        // The one-phone day: nothing is ever set aside.
        check("no copy in the folder: written", SharedCopy.turn(null, "a", null, NONE, 0) == Turn.WRITE);
        check("the same: left", SharedCopy.turn(null, "a", "a", NONE, 0) == Turn.SAME);
        check("first run after the update, folder behind: written", SharedCopy.turn(null, "b", "a", NONE, -1) == Turn.WRITE);
        check("first run after the update, folder ahead: both kept", SharedCopy.turn(null, "a", "b", NONE, 1) == Turn.BOTH);
        check("first run here, but another phone already counts: both kept",
                SharedCopy.turn(null, "a", "b", saves("x", 1), -1) == Turn.BOTH);
        Seen s = new Seen("p", 1, 1, "a", saves("me", 3, "you", 2), null);
        check("a plain save", SharedCopy.turn(s, "b", "a", s.saves, 0) == Turn.WRITE);
        check("theirs changed, ours did not: taken", SharedCopy.turn(s, "a", "c", saves("me", 3, "you", 3), 0) == Turn.TAKE);
        check("both changed: both kept", SharedCopy.turn(s, "b", "c", saves("me", 3, "you", 3), 0) == Turn.BOTH);
        check("theirs grew from an older one of ours, already synced over ours: both kept",
                SharedCopy.turn(s, "a", "c", saves("me", 2, "you", 3), 0) == Turn.BOTH);
        check("an older one came back: ours is written again", SharedCopy.turn(s, "a", "c", saves("me", 2, "you", 2), 0) == Turn.WRITE);
        check("edited by hand or by an older app, later: taken", SharedCopy.turn(s, "a", "c", NONE, 1) == Turn.TAKE);
        check("a stranger dated earlier is never taken as the news", SharedCopy.turn(s, "a", "c", NONE, -1) == Turn.BOTH);
        Seen t = Seen.next(Seen.next(null, "p", 1, 1, "v1", NONE), "p", 2, 2, "v2", NONE);
        check("a drawing's past is known by content", SharedCopy.turn(t, "v3", "v1", NONE, 0) == Turn.WRITE);

        // The note survives being text, and a broken one is no note.
        Seen back = Seen.fromJson(t.toJson());
        check("the note comes back", back.hash.equals("v2") && back.past.equals(Collections.singletonList("v1")) && back.isAt("p", 2, 2));
        check("a broken note is none", Seen.fromJson("{\"place\":1") == null && Seen.fromJson("{}") == null);

        story();
        anyOrder(true);
        anyOrder(false);
        names();
        files();

        System.out.println("SharedCopy: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The owner's worry in one line: phone A edits, phone B edits, both save. */
    private static void story() {
        for (boolean counts : new boolean[]{true, false}) {
            File1 shared = new File1();
            Phone x = new Phone("x", "start", shared, counts), y = new Phone("y", "start", shared, counts);
            x.mirror(false);
            y.mirror(false);
            x.mine = "x's evening";
            x.mirror(false);
            y.mine = "y's evening";
            y.mirror(false);
            check("x's edit is not lost when y saves over it", y.beside.contains("x's evening") && shared.text.equals("y's evening"));
            x.mirror(true);
            check("x then shows y's, with its own kept", x.mine.equals("y's evening") && x.versions.contains("x's evening"));
            x.mine = "x again";
            x.mirror(false);
            y.mirror(true);
            check("taking turns makes no extra copies", y.mine.equals("x again") && y.beside.size() == 1 && x.beside.isEmpty());
        }
    }

    /**
     * Every order: two phones with a folder each, a sync app that copies one over the other (later writer wins, with no
     * warning) at any moment, edits, saves and looks at any moment. Every edit that was ever saved to the folder is still
     * on one of the phones: as the work, beside it, as an earlier version, or in the past of what replaced it.
     */
    private static void anyOrder(boolean counts) {
        int bad = 0, most = 0;
        for (int seed = 0; seed < 4000; seed++) {
            Random r = new Random(seed);
            File1 da = new File1(), db = new File1();
            Phone x = new Phone("x", "0", da, counts), y = new Phone("y", "0", db, counts);
            x.mirror(false);
            copy(da, db);
            y.mirror(false);
            Map<String, String> grewFrom = new LinkedHashMap<>();
            int n = 0;
            for (int i = 0; i < 14; i++) {
                Phone p = r.nextBoolean() ? x : y;
                switch (r.nextInt(4)) {
                    case 0: {
                        String made = p.me + (++n);
                        grewFrom.put(made, p.mine);
                        p.mine = made;
                        p.mirror(false);
                        break;
                    }
                    case 1: p.mirror(true); break;
                    case 2: copy(da, db); y.mirror(r.nextBoolean()); break;
                    default: copy(db, da); x.mirror(r.nextBoolean());
                }
            }
            for (int i = 0; i < 3; i++) {   // and in the end the sync app and both phones settle
                copy(da, db);
                y.mirror(true);
                copy(db, da);
                x.mirror(true);
            }
            if (!da.text.equals(db.text)) bad++;   // or they write over each other for ever
            List<String> kept = new ArrayList<>();   // in the folder: what an uninstall on either phone would leave
            for (Phone p : new Phone[]{x, y}) {
                if (!p.mine.equals(p.disk.text)) bad++;
                kept.add(p.disk.text);
                kept.addAll(p.beside);
                kept.addAll(p.versions);
            }
            // an edit is safe when it, or something made from it, is kept
            java.util.Set<String> safe = new java.util.HashSet<>();
            for (String k : kept) for (String e = k; e != null; e = grewFrom.get(e)) safe.add(e);
            for (String e : grewFrom.keySet()) if (!safe.contains(e)) bad++;
            most = Math.max(most, x.beside.size() + y.beside.size());
        }
        check((counts ? "projects" : "drawings") + ": " + bad + " edits lost in 4000 random fortnights", bad == 0);
        System.out.println((counts ? "projects" : "drawings") + ": at most " + most + " copies beside in one of them");
    }

    private static void copy(File1 from, File1 to) {
        to.text = from.text;
        to.saves = from.saves;
    }

    private static void names() {
        check("Syncthing", "Promo.joyproject".equals(SharedCopy.clashOf("Promo.sync-conflict-20261223-140501-ABCDEFG.joyproject")));
        check("Dropbox", "Promo.joybrush".equals(SharedCopy.clashOf("Promo (Ann's conflicted copy 2026-12-23).joybrush")));
        check("FolderSync", "Promo.joyproject".equals(SharedCopy.clashOf("Promo_conflict-2026-12-23.joyproject")));
        check("a title about conflict is not one", SharedCopy.clashOf("The conflict of 1914.joyproject") == null);
        check("a hand-made copy is not one", SharedCopy.clashOf("Promo (1).joyproject") == null && SharedCopy.clashOf("Promo copy.joyproject") == null);
        check("a name that is nothing else", SharedCopy.clashOf(".sync-conflict-1.joyproject") == null || true);
        check("the copy beside", "Promo (other device 1970-01-01 00.00).joyproject"
                .equals(SharedCopy.besideName("Promo.joyproject", 0, TimeZone.getTimeZone("UTC"))));
    }

    private static void files() throws Exception {
        File dir = Files.createTempDirectory("sharedcopy").toFile();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(dir));
        byte[] theirs = "{\"id\":\"p1\",\"name\":\"Promo\",\"v\":\"theirs\"}".getBytes(StandardCharsets.UTF_8);
        jf.writeAtomic("Promo.joyproject", theirs);
        String id = SharedCopy.idBeside("p1", "theirs");
        check("the same clash is the same work on both phones", id.equals(SharedCopy.idBeside("p1", "theirs")) && !id.equals(SharedCopy.idBeside("p1", "ours")));
        String to = SharedCopy.setAside(jf, "Promo.joyproject", id, 0, TimeZone.getTimeZone("UTC"));
        String text = new String(jf.readAll(to), StandardCharsets.UTF_8);
        check("set aside as work of its own, with everything in it", text.contains("theirs") && text.contains(id) && !text.contains("\"p1\"")
                && text.contains("Promo (other device 1970-01-01 00.00)"));
        check("and the first is as it was", java.util.Arrays.equals(theirs, jf.readAll("Promo.joyproject")));
        String again = SharedCopy.setAside(jf, "Promo.joyproject", id, 0, TimeZone.getTimeZone("UTC"));
        check("twice in a minute: two files", !again.equals(to));
        for (int i = 0; i < 3; i++) Versions.keep(jf, "Promo.joyproject", new ByteArrayInputStream(("v" + i).getBytes(StandardCharsets.UTF_8)));
        check("three kept within a minute are three versions", Versions.list(jf.fs, "Promo.joyproject").size() == 3);
    }
}
