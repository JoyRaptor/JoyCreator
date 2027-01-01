import com.fadcam.ui.faditor.audio.CleanSoundReversed;
import com.fadcam.ui.faditor.model.*;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.tools.sound.CleanUpTarget;

import java.io.File;
import java.nio.file.Files;

/**
 * AUD-1c: a clean-up copy for a video clip's and a picture-in-picture's sound, through the REAL Clip, ProjectStorage
 * and the drawer's CleanUpTarget (what the card, On/Off, x and Undo do). Off device; storage harness of
 * run-workloss.sh. The players are proven on the emulator (aud1c_clean_video.sh): a marked item's sound is the copy.
 */
public class CleanSoundTest extends WorkLossStorageTest {

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("clean-sound").toFile();
        File copy = new File(root, "audio_baked/denoise-0-10000-abc.m4a");

        FaditorProject project = video("Clean");
        Clip clip = project.getTimeline().getClip(0);
        String source = clip.getSourceUri().toString();

        // The drawer's target for a video clip
        CleanUpTarget t = CleanUpTarget.of(clip);
        check(t != null && !t.hasCard() && !t.isOn(), "a video clip can take a clean-up and starts without one");
        check(t != null && t.bakeStartMs() == 0 && t.bakeEndMs() == clip.getSourceDurationMs(),
                "its copy covers the whole source (trims, loops and speed never step outside it)");
        check(t != null && t.original().toString().equals(source), "it is made from the clip's own file");

        // Made: plays the copy, the picture's source untouched
        Object none = t.snapshot();
        t.apply(copy, "Reduce noise");
        check(t.hasCard() && t.isOn() && copy.getAbsolutePath().equals(clip.getCleanSoundFile()),
                "a finished copy plays in place of the file's sound");
        check(clip.getSourceUri().toString().equals(source), "the picture still comes from the original file");
        check("Reduce noise".equals(t.kind()), "the card is named after what made it");
        Object made = t.snapshot();

        // Off and On
        check(t.setOn(false) && !t.isOn() && t.hasCard() && clip.getCleanSoundFile() == null
                        && copy.getAbsolutePath().equals(clip.getParkedCleanSound()),
                "Off plays the original and keeps the copy");
        check(!t.setOn(false), "Off twice changes nothing (no empty undo step)");
        check(t.setOn(true) && t.isOn() && clip.getParkedCleanSound() == null, "On brings the copy back");

        // Revert, Undo
        t.revert();
        check(!t.hasCard() && clip.getCleanSoundFile() == null && clip.getCleanSoundKind() == null,
                "x: the original sound and no card");
        t.restore(made);
        check(t.isOn() && copy.getAbsolutePath().equals(clip.getCleanSoundFile()) && "Reduce noise".equals(t.kind()),
                "Undo of x brings the copy and its name back");
        t.restore(none);
        check(!t.hasCard(), "Undo of making it leaves no card");
        t.restore(made);

        // A copy (split, duplicate) carries it
        Clip dup = new Clip(clip);
        check(copy.getAbsolutePath().equals(dup.getCleanSoundFile()) && "Reduce noise".equals(dup.getCleanSoundKind()),
                "a copy of the clip carries its clean sound");

        // Saved and reopened, Off state too
        ProjectStorage disk = storage();
        disk.save(project);
        FaditorProject back = storage().load(project.getId());
        Clip b = back == null ? null : back.getTimeline().getClip(0);
        check(b != null && copy.getAbsolutePath().equals(b.getCleanSoundFile()) && "Reduce noise".equals(b.getCleanSoundKind())
                        && b.getSourceUri().toString().equals(source),
                "the clean sound survives save and reopen, the picture's source unchanged");
        CleanUpTarget.of(clip).setOn(false);
        disk.save(project);
        back = storage().load(project.getId());
        b = back == null ? null : back.getTimeline().getClip(0);
        check(b != null && b.getCleanSoundFile() == null && copy.getAbsolutePath().equals(b.getParkedCleanSound()),
                "an Off copy is saved as Off and kept");

        // Old projects stay byte-identical
        String json = disk.toJson(video("Plain"));
        check(!json.contains("cleanSound") && !json.contains("parkedCleanSound"), "a clip without one saves nothing new");

        // A sound clip keeps its own way (its source points at the copy)
        AudioClip ac = new AudioClip(android.net.Uri.parse("file:///sdcard/Music/v.m4a"), 8000L);
        ac.setInPointMs(1000);
        ac.setOutPointMs(5000);
        CleanUpTarget st = CleanUpTarget.of(ac);
        // 12-22: up to 5 s past each edge, so an edge moved a little later still has clean sound under it (CleanSpan)
        check(st != null && st.bakeStartMs() == 0 && st.bakeEndMs() == 8000, "a sound clip's copy covers its trim and a little past it, never past the recording");
        for (String n : new String[]{"voice_all-5000-9000-0123456789abcdef.m4a", "intime-voice_all-5000-9000-0123456789abcdef.m4a", "unlevelled-intime-voice_all-5000-9000-0123456789abcdef.m4a"}) {
            com.fadcam.ui.faditor.audio.CleanSpan span = com.fadcam.ui.faditor.audio.CleanSpan.of("/p/audio_baked/" + n);
            check(span != null && "voice_all".equals(span.chain) && span.startMs == 5000 && span.endMs == 9000, "the name says what the copy holds: " + n);
        }
        check(st != null && st.playsFromMs() == 1000 && st.playsToMs() == 5000, "its preview is still taken from what it plays");
        AudioClip mid = new AudioClip(android.net.Uri.parse("file:///sdcard/Music/v.m4a"), 60_000L);
        mid.setInPointMs(20_000);
        mid.setOutPointMs(30_000);
        CleanUpTarget mt = CleanUpTarget.of(mid);
        check(mt != null && mt.bakeStartMs() == 15_000 && mt.bakeEndMs() == 35_000 && mt.outgrown() == null, "a piece from the middle: 5 s each side");
        mt.apply(new File("voice_all-15000-35000-0123456789abcdef.m4a"), "Do it all");
        mid.setOutPointMs(34_000);
        check(mt.outgrown() == null, "dragged 4 s wider, the clean copy still covers it");
        mid.setOutPointMs(40_000);
        check(mt.outgrown() != null && "voice_all".equals(mt.outgrown().chain), "dragged 10 s wider, it says the copy is too short, and what to clean it with");
        mt.setOn(false);
        check(mt.outgrown() == null, "Off plays the original, which has it all");
        st.apply(copy, "Fix audio");
        check(ac.getSourceUri().getPath() != null && new File(ac.getSourceUri().getPath()).getAbsoluteFile().equals(copy.getAbsoluteFile()) && "file:///sdcard/Music/v.m4a".equals(ac.getBakedFromUri()),
                "a sound clip still swaps its source to the copy");
        // "Put it right" (STU-cleanholes): another file, nothing else, and Undo gives the first back
        File inTime = new File(root, "audio_baked/intime-denoise-0-10000-abc.m4a");
        for (CleanUpTarget c : new CleanUpTarget[]{t, st}) {
            if (c == t) c.setOn(true);
            Object was = c.snapshot();
            String kind = c.kind(), orig = c.original().toString();
            check(copy.getAbsolutePath().equals(c.copy()), "it says which copy plays: " + c.copy());
            c.replaceCopy(inTime);
            check(inTime.getAbsolutePath().equals(c.copy()) && c.isOn() && kind.equals(c.kind()) && orig.equals(c.original().toString()), "put right: the other file plays, still from " + orig + " by " + kind);
            c.restore(was);
            check(copy.getAbsolutePath().equals(c.copy()) && c.isOn(), "Undo: the first one plays again");
            c.setOn(false);
            check(c.copy() == null, "Off: no copy plays");
            c.setOn(true);
        }
        check(st.setOn(false) && ac.getSourceUri().toString().equals("file:///sdcard/Music/v.m4a"), "a sound clip's Off still plays the original");

        // A picture clip has no sound to clean
        Clip pic = new Clip(android.net.Uri.parse("file:///sdcard/Pictures/p.png"), 3000L);
        pic.setImageClip(true);
        check(CleanUpTarget.of(pic) == null, "a picture clip offers no clean-up");

        // Ping-pong: the reversed copy sits beside the copy, named by the span
        File rev = CleanSoundReversed.fileFor(copy.getAbsolutePath(), 1200, 4800);
        check(rev.getParentFile().equals(copy.getParentFile()) && rev.getName().equals("denoise-0-10000-abc-rev-1200-4800.m4a"),
                "a backward leg's clean copy sits beside the copy, named by its span");
        clip.setLoopMode(Clip.LOOP_MODE_PING_PONG);
        check(CleanSoundReversed.readyFor(clip) == null, "no reversed copy is claimed before it is made");

        System.out.println("CleanSoundTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
