package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.ClosedCopy;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.tools.sound.EarlyCleanLine;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * STATE: a project whose cleaned sound was made while its film's holes were closed (STU-cleanholes): the line as it opens, "Put it right",
 * the phone full, Undo and Redo, closed in the middle; Export before the look is through, after a clip was added, and when looking never
 * ends. The pass that lays the silence in is FFmpeg's and runs on phones only: its result lies ready here. What it makes is measured on
 * the PC (CleanAudioAlignTest).
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkEarlyCleanTest {
    private static final String SAYS = "The cleaned sound of 3 clips runs early";
    private static final long ALL = SoundWalkHolesTest.SECONDS * 1000;
    private File early, right, old;

    /** Two clips of the film and its sound on a lane, all three cleaned before. {@code copy}: the file they play. */
    private FaditorProject project(SoundWalkRig w, SoundWalkHolesTest.Made m, String name, File from) throws Exception {
        FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, new long[][]{{0, 10_000}, {10_000, ALL}});
        old = new File(new File(w.st.projectDir(p.getId()), "audio_baked"), name);
        old.getParentFile().mkdirs();
        Files.copy(from.toPath(), old.toPath(), StandardCopyOption.REPLACE_EXISTING);
        for (int i = 0; i < 2; i++) {
            p.getTimeline().getClip(i).setCleanSoundFile(old.getAbsolutePath());
            p.getTimeline().getClip(i).setCleanSoundKind("Fix audio");
        }
        AudioClip a = new AudioClip(Uri.fromFile(old), ALL);
        a.setOutPointMs(ALL);
        a.setLabel("lane");
        a.setLayerId("voice");
        a.setVolumeLevel(0.3f);
        a.setBakedFrom(Uri.fromFile(m.file).toString(), old.getAbsolutePath());
        a.setBakeKind("Fix audio");
        p.getTimeline().addAudioClip(a, false);
        return p;
    }

    private interface Body { void run() throws Exception; }

    /** Whether the line was up at any time while {@code open} ran and a little after. */
    private static boolean lineWhile(Body open) throws Exception {
        AtomicBoolean was = new AtomicBoolean(), over = new AtomicBoolean();
        Thread watch = new Thread(() -> {
            while (!over.get()) {
                try {
                    if (SoundWalkRig.ui(() -> SoundWalkRig.first(v -> v.isShown() && SoundWalkRig.says(v, "runs early"))) != null) was.set(true);
                    Thread.sleep(150);
                } catch (Exception e) { return; }
            }
        });
        watch.start();
        open.run();
        Emu.sleep(3000);
        over.set(true);
        watch.join();
        return was.get();
    }

    private static EarlyCleanLine line(SoundWalkRig w) throws Exception { return (EarlyCleanLine) SoundWalkRig.get(w.a, "earlyClean"); }

    /** How many of the three play this file. */
    private static int play(SoundWalkRig w, File f) throws Exception {
        AudioClip a = w.sound("lane");
        com.fadcam.ui.faditor.model.Timeline t = w.timeline();
        return SoundWalkRig.ui(() -> {
            int n = 0;
            for (int i = 0; i < 2; i++) if (f.getAbsolutePath().equals(t.getClip(i).getCleanSoundFile())) n++;
            return n + (f.getAbsolutePath().equals(a.getBakedFromFile()) && Uri.fromFile(f).equals(a.getSourceUri()) && a.isBakedSource() ? 1 : 0);
        });
    }

    private static Field field(Class<?> of, String name) throws Exception {
        Field f = of.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** The thread that looks, or the one that makes, is kept busy until the latch is let go. */
    private static CountDownLatch hold(String which) throws Exception {
        CountDownLatch l = new CountDownLatch(1);
        ((ExecutorService) field(EarlyCleanLine.class, which).get(null)).execute(() -> { try { l.await(); } catch (InterruptedException ignored) { } });
        return l;
    }

    /** How often Android said that a screen of ours went and left a window behind. */
    private static int leaks() throws Exception {
        Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-s", "WindowManager:E"});
        int n = 0;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
            for (String l; (l = r.readLine()) != null; ) if (l.contains("has leaked window")) n++;
        }
        return n;
    }

    private static View up(SoundWalkRig w, String what, long ms) throws Exception { return w.look(v -> v.isShown() && SoundWalkRig.says(v, what), ms); }

    /** Export asked of the line, without one being made: counts how often it would begin. */
    private static AtomicInteger asked(SoundWalkRig w) throws Exception {
        AtomicInteger n = new AtomicInteger();
        SoundWalkRig.ui(() -> { line(w).beforeExport(n::incrementAndGet); return null; });
        return n;
    }

    @Test public void putRight() throws Exception {
        SoundWalkRig w = new SoundWalkRig("early-clean");
        List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.films(w);
        File to = new File(w.app.getCacheDir(), "TEST_holes.m4a");
        right = new File(w.app.getFilesDir(), "TEST_right.m4a");
        early = new File(w.app.getFilesDir(), "TEST_early.m4a");
        Files.copy(SoundWalkHolesTest.made(w, "right.m4a", (x, l) -> x.exportAudioOnly(SoundWalkHolesTest.project(w, all.get(0), 1f, new long[][]{{0, ALL}}), to.getPath(), l)).toPath(),
                right.toPath(), StandardCopyOption.REPLACE_EXISTING);
        w.asCopy(w.tone("early", SoundWalkRig.OTHER, SoundWalkRig.OTHER_AT, SoundWalkHolesTest.SECONDS), early);
        String name = "fix-0-" + ALL + "-0123456789abcdef.m4a";
        Field free = field(ClosedCopy.class, "free"), most = field(EarlyCleanLine.class, "MOST_MS");
        Object room = free.get(null);

        w.step("right already, or a film without holes: no line", () -> {
            w.check(!lineWhile(() -> w.open(project(w, all.get(1), "intime-" + name, right))), "a right copy: no line");
            AtomicInteger n = asked(w);
            w.check(SoundWalkRig.until(5000, () -> n.get() == 1), "and the export goes on by itself");
            SoundWalkRig.ui(() -> { w.a.finish(); return null; });
            w.check(!lineWhile(() -> w.open(project(w, all.get(0), name, right))), "a copy from before of a film without holes: no line");
            SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        });
        w.step("the line, the phone full, put right, Undo, Redo", () -> {
            w.check(lineWhile(() -> w.open(project(w, all.get(1), name, early))), "the line comes as the project opens");
            byte[] was = Files.readAllBytes(old.toPath());
            File made = ClosedCopy.right(old);
            free.set(null, (java.util.function.ToLongFunction<File>) f -> 1000L);
            try {
                SoundWalkRig.ui(() -> { line(w).opened(); return null; });
                w.check(up(w, SAYS, 5000) != null, "it says how many");
                w.shot("line");
                Emu.sleep(6000);      // a picture takes seconds here, and the line stays up for five: shown anew, then tapped at once
                SoundWalkRig.ui(() -> { line(w).opened(); return null; });
                w.tap("=Put it right");
                w.check(up(w, "The phone is too full", 8000) != null, "the phone full: told");
                w.shot("full");
                w.check(play(w, old) == 3 && !made.exists(), "and nothing changed: " + play(w, old) + " of 3 as before");
            } finally {
                free.set(null, room);
            }
            Files.copy(right.toPath(), made.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Emu.sleep(6000);
            SoundWalkRig.ui(() -> { line(w).opened(); return null; });
            w.tap("=Put it right");
            for (int i = 0; i < 50 && play(w, made) < 3; i++) Emu.sleep(300);
            w.check(play(w, made) == 3, "all three play the right copy: " + play(w, made));
            w.shot("put-right");
            w.check(Arrays.equals(was, Files.readAllBytes(old.toPath())), "the old copy is as it was");
            w.undo();
            w.check(play(w, old) == 3, "one Undo gives all three back");
            w.redo();
            w.check(play(w, made) == 3, "Redo puts all three right");
            SoundWalkRig.Film f = w.film("put-right");
            TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(f.left, f.rate);
            TreeMap<Integer, Double> off = new TreeMap<>();
            for (int s : at.keySet()) off.put(s, at.get(s) * 1000.0 / f.rate - s * 1000.0);
            SoundWalkHolesTest.told(w, "the exported film, each click against the clock", off, SoundWalkHolesTest.SECONDS - 1, 80);
            w.check(!lineWhile(w::leaveAndReopen) && play(w, made) == 3, "left and opened again: kept, and no line any more");
            SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        });
        w.step("Cancel, and closed in the middle", () -> {
            w.open(project(w, all.get(1), name, early));
            Files.copy(right.toPath(), ClosedCopy.right(old).toPath(), StandardCopyOption.REPLACE_EXISTING);
            Emu.sleep(6000);
            SoundWalkRig.ui(() -> { line(w).opened(); return null; });
            CountDownLatch held = hold("MAKES");
            w.tap("=Put it right");
            w.check(up(w, "Putting the cleaned sound right", 5000) != null, "the card is up");
            w.shot("making");
            w.tap("=Cancel");
            held.countDown();
            w.check(up(w, "Nothing was changed", 5000) != null && play(w, old) == 3, "Cancel: told, nothing changed: " + play(w, old) + " of 3 as before");

            Emu.sleep(6000);
            SoundWalkRig.ui(() -> { line(w).opened(); return null; });
            held = hold("MAKES");
            w.tap("=Put it right");
            w.check(up(w, "Putting the cleaned sound right", 5000) != null, "the card is up again");
            int leaks = leaks();
            SoundWalkRig.ui(() -> { w.a.finish(); return null; });
            w.check(SoundWalkRig.until(10_000, () -> w.a.isDestroyed()), "the editor is gone");
            Emu.sleep(1000);
            w.check(leaks() == leaks, "and its card with it: Android names no leaked window");
            held.countDown();
            Emu.sleep(2000);
            w.check(lineWhile(w::again), "opened again: the line comes again");
            w.check(play(w, old) == 3, "nothing had changed: " + play(w, old) + " of 3 as before");
        });
        w.step("Export", () -> {
            AtomicInteger n = asked(w);
            w.check(up(w, SAYS, 5000) != null && n.get() == 0, "asked first, no export begins");
            w.shot("export");
            w.tap("Export anyway");
            w.check(SoundWalkRig.until(5000, () -> n.get() == 1), "Export anyway: it goes on, once");

            // pressed before the look is through: everything is unseen and the thread that looks is busy
            ((java.util.Map<?, ?>) SoundWalkRig.get(line(w), "seen")).clear();
            CountDownLatch held = hold("LOOKS");
            AtomicInteger early1 = asked(w);
            w.check(up(w, "Looking at the cleaned sound", 3000) != null && early1.get() == 0, "pressed at once: it waits and says so");
            w.shot("waits");
            held.countDown();
            w.check(up(w, SAYS, 8000) != null && early1.get() == 0, "then it asks");
            w.tap("Export anyway");

            // and Cancel while it waits
            ((java.util.Map<?, ?>) SoundWalkRig.get(line(w), "seen")).clear();
            held = hold("LOOKS");
            AtomicInteger none = asked(w);
            w.check(up(w, "Looking at the cleaned sound", 3000) != null, "it waits again");
            w.tap("=Cancel");
            held.countDown();
            Emu.sleep(3000);
            w.check(none.get() == 0 && up(w, "runs early", 500) == null, "Cancel: no question and no export");

            // a sound added since, cleaned before elsewhere
            AudioClip two = new AudioClip(w.sound("lane"));
            File other = new File(old.getParentFile(), name.replace("0123", "4567"));
            Files.copy(early.toPath(), other.toPath(), StandardCopyOption.REPLACE_EXISTING);
            String film = two.getBakedFromUri();
            two.setSourceUri(Uri.fromFile(other));
            two.setBakedFrom(film, other.getAbsolutePath());
            com.fadcam.ui.faditor.model.Timeline t = w.timeline();
            SoundWalkRig.ui(() -> { t.addAudioClip(two, false); return null; });
            AtomicInteger added = asked(w);
            w.check(up(w, "The cleaned sound of 4 clips runs early", 8000) != null && added.get() == 0, "a clip added since is found too");
            w.tap("Export anyway");

            // looking never ends
            most.set(null, 3000L);
            SoundWalkRig.ui(() -> { two.setBakedFrom(film, old.getParent() + "/fix-0-" + ALL + "-89ab0123cdef4567.m4a"); return null; });
            held = hold("LOOKS");
            AtomicInteger stuck = asked(w);
            Emu.sleep(1000);
            w.check(stuck.get() == 0, "it waits");
            w.check(up(w, "runs early", 8000) != null, "after its time it goes on with what it knows");
            w.tap("Export anyway");
            held.countDown();
            Emu.sleep(2000);
            w.check(stuck.get() == 1, "and the export begins once: " + stuck.get());
            most.set(null, 10_000L);

            // by the button
            Files.copy(right.toPath(), ClosedCopy.right(other).toPath(), StandardCopyOption.REPLACE_EXISTING);
            int told = w.filesTold();
            w.tap(R.id.btn_export);
            w.see("=Export now", 20_000);
            Emu.sleep(1000);
            w.tap("=Export now");
            w.check(up(w, "runs early", 10_000) != null, "Export now: the same question");
            w.shot("export-now");
            w.tap("=Put it right");
            w.check(up(w, "Press Export again", 15_000) != null, "put right, and it says to press Export again");
            w.check(play(w, ClosedCopy.right(old)) == 3 && w.filesTold() == told, "all right now, and no film was made");
        });
        w.end();
    }
}