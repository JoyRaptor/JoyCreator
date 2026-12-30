package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.GonePassTest.run;
import static cc.joycreator.foldergone.Rig.check;

import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * FOLDER-delete: the first start of an app that keeps notes, over a folder an app without them has worked in. What is proved to have
 * been deleted from this very folder is not written back into it; whatever is not proved is, as it always was.
 */
public class FirstLookTest {

    /** The app before the update: its copies are in the folder and on the folder's list, and it keeps no notes. */
    static Rig before() throws IOException {
        Rig r = new Rig();
        r.make("Dino", "one");
        r.make("Whale", "two");
        r.jf.index.scan(r.jf.fs);
        r.jf.saveIndex();
        return r;
    }

    static void asEver(String what, Rig r) throws IOException {
        r.look();
        check(what + ": written again, as today", r.there("Dino.joybrush") && r.has("Dino"), r.visible());
        r.later();
        check(what + ": and never trashed", r.has("Dino") && r.trash().isEmpty(), r.trash());
        r.control(what, "Dino");
    }

    static void deleteFolder(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File k : in) deleteFolder(k);
        f.delete();
    }

    public static void main(String[] a) {
        run("deleted before the update", () -> {
            Rig r = before();
            r.away("Dino.joybrush");
            r.start();
            r.look();
            check("it is not written back", !r.there("Dino.joybrush") && r.has("Dino"), r.visible());
            check("it waits like any other", r.trash().isEmpty() && r.last.again > 0, r.trash() + " " + r.last.again);
            r.later();
            check("then it goes to the Trash", !r.has("Dino") && r.trash().toString().equals("[Dino.joybrush]"), r.trash());
            check("the other one is untouched", r.has("Whale") && r.there("Whale.joybrush"), r.visible());
            r.start();
            r.look();
            r.later();
            check("and it stays there", !r.there("Dino.joybrush") && !r.has("Dino"), r.visible());
        });

        run("the app closed before the wait was over", () -> {
            Rig r = before();
            r.away("Dino.joybrush");
            r.start();
            r.look();
            r.jf.saveIndex();   // the list in the folder has forgotten it by now
            r.start();
            r.look();
            check("still not written back", !r.there("Dino.joybrush") && r.has("Dino"), r.visible());
            r.later();
            check("and to the Trash", !r.has("Dino") && r.trash().size() == 1, r.trash());
        });

        run("in the Trash by another device, whose list came with it", () -> {
            Rig r = before();
            r.jf.trash("Dino.joybrush", 1_800_000_000_000L);
            r.jf.index.scan(r.jf.fs);
            r.jf.saveIndex();
            r.start();
            r.look();
            check("the Trash proves it: not written back", !r.there("Dino.joybrush"), r.visible());
            r.later();
            check("out of the app, one in the Trash", !r.has("Dino") && r.trash().size() == 1, r.trash());
        });

        run("more than a handful", () -> {
            Rig r = new Rig();
            r.make("Stays", "x");
            for (int i = 0; i <= GonePass.HANDFUL; i++) r.make("W" + i, "w" + i);
            r.jf.saveIndex();
            for (int i = 0; i <= GonePass.HANDFUL; i++) r.away("W" + i + ".joybrush");
            r.start();
            r.look();
            r.later();
            check("is asked about, not trashed", r.last.askItems == GonePass.HANDFUL + 1 && r.trash().isEmpty() && r.has("W0"),
                    r.last.askItems + " " + r.trash());
        });

        run("come in again during the wait", () -> {
            Rig r = before();
            String text = Rig.read(new File(r.folder, "Dino.joybrush"));
            r.away("Dino.joybrush");
            r.start();
            r.look();
            check("not written into the gap", !r.there("Dino.joybrush"), r.visible());
            r.arrive("Dino.joybrush", text);
            r.look();
            r.later();
            check("kept", r.has("Dino") && r.trash().isEmpty(), r.trash());
        });

        run("not proved", () -> {
            Rig r = before();
            r.away("Dino.joybrush");
            r.jf.index.scan(r.jf.fs);
            r.jf.saveIndex();
            r.start();
            asEver("the folder's list does not name it", r);

            r = before();
            r.away("Dino.joybrush");
            r.start();
            r.disk.picked = System.currentTimeMillis() + 60_000;
            asEver("the folder was picked after that copy was made", r);

            r = before();
            r.away("Dino.joybrush");
            r.start();
            r.disk.picked = 0;
            asEver("when it was picked can't be told", r);

            r = before();
            r.away("Dino.joybrush");
            r.start();
            r.works.old.get("Dino")[3] = 12_345L;
            asEver("the list has another date for it", r);

            r = before();
            r.away("Dino.joybrush");
            r.start();
            r.works.old.remove("Dino");
            asEver("the app wrote nothing down of its copy", r);

            r = before();
            r.jf.trash("Dino.joybrush", 1_800_000_000_000L);
            r.jf.emptyTrash();
            r.jf.trashCopy("Dino.joybrush", "id-Dino\nsomething else".getBytes(StandardCharsets.UTF_8), 1_800_000_000_000L);
            r.jf.index.scan(r.jf.fs);
            r.jf.saveIndex();
            r.start();
            r.look();
            check("the Trash has another version of it: written again", r.there("Dino.joybrush"), r.visible());

            r = before();
            r.jf.trash("Dino.joybrush", 1_800_000_000_000L);
            r.jf.index.scan(r.jf.fs);
            r.jf.saveIndex();
            r.start();
            r.disk.picked = 1_800_000_000_000L - 60_000;
            r.look();
            check("in the Trash since about when the folder was picked: written again", r.there("Dino.joybrush") && r.has("Dino"), r.visible());
        });

        run("worked on since", () -> {
            Rig r = before();
            r.away("Dino.joybrush");
            Files.write(r.works.file("Dino").toPath(), "id-Dino\nmore".getBytes(StandardCharsets.UTF_8));
            r.start();
            r.look();
            check("the newer work is written", r.there("Dino.joybrush") && Rig.read(new File(r.folder, "Dino.joybrush")).endsWith("more")
                    && r.trash().isEmpty(), r.visible());
        });

        run("a folder made anew in the same place", () -> {
            Rig r = before();
            deleteFolder(r.folder);
            r.folder.mkdirs();
            r.arrive("a photo.jpg", "x");
            r.start();
            asEver("its list is gone too", r);
        });

        run("a folder with nothing to be seen in it", () -> {
            Rig r = before();
            r.disk.empty = true;
            r.disk.picked = 1;
            r.jf = JoyFolder.open(r.disk);
            r.notes.first(r.jf, r.works);
            check("proves nothing", r.notes.here(r.jf, "work").isEmpty(), r.notes.here(r.jf, "work"));
            r.disk.empty = false;
            r.look();
            r.later();
            check("and all is as it was", r.has("Dino") && r.has("Whale") && r.trash().isEmpty(), r.trash());
            r.control("an empty listing at first", "Dino");
        });

        run("a listing that fails", () -> {
            Rig r = before();
            r.away("Dino.joybrush");
            r.start();
            r.disk.broken = true;
            r.notes.first(r.jf, r.works);
            r.disk.broken = false;
            r.look();
            check("it is looked into when the folder can be read", !r.there("Dino.joybrush"), r.visible());
            r.later();
            check("with the same end", !r.has("Dino") && r.trash().size() == 1, r.trash());
        });

        run("once only", () -> {
            Rig r = before();
            r.start();
            r.look();
            File other = new File(r.base, "Another folder");
            Rig o = new Rig(r.base, "Another folder");
            o.works.places.putAll(r.works.places);
            o.works.old.putAll(r.works.old);
            Files.createDirectories(new File(other, ".joycreator").toPath());
            Files.copy(new File(r.folder, ".joycreator/index.json").toPath(), new File(other, ".joycreator/index.json").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            o.arrive("a photo.jpg", "x");
            o.start();
            asEver("another folder, with the first one's list in it", o);
        });

        run("notes of the version without a first look", () -> {
            Rig r = before();
            r.look();
            String kept = Rig.read(r.store).replaceAll(",\"first\":\\[[^\\]]*\\]", "").replaceAll("\"notes\":\\{.*?\\}\\}", "\"notes\":{}");
            Files.write(r.store.toPath(), kept.getBytes(StandardCharsets.UTF_8));
            r.away("Dino.joybrush");
            r.start();
            asEver("they are not looked behind", r);
        });

        System.out.println("FirstLook: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }
}
