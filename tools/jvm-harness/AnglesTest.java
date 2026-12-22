import cc.joycreator.angles.Angles;
import com.fadcam.ui.faditor.model.*;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** FLD-e: a take filmed by several phones, on the real Timeline, Clip and ProjectStorage. Off device. */
public class AnglesTest extends WorkLossStorageTest {

    static Angles.Source phone(String name, long start, long... files) {
        Angles.Source s = new Angles.Source(name, start);
        for (int i = 0; i < files.length; i++) {
            s.files.add(android.net.Uri.parse("file:///sdcard/Movies/" + name + i + ".mp4"));
            s.lengths.add(files[i]);
        }
        return s;
    }

    /** The film as text: file, in, out of every piece. */
    static String film(List<Clip> clips) {
        StringBuilder b = new StringBuilder();
        for (Clip c : clips) {
            String u = c.getSourceUri().toString();
            b.append(u, u.lastIndexOf('/') + 1, u.length() - 4).append(' ')
                    .append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append("; ");
        }
        return b.toString().trim();
    }

    static void is(String what, String got, String want) {
        check(got.equals(want), what + (got.equals(want) ? "" : " (got " + got + ", wanted " + want + ")"));
    }

    static void place(Timeline tl, int index, List<Clip> made) {
        tl.removeClip(index);
        for (int i = made.size() - 1; i >= 0; i--) tl.addClip(index, made.get(i));
    }

    public static void main(String[] args) throws Exception {
        root = Files.createTempDirectory("angles").toFile();

        // Three phones: B began 400 ms before A and stopped early; C came late and split its recording in two files.
        FaditorProject project = new FaditorProject("Take");
        Timeline tl = project.getTimeline();
        List<Angles.Source> phones = new ArrayList<>();
        phones.add(phone("A", 10_400, 20_000));
        phones.add(phone("B", 10_000, 12_000));
        phones.add(phone("C", 13_000, 5_000, 14_000));
        List<Angles.Piece> pieces = Angles.lay(tl, "take-1", phones);

        is("the film shows the first phone, and others only where it has nothing", film(tl.getClips()),
                "B0 0-400; A0 0-20000; C1 12400-14000;");
        check(pieces.size() == 3 && pieces.get(1).fromMs == 400, "the sound's places are the film's places");
        List<Angles.Lane> lanes = Angles.lanes(tl, "take-1");
        check(lanes.size() == 3, "a lane for each phone");
        check(lanes.get(0).clips.get(0).getOverlayStartMs() == 400 && lanes.get(1).clips.get(0).getOverlayStartMs() == 0
                && lanes.get(2).clips.get(1).getOverlayStartMs() == 8_000, "lined up, the first moment at 0");
        boolean whole = true, quiet = true, thin = true;
        for (Clip c : tl.getOverlayClips()) {
            whole &= c.getInPointMs() == 0 && c.getOutPointMs() == c.getSourceDurationMs();
            quiet &= c.isHiddenObject() && c.isLockedObject() && c.isAudioMuted() && !c.isOverlayAudioEnabled();
            thin &= tl.getTrackFlags(c.getLayerId()).collapsed;
        }
        check(whole, "no recording is trimmed");
        check(quiet, "the angles are out of the film: hidden, locked, silent");
        check(thin, "and their lanes are thin");
        boolean silent = true, plain = true;
        for (Clip c : tl.getClips()) {
            silent &= c.isAudioMuted();
            plain &= !c.isHiddenObject() && !c.isLockedObject() && !c.isOverlayClip() && "take-1".equals(c.getTakeId());
        }
        check(silent, "the film's pieces are silent: the sound has its own lane");
        check(plain, "the film's pieces are ordinary clips that know their take");

        // Cut to B 5 s into A (take time 5400). B ends at 12000, so the film goes back to A there.
        Clip a = tl.getClip(1);
        String la = lanes.get(0).layerId, lb = lanes.get(1).layerId, lc = lanes.get(2).layerId;
        List<Clip> made = Angles.cut(tl, a, 5_000, lb);
        is("a cut shows the same moment from the other phone, and goes back when that phone stops", film(made),
                "A0 0-5000; B0 5400-12000; A0 11600-20000;");
        long before = a.getOutPointMs() - a.getInPointMs(), after = 0;
        for (Clip c : made) after += c.getOutPointMs() - c.getInPointMs();
        check(before == after, "a cut never changes the film's length");
        check(film(tl.getClips()).startsWith("B0 0-400; A0 0-20000;"), "asking does not change the film yet");
        place(tl, 1, made);

        // Across C's two files: both are used, back to back.
        is("a phone that saved two files is one angle", film(Angles.cut(tl, tl.getClip(3), 11_600, lc)),
                "C1 4000-12400;");
        Clip early = new Clip(tl.getClip(1));
        early.setOutPointMs(20_000);
        is("and a cut can run from one file into the next", film(Angles.cut(tl, early, 5_000, lc)),
                "A0 0-5000; C0 2400-5000; C1 0-12400;");

        // Nothing to do.
        check(Angles.cut(tl, tl.getClip(1), 3_000, la) == null, "the angle already on is no cut");
        check(Angles.cut(tl, tl.getClip(1), 1_000, lc) == null, "a phone that was not filming yet is no cut");
        check(Angles.cut(tl, tl.getClip(1), 4_950, lb) == null, "a cut in a piece's last frames is no cut");
        check(Angles.cut(tl, tl.getClip(1), 3_000, "somewhere") == null, "an unknown lane is no cut");
        is("a cut in the first frames changes the whole piece", film(Angles.cut(tl, tl.getClip(1), 60, lb)), "B0 400-5400;");

        // The film rearranged: a title clip in front, and the second piece slowed down. The moment is still right.
        Clip title = new Clip(android.net.Uri.parse("file:///sdcard/Movies/title.mp4"), 3_000);
        tl.addClip(0, title);
        check(Angles.showing(tl, title, 100) == null && Angles.cut(tl, title, 1_000, lb) == null, "another clip is left alone");
        Clip slow = tl.getClip(3);
        slow.setSpeedMultiplier(0.5f);
        Angles.Showing sh = Angles.showing(tl, slow, 7_000);
        check(sh != null && sh.lane.layerId.equals(lb) && sh.takeMs == 7_000, "it still knows what it shows and when");
        made = Angles.cut(tl, slow, 7_000, la);
        is("cutting a moved, slowed piece", film(made), "B0 5400-7000; A0 6600-11600;");
        check(made.get(1).getSpeedMultiplier() == 0.5f, "the new angle keeps the piece's speed");

        // In the film and out again: the pieces, a blend further on and a title's hold on its piece.
        String was = film(tl.getClips());
        Clip under = tl.getClip(2);
        long from = tl.getClipStartMs(2);
        TextOverlayItem words = new TextOverlayItem("words", 0, 0.5f, 0.5f, 0.1f, 0f);
        words.setTimeRange(from + 4_000, from + 4_800);
        words.setHostAnchor(under.getId(), 4_000);
        tl.addTextOverlay(words);
        tl.addTransition(new Transition(Transition.Type.values()[1], 300, 3));
        List<Clip> parts = Angles.cut(tl, under, 2_000, lb);
        Angles.Swap swap = new Angles.Swap(tl, under, parts);
        for (int round = 0; round < 2; round++) {
            swap.redo();
            is("round " + round + ": the cut is in the film", film(tl.getClips()).replace(was.substring(0, was.indexOf("A0 ")), "").substring(0, 26),
                    "A0 0-2000; B0 2400-5400; B");
            check(parts.get(1).getId().equals(words.getHostClipId()), "round " + round + ": a title stays with the part under it");
            check(tl.snapshotTransitions().get(0).clipIndex == 4, "round " + round + ": a later blend stays on its seam");
            swap.undo();
            is("round " + round + ": undo brings the film back", film(tl.getClips()), was);
            check(under.getId().equals(words.getHostClipId()) && tl.snapshotTransitions().get(0).clipIndex == 3,
                    "round " + round + ": with its title and blend");
        }
        tl.removeTextOverlay(words);
        tl.clearTransitions();

        // Saved and opened again: still a take.
        ProjectStorage disk = storage();
        disk.save(project);
        Timeline back = storage().load(project.getId()).getTimeline();
        check(Angles.lanes(back, "take-1").size() == 3, "the angles survive save and open");
        is("and can still be cut", film(Angles.cut(back, back.getClip(2), 2_000, lb)), "A0 0-2000; B0 2400-5400;");
        check(!disk.toJson(video("Plain")).contains("takeId"), "an ordinary project saves nothing new");

        System.out.println((fails == 0 ? "PASS" : "FAIL") + " AnglesTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
