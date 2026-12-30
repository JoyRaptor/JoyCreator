import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.LegacyFolderMove;
import com.fadcam.joyfolder.RecordingsMove;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * FR2-d, an edge-case hunt (surface/hunt-move). Every part here is a case the suite beside it does not have. Where it found
 * a fault, the check is a {@link #known} one: it passes while the fault is there and prints "KNOWN FAULT, still there", and
 * fails with "mended: turn this check round" once the fault is gone. Mended since (a720d192e9) and plain checks again: putting
 * back past one that cannot, a refused move into place, a take that grows while copied. Still known: a project that used the
 * folder's own film, tidied names, originals out of reach for one start.
 * Run: {@code bash tools/jvm-harness/run-move-hunt.sh}. It uses the pretend phone of {@link RecordingsMoveTests}.
 */
public final class RecordingsMoveHuntTests {
    static final long T0 = RecordingsMoveTests.T0, HOUR = RecordingsMoveTests.HOUR, DAY = RecordingsMoveTests.DAY;

    static void is(String what, Object got, Object want) {
        RecordingsMoveTests.is(what, got, want);
    }

    static final java.util.Set<String> told = new java.util.LinkedHashSet<>();

    /**
     * A check for a fault that is known and written up. It PASSES while the fault is there, and says so loudly, so this suite
     * can run with all the others; it FAILS the day the fault is mended. Whoever mends it turns the check round: back to is().
     */
    static void known(String what, Object got, Object right) {
        if (String.valueOf(got).equals(String.valueOf(right))) {
            RecordingsMoveTests.bad++;
            System.out.println("FAIL " + RecordingsMoveTests.part + ": " + what + ": mended: turn this check round (known -> is)");
        } else {
            RecordingsMoveTests.ok++;
            if (told.add(what)) System.out.println("KNOWN FAULT, still there: " + RecordingsMoveTests.part + ": " + what + ": " + got + ", not " + right);
        }
    }

    static void part(String name) {
        RecordingsMoveTests.part = name;
    }

    /** The folder with something happening in it: {@code before} runs ahead of every change, and may refuse it. */
    interface Before {
        void change(String what, String rel) throws IOException;
    }

    static class Meddled implements JoyFs {
        final JoyFs in;
        final Before before;

        Meddled(JoyFs in, Before before) {
            this.in = in;
            this.before = before;
        }

        @Override public List<Entry> list(String d) throws IOException { return in.list(d); }
        @Override public Entry stat(String r) throws IOException { return in.stat(r); }
        @Override public InputStream open(String r) throws IOException { return in.open(r); }
        @Override public OutputStream create(String r) throws IOException { before.change("create", r); return in.create(r); }
        @Override public boolean rename(String r, String n) throws IOException { before.change("rename", r); return in.rename(r, n); }
        @Override public boolean move(String r, String d) throws IOException { before.change("move", r); return in.move(r, d); }
        @Override public void mkdirs(String d) throws IOException { in.mkdirs(d); }
        @Override public boolean delete(String r) throws IOException { before.change("delete", r); return in.delete(r); }
    }

    static RecordingsMove open(RecordingsMoveTests.World w, Before before) throws IOException {
        return new RecordingsMove(JoyFolder.open(new Meddled(w.new Fs(), before)), LegacyFolderMove.fileStore(w.log), w);
    }

    static String state(RecordingsMoveTests.World w, String end) throws IOException {
        return RecordingsMoveTests.state(w, end);
    }

    // ── putting back ──

    /** One take whose project cannot be written just now must not keep the others from coming back. */
    static void putBackGoesOnPastOneThatCannot() throws Exception {
        part("put back: one that cannot be put back now");
        RecordingsMoveTests.World w = RecordingsMoveTests.filled();
        w.run(T0 + DAY);
        w.breakLinks = 1;                          // the first project of the oldest take cannot be written, once
        try {
            w.open().putBack(T0 + DAY + HOUR);
        } catch (IOException said) {
            // said so: fine, as long as the others came back
        }
        is("the other two are back all the same", state(w, "Joy Creator/Camera/Back/FadCam_1.mp4") + " " + state(w, "me.jpg"), "back back");
        is("their project names the one inside again", w.links.get("p3").startsWith("joy:"), false);
        w.whole("then");
        w.finish(T0 + 3 * DAY);
        w.whole("end");
        is("asked back: no original goes to the Trash on a later start", w.list().size() + " " + w.inTrash.size(), "3 0");
    }

    /** A project that used the folder's own film before the move never named the take inside: putting back leaves it be. */
    static void putBackLeavesOtherProjects() throws Exception {
        part("put back: a project that used the folder's own film");
        RecordingsMoveTests.World w = RecordingsMoveTests.filled();
        File there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        w.links.put("p9", "joy:Mine/holiday.mp4");
        w.films.put("p9", RecordingsMoveTests.sha(there));
        w.run(T0 + DAY);
        is("the move leaves it on the folder's film", w.links.get("p9"), "joy:Mine/holiday.mp4");
        w.open().putBack(T0 + DAY + HOUR);
        is("the take's own projects are back inside", w.links.get("p1").startsWith("joy:"), false);
        is("it still plays the folder's film, which is still there", w.links.get("p9") + " " + there.isFile(), "joy:Mine/holiday.mp4 true");
        w.whole("back");
    }

    /** The same when the move itself could not tell one project and took everything back at once. */
    static void aFailedMoveLeavesOtherProjects() throws Exception {
        part("a project that used the folder's own film: the move fails half-way");
        RecordingsMoveTests.World w = RecordingsMoveTests.filled();
        File there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        w.links.put("p9", "joy:Mine/holiday.mp4");
        w.films.put("p9", RecordingsMoveTests.sha(there));
        w.breakLinks = 2;                          // p1 follows, p2 cannot be written
        w.run(T0 + DAY);
        is("the take stays inside the app, and its projects with it", state(w, "FadCam/Camera/Back/FadCam_1.mp4") + " " + w.links.get("p1").startsWith("joy:") + " " + w.links.get("p2").startsWith("joy:"), "kept false false");
        is("the folder's project was not sent inside", w.links.get("p9") + " " + there.isFile(), "joy:Mine/holiday.mp4 true");
        w.whole("then");
    }

    /** Stopped between writing down who plays the folder's film and pointing the take's projects at it: asked once only. */
    static void whoPlayedItIsAskedOnce() throws Exception {
        part("a project that used the folder's own film: cut off and begun again");
        for (int at = 1; at < 12; at++) {
            RecordingsMoveTests.World w = RecordingsMoveTests.filled();
            File there = new File(w.folder, "Mine/holiday.mp4");
            there.getParentFile().mkdirs();
            Files.write(there.toPath(), "first film".getBytes("UTF-8"));
            w.links.put("p9", "joy:Mine/holiday.mp4");
            w.films.put("p9", RecordingsMoveTests.sha(there));
            w.breakLinks = at;                     // one project after another cannot be written, once
            w.run(T0 + DAY);
            w.breakLinks = 0;
            w.run(T0 + DAY + HOUR);
            w.run(T0 + DAY + 2 * HOUR);
            w.open().putBack(T0 + DAY + 3 * HOUR);
            w.open().putBack(T0 + DAY + 4 * HOUR);
            is("cut at " + at + ": the folder's project still plays the folder's film", w.links.get("p9") + " " + there.isFile(), "joy:Mine/holiday.mp4 true");
            is("cut at " + at + ": the take's own projects are inside", w.links.get("p1").startsWith("joy:") || w.links.get("p2").startsWith("joy:"), false);
            w.whole("cut " + at);
        }
    }

    // ── names ──

    /** A take keeps the name it has: the project's own rule for a file that already has its name (JoyFolder.freeSame, 12-24). */
    static void namesAreKept() throws Exception {
        part("names");
        RecordingsMoveTests.World w = new RecordingsMoveTests.World();
        StringBuilder longName = new StringBuilder("A long name ");
        while (longName.length() < 150) longName.append("that goes on ");
        String longOne = longName.toString().trim() + ".mp4";
        w.take(w.now, "Camera/Back/Dino  walk.mp4", "two spaces", T0);
        w.take(w.now, "Camera/Back/" + longOne, "a long name", T0 + 1000);
        w.finish(T0 + DAY);
        w.whole("end");
        is("two spaces stay two", w.names().contains("Dino  walk.mp4"), true);
        is("a long name is not cut", w.names().contains(longOne), true);

        part("names with odd letters");
        w = new RecordingsMoveTests.World();
        String[] odd = { "Ünï cödé ñ.mp4", "日本語 の 映画.mp4", "50%09 off %25.mp4", "a 'quoted' & (bracketed) #1.mp4", "عربى.jpg" };
        long at = T0;
        for (String n : odd) w.project(n, w.take(w.now, "Camera/Back/" + n, "film " + n, at += 1000));
        w.run(T0 + DAY);
        w.whole("copied");
        is("all in the log under their own paths", w.open().hidden().size(), odd.length);
        w.finish(T0 + 3 * DAY);
        w.whole("end");
        List<String> want = new ArrayList<>(Arrays.asList(odd));
        java.util.Collections.sort(want);
        is("arrive under their own names", w.names(), want);
        is("none left inside", w.list().size(), 0);

        part("the same name at the target");
        w = RecordingsMoveTests.filled();
        new File(w.folder, "fadcam_1.MP4").mkdirs();                       // a folder of that name, in other case
        Files.write(new File(w.folder, "ME.JPG").toPath(), "another photo".getBytes("UTF-8"));
        w.finish(T0 + DAY);
        w.whole("end");
        is("nothing is written over, nothing goes into the folder of that name", w.names(), "[FadCam_1 2.mp4, FadCam_1 3.mp4, ME.JPG, me 2.jpg]");
        is("the other photo is as it was", new String(Files.readAllBytes(new File(w.folder, "ME.JPG").toPath()), "UTF-8"), "another photo");
    }

    // ── a take written to while it moves ──

    /** A take that grows while it is copied is still being made: left for another time, as the move itself says, not put aside. */
    static void growsWhileCopied() throws Exception {
        part("a take that grows while it is copied");
        RecordingsMoveTests.World w = new RecordingsMoveTests.World();
        File f = w.take(w.now, "Camera/Back/long.mp4", "the first part of a film", T0);
        boolean[] once = { true };
        RecordingsMove.Result r = open(w, (what, rel) -> {
            if (what.equals("create") && rel.contains("move-") && once[0]) {
                once[0] = false;
                Files.write(f.toPath(), ", and more of it".getBytes("UTF-8"), StandardOpenOption.APPEND);
            }
        }).run(w.list(), T0 + DAY, false);
        w.takes.put(f.getPath(), RecordingsMoveTests.sha(f));
        is("left for later, not kept for good", r.busy + " " + r.kept + " " + state(w, "long.mp4"), "1 0 none");
        is("no half copy is left", w.names(), "[]");
        f.setLastModified(T0 + DAY);
        r = w.run(T0 + DAY + HOUR);
        is("once it is finished it goes by itself", r.copied, 1);
        w.whole("end");
    }

    // ── the folder says no ──

    /**
     * The folder refuses one change (a permission taken away, a card that hiccups), at every change in turn. Afterwards every
     * film is somewhere and every project plays; and once the person asks again, everything arrives exactly once.
     */
    static void theFolderRefusesOnce(boolean throwing) throws Exception {
        String how = throwing ? "the folder refuses a change" : "a change in the folder does not happen";
        int k = 1;
        for (; k < 400; k++) {
            part(how + ", change " + k);
            RecordingsMoveTests.World w = RecordingsMoveTests.filled();
            int[] n = { 0 };
            boolean[] hit = { false };
            String[] refused = { "" };
            final int at = k;
            JoyFs real = w.new Fs();
            JoyFs fs = throwing ? new Meddled(real, (what, rel) -> {
                if (++n[0] == at) {
                    hit[0] = true;
                    refused[0] = what + " " + rel;
                    part(how + ", change " + at + " (" + what + " " + rel + ")");
                    throw new IOException("not allowed");
                }
            }) : new Meddled(real, (what, rel) -> { }) {
                @Override public boolean rename(String r, String nn) throws IOException { return ++n[0] == at ? !(hit[0] = true) : in.rename(r, nn); }
                @Override public boolean move(String r, String d) throws IOException { return ++n[0] == at ? !(hit[0] = true) : in.move(r, d); }
                @Override public boolean delete(String r) throws IOException { return ++n[0] == at ? !(hit[0] = true) : in.delete(r); }
            };
            long t = T0 + 20 * DAY;
            try {
                RecordingsMove m = new RecordingsMove(JoyFolder.open(fs), LegacyFolderMove.fileStore(w.log), w);
                m.run(w.list(), t, false);
                m = new RecordingsMove(JoyFolder.open(fs), LegacyFolderMove.fileStore(w.log), w);
                m.run(w.list(), t + 2 * DAY, false);
            } catch (IOException said) {
                // nothing may be lost for it
            }
            w.whole("refused");
            w.finish(t + 4 * DAY);
            w.whole("later starts");
            w.open().run(w.list(), t + 20 * DAY, true);       // the person asks again
            w.finish(t + 22 * DAY);
            w.whole("asked again");
            String[] writing = new File(w.folder, ".joycreator/Writing").list();
            is("everything arrived once", w.names(), "[FadCam_1 2.mp4, FadCam_1.mp4, me.jpg]");     // also when it was the move into place
            is("nothing is left inside", w.list().size(), 0);
            is("no half or whole copy is left in the workroom", writing == null ? 0 : writing.length, 0);
            is("nothing is left half done", w.open().unfinished(), false);
            if (!hit[0]) break;
        }
        is(how + ": enough changes to refuse", k > 5 && k < 400, true);
        System.out.println("RecordingsMoveHunt: " + how + ", at " + (k - 1) + " places");
    }

    /** The same while everything is put back: afterwards nothing is lost, and a second "put back" brings all of it home. */
    static void theFolderRefusesOncePuttingBack() throws Exception {
        int k = 1;
        for (; k < 400; k++) {
            part("the folder refuses a change while putting back, change " + k);
            RecordingsMoveTests.World w = RecordingsMoveTests.filled();
            w.run(T0 + DAY);
            int[] n = { 0 };
            boolean[] hit = { false };
            final int at = k;
            try {
                open(w, (what, rel) -> {
                    if (++n[0] == at) {
                        hit[0] = true;
                        throw new IOException("not allowed");
                    }
                }).putBack(T0 + DAY + HOUR);
            } catch (IOException said) {
                // nothing may be lost for it
            }
            w.whole("refused");
            try {
                w.open().putBack(T0 + DAY + 2 * HOUR);
            } catch (IOException said) {
                is("the second time nothing is in the way", said, "no trouble");
            }
            w.whole("asked again");
            is("all are inside again, no copy stays in the folder", w.list().size() + " " + w.names(), "3 []");
            is("projects name the ones inside", w.links.get("p1").startsWith("joy:") || w.links.get("p3").startsWith("joy:"), false);
            is("nothing is left half done", w.open().unfinished(), false);
            if (!hit[0]) break;
        }
        is("putting back: enough changes to refuse", k > 3 && k < 400, true);
        System.out.println("RecordingsMoveHunt: the folder refuses a change while putting back, at " + (k - 1) + " places");
    }

    /** The log cannot be written once (the phone's own storage is full), at every write in turn. */
    static void theLogCannotBeWrittenOnce() throws Exception {
        int k = 1;
        for (; k < 400; k++) {
            part("the log cannot be written, write " + k);
            RecordingsMoveTests.World w = RecordingsMoveTests.filled();
            int[] n = { 0 };
            boolean[] hit = { false };
            final int at = k;
            LegacyFolderMove.LogStore plain = LegacyFolderMove.fileStore(w.log), full = new LegacyFolderMove.LogStore() {
                @Override public List<String> read() throws IOException { return plain.read(); }
                @Override public void write(List<String> lines) throws IOException {
                    if (++n[0] == at) {
                        hit[0] = true;
                        throw new IOException("no space left");
                    }
                    plain.write(lines);
                }
            };
            long t = T0 + 20 * DAY;
            for (int start = 0; start < 2; start++) {
                try {
                    new RecordingsMove(JoyFolder.open(w.new Fs()), full, w).run(w.list(), t + start * 2 * DAY, false);
                } catch (IOException said) {
                    // nothing may be lost for it
                }
                w.whole("start " + start);
            }
            w.finish(t + 4 * DAY);
            w.whole("later starts");
            w.open().run(w.list(), t + 20 * DAY, true);       // the person asks again
            w.finish(t + 22 * DAY);
            w.whole("asked again");
            is("everything arrived once", w.names(), "[FadCam_1 2.mp4, FadCam_1.mp4, me.jpg]");
            is("nothing is left inside", w.list().size(), 0);
            is("nothing is left half done", w.open().unfinished(), false);
            String[] writing = new File(w.folder, ".joycreator/Writing").list();
            is("no half copy is left", writing == null ? 0 : writing.length, 0);
            if (!hit[0]) break;
        }
        is("the log: enough writes to refuse", k > 5 && k < 400, true);
        System.out.println("RecordingsMoveHunt: the log cannot be written, at " + (k - 1) + " places");
    }

    // ── originals out of reach ──

    /** The storage the originals lie on is away for one start (a card, a phone just started): that is not "thrown away". */
    static void originalsAwayForOneStart() throws Exception {
        part("the originals are out of reach for one start");
        RecordingsMoveTests.World w = RecordingsMoveTests.filled();
        w.run(T0 + DAY);
        File inside = new File(w.base, "files"), away = new File(w.base, "files-away");
        is("(the pretend card goes)", inside.renameTo(away), true);
        w.run(T0 + DAY + HOUR);
        is("(and comes back)", away.renameTo(inside), true);
        is("they are still the hidden ones behind their copies", w.open().hidden().size(), 3);
        RecordingsMove.Result r = w.run(T0 + 3 * DAY);
        is("and go to the Trash after their day", r.trashed + " " + w.list().size(), "3 0");
        w.whole("end");
    }

    // ── twice ──

    static void twoAtOnce() throws Exception {
        part("two starts that both read the log before either wrote");
        RecordingsMoveTests.World w = RecordingsMoveTests.filled();
        RecordingsMove a = w.open(), b = w.open();
        a.run(w.list(), T0 + DAY, false);
        b.run(w.list(), T0 + DAY, false);
        w.whole("both ran");
        is("no film is there twice", w.names(), "[FadCam_1 2.mp4, FadCam_1.mp4, me.jpg]");
        w.finish(T0 + 3 * DAY);
        w.whole("end");
        is("nothing is left inside", w.list().size(), 0);
    }

    public static void main(String[] a) throws Exception {
        putBackGoesOnPastOneThatCannot();
        putBackLeavesOtherProjects();
        aFailedMoveLeavesOtherProjects();
        whoPlayedItIsAskedOnce();
        namesAreKept();
        growsWhileCopied();
        theFolderRefusesOnce(true);
        theFolderRefusesOnce(false);
        theFolderRefusesOncePuttingBack();
        theLogCannotBeWrittenOnce();
        originalsAwayForOneStart();
        twoAtOnce();
        System.out.println("RecordingsMoveHunt " + RecordingsMoveTests.ok + " ok, " + RecordingsMoveTests.bad + " failed");
        if (RecordingsMoveTests.bad > 0) System.exit(1);
    }
}
