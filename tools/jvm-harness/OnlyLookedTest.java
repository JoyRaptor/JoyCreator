import com.fadcam.joyfolder.SharedCopy;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * STU-opensaves: a save that says nothing new writes nothing and leaves the time alone; everything else is written. Then the two
 * phones: one only looked, the other worked, and the work comes in instead of a second project beside the first.
 */
public class OnlyLookedTest {
    static int passes, fails;

    static void check(boolean ok, String what) {
        if (ok) passes++;
        else {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    static File file(FaditorProject p) { return new File(WorkLossStorageTest.projectDir(p.getId()), "project.json"); }

    static String text(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** Saved once, by a storage of its own, a while ago. */
    static FaditorProject saved(String name, boolean late) throws Exception {
        FaditorProject p = WorkLossStorageTest.video(name);
        if (late) {
            TextOverlayItem t = TextOverlayItem.createImage("file:///sdcard/Pictures/pic.png", 0.35f, 0.5f, 0.3f);
            t.setTimeRange(8_000, 14_000);
            p.getTimeline().addTextOverlay(t);
        }
        check(WorkLossStorageTest.storage().save(p), name + ": saved");
        Thread.sleep(20);
        return p;
    }

    /** As the editor lays it under what outlasts the film. */
    static Clip black(long ms) {
        Clip c = new Clip(android.net.Uri.parse("file:///data/images/gap.png"), ms);
        c.setSourceDurationMs(3_600_000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        c.setDisplayName(SpineTail.AUTO_BLANK_NAME);
        return c;
    }

    public static void main(String[] args) throws Exception {
        WorkLossStorageTest.root = Files.createTempDirectory("onlylooked").toFile();

        // 1. Opened and saved again, at once and queued: byte for byte the same file, and the project keeps its time.
        for (boolean queued : new boolean[]{false, true}) {
            String how = queued ? "queued" : "at once";
            FaditorProject p = saved("plain " + queued, false);
            String was = text(file(p));
            ProjectStorage s = WorkLossStorageTest.storage();
            FaditorProject open = s.load(p.getId());
            long time = open.getLastModified();
            boolean[] told = {false};
            s.setSaveWatcher((id, ok) -> told[0] = ok);
            if (queued) {
                s.saveAsync(open);
                s.flushPendingWrites();
            } else check(s.save(open), how + ": a save with nothing new counts as saved");
            check(told[0], how + ": and is told as saved");
            check(text(file(p)).equals(was), how + ": the file is left alone");
            check(open.getLastModified() == time, how + ": the project keeps its time");

            // a change is written, and the same again is not
            open.setName("another name");
            Thread.sleep(5);
            s.save(open);
            String then = text(file(p));
            check(then.contains("another name") && open.getLastModified() > time, how + ": a change is written, with its time");
            long second = open.getLastModified();
            Thread.sleep(5);
            s.save(open);
            check(text(file(p)).equals(then) && open.getLastModified() == second, how + ": saved again without a change, left alone");
        }

        // 2. The black laid at opening is not a change; what somebody did to it is, and so is anything else.
        FaditorProject p = saved("late title", true);
        String was = text(file(p));
        ProjectStorage s = WorkLossStorageTest.storage();
        FaditorProject open = s.load(p.getId());
        open.getTimeline().addClip(black(4_000));
        s.save(open);
        check(text(file(p)).equals(was), "the black laid at opening alone is not saved");
        open.getTimeline().getTextOverlays().get(0).setTimeRange(8_000, 15_000);
        open.getTimeline().getClip(1).setOutPointMs(5_000);
        s.save(open);
        String longer = text(file(p));
        check(!longer.equals(was) && longer.contains(SpineTail.AUTO_BLANK_NAME), "a title made longer is saved, its black with it");
        ProjectStorage again = WorkLossStorageTest.storage();
        FaditorProject reopened = again.load(p.getId());
        check(reopened.getTimeline().getClipCount() == 2, "opened again with its black");
        again.save(reopened);
        check(text(file(p)).equals(longer), "and only looked at, left alone");
        reopened.getTimeline().getClip(1).setRotationDegrees(90);
        again.save(reopened);
        check(!text(file(p)).equals(longer), "the black turned by hand is saved");

        // 3. Where the file is not what this storage knows, the save goes its usual way.
        p = saved("gone", false);
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        check(file(p).delete() && s.save(open) && file(p).isFile(), "the file is gone: written");
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        Files.write(file(p).toPath(), "{\"id\":".getBytes(StandardCharsets.UTF_8));
        check(s.save(open) && text(file(p)).contains("\"timeline\""), "the file cannot be read: written");
        p = saved("cut short", false);
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        String whole = text(file(p));
        Files.write(file(p).toPath(), whole.substring(0, whole.length() / 2).getBytes(StandardCharsets.UTF_8));
        check(s.save(open) && text(file(p)).endsWith("}") && text(file(p)).contains("\"timeline\""), "the file was cut short since: written");
        p = saved("somebody else", false);
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        ProjectStorage other = WorkLossStorageTest.storage();
        FaditorProject theirs = other.load(p.getId());
        theirs.setName("theirs, longer name");
        other.save(theirs);
        s.save(open);
        check(!text(file(p)).contains("theirs, longer name"), "somebody else wrote it since: the one on the screen is written, as before");

        // A save that failed (a full phone): the next one writes, even when it says what the file says.
        p = saved("after a failed one", false);
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        String name = open.getName();
        File inTheWay = new File(file(p).getPath() + ".tmp", "x");
        check(inTheWay.mkdirs(), "nothing can be written there now");
        open.setName("not written");
        check(!s.save(open), "a change that cannot be written is told");
        check(inTheWay.delete() && inTheWay.getParentFile().delete(), "room again");
        open.setName(name);
        was = text(file(p));
        check(s.save(open) && !text(file(p)).equals(was), "the first save after a failed one is written");
        was = text(file(p));
        Thread.sleep(5);
        check(s.save(open) && text(file(p)).equals(was), "and the one after that, with nothing new, is not");

        // 4. Two phones: this one only looked, the other one worked on it.
        p = saved("two phones", true);
        Map<String, Integer> counts = new HashMap<>(), after = new HashMap<>();
        counts.put("here", 1);
        after.put("here", 1);
        after.put("there", 1);
        SharedCopy.Seen seen = SharedCopy.Seen.next(null, "p", 1, 1, text(file(p)), counts);
        s = WorkLossStorageTest.storage();
        open = s.load(p.getId());
        open.getTimeline().addClip(black(4_000));
        s.save(open);
        check(SharedCopy.turn(seen, text(file(p)), "their work", after, 1) == SharedCopy.Turn.TAKE, "their work comes in, no second project beside it");
        open.setName("worked on here too");
        s.save(open);
        check(SharedCopy.turn(seen, text(file(p)), "their work", after, 1) == SharedCopy.Turn.BOTH, "worked on in both places: both are kept, as before");

        // 5. What a save costs on a long film, 500 pieces and 200 titles: told, not judged.
        p = WorkLossStorageTest.video("long");
        for (int i = 0; i < 499; i++) p.getTimeline().addClip(new Clip(android.net.Uri.parse("file:///sdcard/Movies/a.mp4"), 10_000L));
        for (int i = 0; i < 200; i++) {
            TextOverlayItem t = TextOverlayItem.createImage("file:///sdcard/Pictures/pic.png", 0.35f, 0.5f, 0.3f);
            t.setTimeRange(i * 1_000L, i * 1_000L + (i == 199 ? 6_000_000L : 900L));
            p.getTimeline().addTextOverlay(t);
        }
        p.getTimeline().addClip(black(60_000));
        s = WorkLossStorageTest.storage();
        s.save(p);
        long[] changed = new long[20], same = new long[20];
        for (int i = 0; i < 20; i++) {
            p.setName("long " + i);
            long t0 = System.nanoTime();
            s.save(p);
            changed[i] = System.nanoTime() - t0;
            t0 = System.nanoTime();
            s.save(p);
            same[i] = System.nanoTime() - t0;
        }
        java.util.Arrays.sort(changed);
        java.util.Arrays.sort(same);
        System.out.println("500 pieces, " + file(p).length() / 1024 + " KB: a save with a change " + changed[10] / 1000 + " us, one without " + same[10] / 1000 + " us");

        System.out.println((fails == 0 ? "PASS" : "FAIL") + " OnlyLookedTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
