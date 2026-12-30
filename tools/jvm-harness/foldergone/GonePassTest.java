package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.Rig.check;

import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * FOLDER-delete: what is deleted from the synced folder goes to the Trash, and everything that only looks like a deletion does not.
 * Each case that must keep the work ends with a real deletion of the same work, so that a pass that does nothing fails it too.
 */
public class GonePassTest {

    interface Case { void run() throws Exception; }

    static void run(String name, Case c) {
        System.out.println("-- " + name);
        try {
            c.run();
        } catch (Throwable t) {
            check(name + " (stopped)", false, t);
        }
    }

    static Rig two() throws IOException {
        Rig r = new Rig();
        r.make("Dino", "one");
        r.make("Whale", "two");
        r.look();
        return r;
    }

    static void kept(String what, Rig r, String key) {
        check(what + ": kept, nothing in the Trash", r.has(key) && r.trash().isEmpty(), "in the app " + r.has(key) + ", Trash " + r.trash());
    }

    static void inTrash(String what, Rig r) {
        check(what, !r.has("Dino") && r.trash().size() == 1, "in the app " + r.has("Dino") + ", Trash " + r.trash());
    }

    static final long NOW = 1_800_000_000_000L;

    public static void main(String[] a) {
        run("deleted from outside", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            kept("the first look only waits", r, "Dino");
            check("it says when to look again", r.last.again > 0 && r.last.again <= GonePass.STILL_MS, r.last.again);
            check("it is not written again while it waits", !r.there("Dino.joybrush"), r.visible());
            r.later();
            check("it goes to the Trash", !r.has("Dino") && r.trash().equals(Arrays.asList("Dino.joybrush")), r.trash());
            check("the look says so", r.last.trashed == 1, r.last.trashed);
            check("the other one is untouched", r.has("Whale") && r.there("Whale.joybrush"), r.visible());
            r.start();
            r.look();
            r.later();
            check("it never comes back by itself", !r.there("Dino.joybrush") && !r.has("Dino"), r.visible());
            check("there is one of it in the Trash", r.trash().size() == 1, r.trash());
            String back = r.jf.restore(r.jf.trashItems().get(0).name);
            check("put back, it is whole and in its old place", back.equals("Dino.joybrush")
                    && Rig.read(new File(r.folder, back)).equals("id-Dino\none"), back);
        });

        run("put back, then deleted again", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.later();
            if (r.trash().isEmpty()) { check("it went to the Trash", false, r.trash()); return; }
            r.jf.restore(r.jf.trashItems().get(0).name);
            r.make("Dino", "one");      // the lists bring it in
            r.look();
            r.later();
            kept("put back, it stays", r, "Dino");
            r.control("put back", "Dino");
        });

        run("the folder is away, or its permission is", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.clock += GonePass.STILL_MS + 1_000;
            r.disk.broken = true;
            r.look();
            check("nothing happens, nothing is thrown", r.has("Dino") && r.has("Whale") && r.last.trashed == 0, r.last.trashed);
            r.disk.broken = false;
            r.look();
            kept("back again, the wait begins anew", r, "Dino");
            r.later();
            inTrash("then it goes to the Trash", r);
        });

        run("a folder without a place", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.disk.place = null;
            r.clock += GonePass.STILL_MS + 1_000;
            r.pass.look(r.jf, r.clock, NOW);
            kept("nothing can be told", r, "Dino");
            r.disk.place = r.folder.getAbsolutePath();
            r.look();
            r.later();
            inTrash("told again, it goes to the Trash", r);
        });

        run("another folder chosen", () -> {
            Rig one = two();
            Rig other = new Rig(one.base, "Another folder");
            other.works.places.putAll(one.works.places);
            other.look();
            other.later();
            check("everything is written into the new one", other.there("Dino.joybrush") && other.there("Whale.joybrush"), other.visible());
            kept("nothing is read as deleted", other, "Dino");
            other.control("another folder", "Dino");
        });

        run("the same place, a folder made anew", () -> {
            Rig r = two();
            File old = new File(r.base, "old");
            Files.move(r.folder.toPath(), old.toPath());
            r.folder.mkdirs();
            Files.write(new File(r.folder, "holiday.jpg").toPath(), new byte[]{1, 2, 3});
            r.start();
            r.look();
            r.later();
            check("everything is written into it", r.there("Dino.joybrush") && r.there("Whale.joybrush"), r.visible());
            kept("nothing is read as deleted", r, "Dino");
            r.control("a folder made anew", "Dino");
        });

        run("the first run in a folder", () -> {
            Rig r = new Rig();
            r.make("Dino", "one");
            r.away("Dino.joybrush");
            r.make("Whale", "two");
            r.look();
            check("never seen in its place: it is written, as before", r.there("Dino.joybrush"), r.visible());
            r.later();
            kept("first run", r, "Dino");
            r.control("first run", "Dino");
        });

        run("the notes are lost or damaged", () -> {
            Rig r = two();
            Files.createDirectories(r.store.getParentFile().toPath());
            Files.write(r.store.toPath(), "{\"notes\":{\"wo".getBytes(StandardCharsets.UTF_8));
            r.away("Dino.joybrush");
            r.start();
            r.look();
            r.later();
            kept("without notes nothing is a deletion", r, "Dino");
            r.control("notes lost", "Dino");
        });

        run("a listing that is wholly empty", () -> {
            Rig r = two();
            r.disk.empty = true;
            r.look();
            r.later();
            kept("an empty folder is not believed", r, "Dino");
            check("nor asked about", r.last.askItems == 0, r.last.askItems);
            r.disk.empty = false;
            r.look();
            r.later();
            kept("full again, all is as it was", r, "Whale");
            r.control("an empty listing", "Dino");
        });

        run("a copy half written beside it", () -> {
            for (String half : new String[]{"Dino.joybrush.part", ".Dino.joybrush.Xy12", "~Dino.joybrush", ".syncthing.Dino.joybrush.tmp"}) {
                Rig r = two();
                r.away("Dino.joybrush");
                Files.write(new File(r.folder, half).toPath(), "id-D".getBytes(StandardCharsets.UTF_8));
                r.look();
                r.later();
                kept(half, r, "Dino");
                check(half + ": it is looked at again", r.last.again > 0, r.last.again);
                new File(r.folder, half).delete();
                r.look();
                r.later();
                inTrash(half + " gone, still no file: it goes to the Trash", r);
            }
        });

        run("another work whose name holds its name", () -> {
            Rig r = two();
            r.make("My Dino", "three");
            r.look();
            r.away("Dino.joybrush");
            r.look();
            r.later();
            inTrash("that is no half copy", r);
            check("and it stays", r.has("My Dino") && r.there("My Dino.joybrush"), r.visible());
        });

        run("the file there, cut short", () -> {
            Rig r = two();
            Files.write(new File(r.folder, "Dino.joybrush").toPath(), "id-D".getBytes(StandardCharsets.UTF_8));
            r.look();
            r.later();
            kept("a file in its place is never a missing one", r, "Dino");
            r.control("cut short", "Dino");
        });

        run("the sync tool's update: the old one out, then the new one in", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.clock += 100;
            r.arrive("Dino.joybrush", "id-Dino\nnewer");
            r.look();
            r.later();
            kept("an update", r, "Dino");
            check("the new one is untouched", Rig.read(new File(r.folder, "Dino.joybrush")).endsWith("newer"), r.visible());
            Files.write(r.works.file("Dino").toPath(), "id-Dino\nnewer".getBytes(StandardCharsets.UTF_8));   // the lists take it in
            r.control("an update", "Dino");
        });

        run("the app killed between the two halves of an update, then started", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.start();
            r.look();
            kept("right after the start", r, "Dino");
            check("nothing is written into the gap", !r.there("Dino.joybrush"), r.visible());
            r.clock += GonePass.STILL_MS - 5_000;
            r.look();
            kept("just before the wait is over", r, "Dino");
            r.arrive("Dino.joybrush", "id-Dino\nnewer");
            r.clock += 6_000;
            r.look();
            kept("the new half came at the last moment", r, "Dino");
            r.later();
            kept("and later", r, "Dino");
            Files.write(r.works.file("Dino").toPath(), "id-Dino\nnewer".getBytes(StandardCharsets.UTF_8));
            r.control("killed in between", "Dino");
        });

        run("every start begins the wait again", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            for (int i = 0; i < 4; i++) {
                r.start();
                r.look();
                r.clock += GonePass.STILL_MS / 2;
                r.look();
            }
            kept("four short runs of the app", r, "Dino");
            r.later();
            inTrash("one long one is enough", r);
        });

        run("a folder that is still busy", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            for (int i = 0; i < 5; i++) {
                r.look();
                r.clock += GonePass.STILL_MS - 1_000;
                r.arrive("photo " + i + ".jpg", "x" + i);
            }
            r.look();
            kept("while others still arrive", r, "Dino");
            r.later();
            inTrash("still for the whole wait: it goes to the Trash", r);
        });

        run("the app's own saves do not hold it up", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            for (int i = 0; i < 5; i++) {
                r.clock += GonePass.STILL_MS / 4;
                r.make("Whale", "two, saved again " + i);
                r.look();
            }
            inTrash("the person works on, it still goes to the Trash", r);
            check("what is worked on stays", r.has("Whale"), r.has("Whale"));
        });

        run("renamed or moved", () -> {
            Rig r = two();
            r.rename("Dino.joybrush", "Client A/Rex.joybrush");
            r.look();
            check("in one step: its new place is known", "Client A/Rex.joybrush".equals(r.works.places.get("Dino")), r.works.places);
            r.later();
            kept("renamed in one step", r, "Dino");
            r.control("renamed", "Dino");

            r = two();
            r.arrive("Rex.joybrush", "id-Dino\none");
            r.look();
            r.away("Dino.joybrush");
            r.look();
            r.later();
            kept("the new name first, the old one gone later", r, "Dino");
            check("its place is the new one", "Rex.joybrush".equals(r.works.places.get("Dino")), r.works.places);
            r.control("renamed in two steps", "Dino");

            r = two();
            File parked = new File(r.folder, ".joy-portal/in/0123456789abcdef0123456789abcdef.parked");
            parked.getParentFile().mkdirs();
            Files.move(new File(r.folder, "Dino.joybrush").toPath(), parked.toPath());
            r.look();
            Files.move(parked.toPath(), new File(r.folder, "DINO.joybrush").toPath());
            r.look();
            r.later();
            kept("only its capitals changed", r, "Dino");
            check("its new name is known", "DINO.joybrush".equals(r.works.places.get("Dino")), r.works.places);
            r.control("capitals", "Dino");
        });

        run("renamed, and known by its contents only", () -> {
            Rig r = two();
            r.works.noIds = true;
            r.look();
            r.rename("Dino.joybrush", "Rex.joybrush");
            r.look();
            r.later();
            kept("the same contents under another name", r, "Dino");
            r.control("by contents", "Dino");
        });

        run("another work comes while it is missing", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.arrive("Other.joybrush", "id-Stranger\nfour");
            r.look();
            r.later();
            inTrash("a stranger is not taken for it", r);
            check("the stranger stays", r.there("Other.joybrush"), r.visible());
        });

        run("the app's own delete", () -> {
            Rig r = two();
            r.make("Stays", "three");      // a folder with nothing left in it is not believed
            r.jf.trash("Dino.joybrush", NOW);
            r.works.takeOut(r.jf, new Shelf.Thing("Dino", null, null), "", "");
            r.look();
            r.later();
            check("nothing is added to it", r.trash().size() == 1 && !r.there("Dino.joybrush"), r.trash());
            r.control("after a delete in the app", "Whale");
        });

        run("deleted in the app on another device", () -> {
            Rig r = two();
            r.jf.trash("Dino.joybrush", NOW);     // .joycreator travels: its Trash is here too
            r.look();
            r.later();
            inTrash("out of the app, and one in the Trash, not two", r);
        });

        run("never copied into the folder", () -> {
            Rig r = two();
            Files.write(r.works.file("New").toPath(), "id-New\nfive".getBytes(StandardCharsets.UTF_8));
            r.works.places.put("New", "New.joybrush");
            r.look();
            check("it is written, as before", r.there("New.joybrush"), r.visible());
            r.later();
            kept("never mirrored", r, "New");
            r.control("never mirrored", "New");
        });

        run("changed here since", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            Files.write(r.works.file("Dino").toPath(), "id-Dino\none, and more work".getBytes(StandardCharsets.UTF_8));
            r.look();
            r.later();
            kept("newer work wins", r, "Dino");
            check("its copy is in the folder again", r.there("Dino.joybrush") && r.last.written == 1, r.visible());
            r.control("changed here", "Dino");
        });

        run("open on the screen", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.works.busy.add("Dino");
            r.look();
            r.later();
            kept("open", r, "Dino");
            r.works.busy.clear();
            r.look();
            inTrash("closed: it goes to the Trash", r);
        });

        run("the Trash can't take it", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.works.trashFails = true;
            r.look();
            r.later();
            kept("no room", r, "Dino");
            check("it is told apart from done", r.last.failed == 1 && r.last.trashed == 0, r.last.failed);
            r.works.trashFails = false;
            r.look();
            inTrash("room again: it goes to the Trash", r);
        });

        run("the app closed after the Trash got it and before it left the app", () -> {
            Rig r = two();
            r.away("Dino.joybrush");
            r.look();
            r.works.trash(r.jf, new Shelf.Thing("Dino", null, null), "Dino.joybrush", NOW);
            r.start();
            r.look();
            r.later();
            inTrash("the next look finishes it, with one in the Trash", r);
        });

        run("a handful, and more", () -> {
            Rig r = new Rig();
            r.make("Stays", "x");
            for (int i = 0; i < GonePass.HANDFUL; i++) r.make("W" + i, "w" + i);
            r.look();
            for (int i = 0; i < GonePass.HANDFUL; i++) r.away("W" + i + ".joybrush");
            r.look();
            r.later();
            check("exactly a handful goes without a question", r.trash().size() == GonePass.HANDFUL && r.last.askItems == 0, r.trash().size());

            Rig m = many();
            m.look();
            m.later();
            check("one more is kept, and asked about", m.trash().isEmpty() && m.has("W0") && m.last.askItems == GonePass.HANDFUL + 1
                    && m.last.askFiles == GonePass.HANDFUL + 1, m.last.askItems + " " + m.trash().size());
            check("and not written again meanwhile", !m.there("W0.joybrush"), m.visible());
            m.start();
            m.look();
            check("the question outlives the app", m.last.askItems == GonePass.HANDFUL + 1, m.last.askItems);
            m.later();
            check("waiting is no answer", m.trash().isEmpty() && m.has("W0"), m.trash());
            GonePass.Outcome o = m.pass.answer(m.jf, true, NOW);
            check("Move them to Trash: all of them", o.trashed == GonePass.HANDFUL + 1 && m.trash().size() == GonePass.HANDFUL + 1
                    && !m.has("W0") && m.has("Stays"), o.trashed + " " + m.trash().size());
            m.look();
            check("asked once", m.last.askItems == 0, m.last.askItems);

            m = many();
            m.look();
            m.later();
            m.pass.answer(m.jf, false, NOW);
            boolean all = true;
            for (int i = 0; i <= GonePass.HANDFUL; i++) all &= m.there("W" + i + ".joybrush") && m.has("W" + i);
            check("Put them back in the folder: all of them", all, m.visible());
            m.look();
            m.later();
            check("then nothing is asked, nothing trashed", m.last.askItems == 0 && m.trash().isEmpty(), m.last.askItems);
            m.control("put back in the folder", "W0");

            Rig b = many();
            b.works.busy.add("W0");
            b.look();
            b.later();
            check("one that is open counts too: the others are not trashed on the side", b.trash().isEmpty()
                    && b.last.askItems == GonePass.HANDFUL, b.last.askItems + " " + b.trash());
        });

        run("more go missing while the question is open", () -> {
            Rig m = many();
            m.look();
            m.later();
            m.away("Stays.joybrush");
            m.arrive("photo.jpg", "x");
            m.look();
            m.later();
            check("they join it, and are not trashed on the side", m.last.askItems == GonePass.HANDFUL + 2 && m.trash().isEmpty()
                    && m.has("Stays"), m.last.askItems + " " + m.trash());
        });

        run("the answer counts only for what is still so", () -> {
            Rig m = many();
            m.look();
            m.later();
            m.arrive("W0.joybrush", "id-W0\nw0");
            Files.write(m.works.file("W1").toPath(), "id-W1\nchanged since".getBytes(StandardCharsets.UTF_8));
            m.pass.answer(m.jf, true, NOW);
            check("one that came back is kept", m.has("W0") && m.there("W0.joybrush"), m.visible());
            check("one changed since is kept and written", m.has("W1") && m.there("W1.joybrush"), m.visible());
            check("the others are in the Trash", m.trash().size() == GonePass.HANDFUL - 1 && !m.has("W2"), m.trash().size());

            m = many();
            m.look();
            m.later();
            m.disk.broken = true;
            GonePass.Outcome o = m.pass.answer(m.jf, true, NOW);
            m.disk.broken = false;
            check("with the folder away nothing is done", o.trashed == 0 && m.has("W0"), o.trashed);
            m.look();
            check("and it is asked again", m.last.askItems == GonePass.HANDFUL + 1, m.last.askItems);
        });

        run("those that come back while the question is open", () -> {
            Rig m = many();
            m.look();
            m.later();
            for (int i = 0; i <= GonePass.HANDFUL; i++) m.arrive("W" + i + ".joybrush", "id-W" + i + "\nw" + i);
            m.look();
            check("there is nothing left to ask", m.last.askItems == 0 && m.trash().isEmpty() && m.has("W0"), m.last.askItems);
            m.control("back again", "W0");
        });

        run("the sync tool's own folder", () -> {
            Rig r = two();
            File in = new File(r.folder, ".joy-portal/in"), out = new File(r.folder, ".joy-portal/out");
            in.mkdirs();
            out.mkdirs();
            Files.write(new File(r.folder, ".joy-portal/.nomedia").toPath(), new byte[0]);
            String[] half = {"in/" + hex(64) + ".arriving", "in/" + hex(64) + ".rest", "in/" + hex(64) + ".copy", "in/" + hex(64) + ".small",
                    "in/" + hex(32) + ".parked", "out/Dino.joybrush", "out/Dino.joybrush.joytmp", "out/Dino.joybrush.joyold"};
            for (String h : half) Files.write(new File(r.folder, ".joy-portal/" + h).toPath(), "id-Dino\none".getBytes(StandardCharsets.UTF_8));
            r.away("Dino.joybrush");
            r.start();
            r.disk.listed.clear();
            r.look();
            r.later();
            inTrash("a version set aside there is not the work's new place", r);
            boolean whole = new File(r.folder, ".joy-portal/.nomedia").isFile();
            for (String h : half) whole &= new File(r.folder, ".joy-portal/" + h).isFile();
            check("nothing in it is cleaned or moved", whole, Arrays.toString(in.list()));
            boolean asked = false;
            for (String d : r.disk.listed) asked |= d.startsWith(".joy-portal");
            check("it is never listed", !asked && !r.disk.listed.isEmpty(), r.disk.listed);
            check("nor counted", r.jf.index.items().stream().noneMatch(i -> i.path.contains(".joy-portal")), "");
        });

        System.out.println("GonePass: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }

    static String hex(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("0123456789abcdef".charAt(i * 7 % 16));
        return sb.toString();
    }

    /** One more than a handful, all gone from the folder. */
    static Rig many() throws IOException {
        Rig r = new Rig();
        r.make("Stays", "x");
        r.make("Also", "y");
        for (int i = 0; i <= GonePass.HANDFUL; i++) r.make("W" + i, "w" + i);
        r.look();
        for (int i = 0; i <= GonePass.HANDFUL; i++) r.away("W" + i + ".joybrush");
        return r;
    }
}
