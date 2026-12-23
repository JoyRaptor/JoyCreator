import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.player.edit.EditStackStore;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Nothing on the screen waits for a copy into the Joy Creator folder (12-22). On the owner's phone one copy took 5 to 73
 * seconds. Here a copy is held open, part way through a file, and everything the screen asks for is called meanwhile:
 * each must answer while the copy is still stuck.
 */
public final class HeldCopyTest {

    private static final long ALLOWED_MS = 1000;
    private static int passed, failed;

    interface Ask { void run() throws Exception; }

    /** A source that gives its first piece and then stands still until let go: a big recording part way through its copy. */
    static final class Stuck extends InputStream {
        final CountDownLatch reached = new CountDownLatch(1), letGo = new CountDownLatch(1);
        int given;
        @Override public int read() { throw new UnsupportedOperationException(); }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (given++ == 0) return 4096;
            reached.countDown();
            try { letGo.await(); } catch (InterruptedException e) { throw new IOException(e); }
            return -1;
        }
    }

    public static void main(String[] args) throws Exception {
        Thread watch = new Thread(() -> {
            try { Thread.sleep(60_000); } catch (InterruptedException e) { return; }
            System.out.println("FAIL stood still for a minute");
            Runtime.getRuntime().halt(1);
        });
        watch.setDaemon(true);
        watch.start();
        folderWhileAFileIsCopiedIn();
        folderWhileABigDrawingIsWritten();
        twoCopiesOfOneName();
        libraryBadges();
        mirrorKeepsItsLockToItself(new File(args[0]));
        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static JoyFolder folder(Path3 p) throws Exception {
        JoyFs fs = new FileJoyFs(Files.createTempDirectory("heldcopy").toFile());
        JoyFolder jf = JoyFolder.open(fs);
        for (String n : new String[]{"One.mp4", "Two.mp4", "Three.mp4", "Four.mp4"}) {
            jf.addFile("", n, new ByteArrayInputStream(n.getBytes(StandardCharsets.UTF_8)), "test");
        }
        p.fs = fs;
        return jf;
    }
    static final class Path3 { JoyFs fs; }

    static void askEverything(String during, JoyFolder jf) throws Exception {
        final String[] trashed = new String[1], writing = new String[1];
        ask(during, "a free name", () -> jf.freeName("", "One.mp4"));
        ask(during, "where an export goes", () -> jf.prepareDir(Placement.What.EXPORT, null, null, null));
        ask(during, "the index", () -> { jf.index.items(); jf.index.get("One.mp4"); jf.index.scan(jf.fs); });
        ask(during, "saving the index", jf::saveIndex);
        ask(during, "saving the folders", jf::saveRoles);
        ask(during, "rename", () -> jf.renameFile("One.mp4", "Uno"));
        ask(during, "move", () -> jf.moveFile("Two.mp4", "Sub"));
        ask(during, "delete", () -> trashed[0] = jf.trash("Three.mp4", 1_000_000L));
        ask(during, "Recently deleted", () -> { jf.trashItems(); jf.trashed(); });
        ask(during, "put back", () -> jf.restore(trashed[0]));
        ask(during, "tidying Recently deleted", () -> jf.emptyOlderThan(System.currentTimeMillis(), 1000));
        ask(during, "starting an export", () -> writing[0] = jf.beginWrite("Film.mp4", System.currentTimeMillis()));
        ask(during, "finishing an export", () -> jf.finishWrite(writing[0], "", "Film.mp4", "export"));
        ask(during, "a small save", () -> jf.writeAtomic("Notes.md", "hello".getBytes(StandardCharsets.UTF_8)));
        ask(during, "a second small copy", () -> jf.addFile("", "Five.mp4", new ByteArrayInputStream(new byte[10]), "test"));
        ask(during, "emptying Recently deleted", jf::emptyTrash);
    }

    static void folderWhileAFileIsCopiedIn() throws Exception {
        Path3 p = new Path3();
        JoyFolder jf = folder(p);
        Stuck big = new Stuck();
        AtomicReference<Object> end = new AtomicReference<>();
        Thread copy = new Thread(() -> {
            try { end.set(jf.addFile("", "Lecture.mp4", big, "test")); } catch (Throwable t) { end.set(t); }
        });
        copy.start();
        big.reached.await();
        askEverything("while a recording is copied in", jf);
        big.letGo.countDown();
        copy.join();
        check("the recording arrived under its own name", "Lecture.mp4".equals(end.get()) && p.fs.stat("Lecture.mp4").size == 4096, "" + end.get());
        check("and is in the index", jf.index.get("Lecture.mp4") != null, "missing");
    }

    static void folderWhileABigDrawingIsWritten() throws Exception {
        Path3 p = new Path3();
        JoyFolder jf = folder(p);
        Stuck big = new Stuck();
        AtomicReference<Object> end = new AtomicReference<>("ok");
        Thread copy = new Thread(() -> {
            try { jf.writeAtomicFrom("Dino.joybrush", big); } catch (Throwable t) { end.set(t); }
        });
        copy.start();
        big.reached.await();
        askEverything("while a drawing is written", jf);
        big.letGo.countDown();
        copy.join();
        check("the drawing was written whole", "ok".equals(end.get()) && p.fs.stat("Dino.joybrush").size == 4096, "" + end.get());
    }

    /** The second copy of one name takes the next free name although the first is still on its way. */
    static void twoCopiesOfOneName() throws Exception {
        Path3 p = new Path3();
        JoyFolder jf = folder(p);
        Stuck big = new Stuck();
        AtomicReference<Object> end = new AtomicReference<>();
        Thread copy = new Thread(() -> {
            try { end.set(jf.addFile("Sub", "Clip.mp4", big, "test")); } catch (Throwable t) { end.set(t); }
        });
        copy.start();
        big.reached.await();
        AtomicReference<String> second = new AtomicReference<>();
        ask("while Clip.mp4 is copied in", "copying another Clip.mp4",
                () -> second.set(jf.addFile("Sub", "clip.mp4", new ByteArrayInputStream(new byte[7]), "test")));
        big.letGo.countDown();
        copy.join();
        check("both are there, each under its own name", "Sub/Clip.mp4".equals(end.get()) && "Sub/clip 2.mp4".equals(second.get())
                && p.fs.stat("Sub/Clip.mp4").size == 4096 && p.fs.stat("Sub/clip 2.mp4").size == 7, end.get() + " and " + second.get());
    }

    /** The Library's "edited" marks, with the folder's one thread stuck in a copy. */
    static void libraryBadges() throws Exception {
        android.content.Context c = new android.content.Context();
        CountDownLatch busy = new CountDownLatch(1), letGo = new CountDownLatch(1);
        JoyFolderHome.root = Files.createTempDirectory("heldcopy-home").toFile();
        JoyFolderHome.io().execute(() -> { busy.countDown(); try { letGo.await(); } catch (InterruptedException ignored) { } });
        busy.await();
        CountDownLatch marked = new CountDownLatch(3);
        String during = "while the folder's thread is stuck";
        ask(during, "the first card's edited mark", () -> EditStackStore.warm(c, marked::countDown));
        Thread.sleep(300);   // the reader is waiting for the folder now, as it was on the phone
        for (int i = 0; i < 2; i++) {
            ask(during, "another card's edited mark", () -> {
                if (EditStackStore.loaded()) throw new IllegalStateException("read already?");
                EditStackStore.peekEdited("One.mp4");
                EditStackStore.warm(c, marked::countDown);
            });
        }
        check("no mark is shown before the recipes are read", marked.getCount() == 3, "" + marked.getCount());
        letGo.countDown();
        check("every card is told once they are", marked.await(5, TimeUnit.SECONDS), marked.getCount() + " not told");
        EditStackStore.change(c, s -> s.add("One.mp4", new com.fadcam.ui.player.edit.EditStack.Step("flip", null, 0), 1));
        check("an edit shows its mark", EditStackStore.peekEdited("One.mp4") && !EditStackStore.peekEdited("Two.mp4"), "no");
        EditStackStore.change(c, s -> s.undo("One.mp4"));
        check("undone, it goes", !EditStackStore.peekEdited("One.mp4"), "still marked");
    }

    /**
     * StudioMirror cannot run without Android, so its rule is read from the source: a copy holds the class's lock from start to
     * end, so nothing else may take that lock. The probe on a phone (HeldCopyProbe) calls them for real.
     */
    static void mirrorKeepsItsLockToItself(File java) throws Exception {
        String src = new String(Files.readAllBytes(java.toPath()), StandardCharsets.UTF_8);
        List<String> bad = new ArrayList<>();
        int mirror = 0;
        for (String l : src.split("\r?\n")) {
            String t = l.trim();
            if (t.startsWith("*") || t.startsWith("//")) continue;
            if (t.contains("synchronized (StudioMirror.class)")) bad.add(t);
            if (t.matches("(public |private |protected )?static synchronized .*")) { if (t.contains(" mirror(")) mirror++; else bad.add(t); }
        }
        check("only the copy itself takes StudioMirror's lock", mirror == 1 && bad.isEmpty(), mirror + " copies, others: " + bad);
    }

    static void ask(String during, String what, Ask a) throws Exception {
        AtomicReference<Throwable> err = new AtomicReference<>();
        long t0 = System.nanoTime();
        Thread t = new Thread(() -> { try { a.run(); } catch (Throwable e) { err.set(e); } });
        t.setDaemon(true);
        t.start();
        t.join(ALLOWED_MS);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (t.isAlive()) { check(what + " answers " + during, false, "still waiting after " + ms + " ms"); return; }
        check(what + " answers " + during, err.get() == null, "" + err.get());
    }

    static void check(String what, boolean ok, String why) {
        if (ok) { passed++; System.out.println("PASS " + what); } else { failed++; System.out.println("FAIL " + what + ": " + why); }
    }
}
