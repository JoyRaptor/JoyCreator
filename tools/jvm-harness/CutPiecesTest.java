import com.fadcam.ui.faditor.layers.LinkGroup;
import com.fadcam.ui.faditor.layers.LinkMember;
import com.fadcam.ui.faditor.layers.LinkedProperty;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.Map;
import java.util.UUID;

/**
 * STU-joybotcuts, STU-botwebcam: film taken out of a clip within one edit, and what else the same edit may do beside it. (The plain
 * cut against the same cut by hand is the Joybot bench's: run-joybot-bench.sh --cuts.)
 *
 * Run: bash tools/jvm-harness/run-cutpieces.sh
 */
public class CutPiecesTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name, String is) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name + "   " + is); } }

    static Timeline tl;
    static MarkerWorkspace.State marks;

    static Clip clip(String file, long ms) {
        Clip c = new Clip(android.net.Uri.parse("file:///" + file + ".mp4"), ms);
        c.setInPointMs(0);
        c.setOutPointMs(ms);
        return c;
    }

    /** Film a 0-10 s, film b 10-20 s. */
    static void film() {
        tl = new Timeline();
        tl.addClip(clip("a", 10_000));
        tl.addClip(clip("b", 10_000));
        tl.setRippleMode("ripple");
        marks = new MarkerWorkspace.State();
        tl.marks().set(marks);
    }

    static TextOverlayItem title(long from, long to) {
        TextOverlayItem t = new TextOverlayItem("t", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(from, to);
        tl.addTextOverlay(t);
        return t;
    }

    static Clip webcam(int film) {
        Clip a = tl.getClip(film), c = clip("cam" + film, 10_000);
        c.setLayerId("video");
        c.setAudioMuted(true);
        c.setOverlayStartMs(tl.getClipStartMs(film));
        Timeline.linkClips(a, c);
        tl.addOverlayClip(c);
        return c;
    }

    /** As EditScriptApplier's REMOVE_SPAN: the first piece keeps the name. Times are the file's. */
    static void take(String file, long from, long to) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (!String.valueOf(c.getSourceUri()).contains("/" + file + ".") || from < c.getInPointMs() || to > c.getOutPointMs()) continue;
            tl.filmTakenOut(c.getId());
            tl.removeClip(i);
            boolean kept = false;
            int at = i;
            if (from > c.getInPointMs()) { tl.addClip(at++, piece(c, c.getInPointMs(), from, true)); kept = true; }
            if (to < c.getOutPointMs()) tl.addClip(at, piece(c, to, c.getOutPointMs(), !kept));
            return;
        }
        throw new AssertionError("no such film");
    }

    static Clip piece(Clip of, long in, long out, boolean same) {
        Clip p = new Clip(of, same ? of.getId() : UUID.randomUUID().toString());
        p.setInPointMs(in);
        p.setOutPointMs(out);
        return p;
    }

    static void is(String name, TextOverlayItem t, long from, long to) {
        check(t.getStartMs() == from && t.getEndMs() == to, name, t.getStartMs() + "-" + t.getEndMs() + ", due " + from + "-" + to);
    }

    /** Wherever a webcam shows, it shows the film's own moment; and every piece of it is tied to that piece of film. */
    static void inStep(String name) {
        StringBuilder off = new StringBuilder();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip f = tl.getClip(i);
            long at = tl.getClipStartMs(i);
            Clip with = null;
            for (Clip c : tl.getOverlayClips()) if (Math.abs(c.getOverlayStartMs() - at) <= 1) with = c;
            if (with == null) { off.append("none at ").append(at).append("; "); continue; }
            if (Math.abs(with.getInPointMs() - f.getInPointMs()) > 1 || Math.abs(with.getOutPointMs() - f.getOutPointMs()) > 1) {
                off.append(at).append(": film ").append(f.getInPointMs()).append("-").append(f.getOutPointMs()).append(", webcam ").append(with.getInPointMs()).append("-").append(with.getOutPointMs()).append("; ");
            }
            if (tl.findLinkedClip(f) != with || tl.findLinkedClip(with) != f) off.append(at).append(": not one; ");
        }
        check(off.length() == 0, name, off.toString());
    }

    public static void main(String[] x) {
        // Both clips are cut in one edit: each layer goes with its own film, and so does each webcam.
        film();
        webcam(0);
        webcam(1);
        TextOverlayItem late = title(8000, 9000), over = title(1500, 3500), next = title(18_000, 19_000), across = title(9500, 12_500);
        Map<String, Long> b = tl.beginStructural();
        take("a", 2000, 3000);
        take("a", 5000, 5500);
        take("b", 1000, 2000);
        tl.endStructural(b);
        is("both cut: late over the first", late, 6500, 7500);
        is("both cut: over a cut, its end on its word", over, 1500, 2500);
        is("both cut: late over the second", next, 15_500, 16_500);
        is("both cut: from the first into the second's cut, over its own last words", across, 8000, 10_000);
        inStep("both cut: each webcam with its film");

        // The other clip gets another speed in the same edit.
        film();
        webcam(0);
        TextOverlayItem one = title(6000, 7000), two = title(14_000, 15_000);
        b = tl.beginStructural();
        take("a", 2000, 3000);
        tl.getClip(tl.getClipCount() - 1).setSpeedMultiplier(2f);
        tl.endStructural(b);
        is("cut, and the next twice as fast: over the cut one", one, 5000, 6000);
        check(two.getStartMs() == 11_000, "cut, and the next twice as fast: over that one, on its moment", "" + two.getStartMs());

        // The order changed in the same edit.
        film();
        one = title(6000, 7000);
        across = title(9500, 10_500);
        b = tl.beginStructural();
        take("a", 2000, 3000);
        Clip last = tl.getClip(tl.getClipCount() - 1);
        tl.removeClip(tl.getClipCount() - 1);
        tl.addClip(0, last);
        tl.endStructural(b);
        is("cut, and the next put first: over the cut one", one, 15_000, 16_000);
        is("cut, and the next put first: from one into the other, its own length", across, 18_500, 19_500);

        // Only the beginning, only the end: a cut too, as Clean has it; told by nobody it is a trim, and that keeps lengths.
        film();
        webcam(0);
        TextOverlayItem first = title(500, 2500);
        one = title(4000, 5000);
        b = tl.beginStructural();
        take("a", 0, 1000);
        tl.endStructural(b);
        is("the beginning out: over it and on", first, 0, 1500);
        is("the beginning out: later", one, 3000, 4000);
        check(Math.abs(tl.getOverlayClips().get(0).getInPointMs() - 1000) <= 1 && tl.getOverlayClips().get(0).getOverlayStartMs() == 0, "the beginning out: the webcam too", "" + tl.getOverlayClips().get(0).getInPointMs());
        film();
        webcam(0);
        one = title(8500, 9500);
        two = title(12_000, 13_000);
        b = tl.beginStructural();
        take("a", 9000, 10_000);
        tl.endStructural(b);
        is("the end out: over it", one, 8500, 9500);
        is("the end out: over the next clip", two, 11_000, 12_000);
        check(Math.abs(tl.getOverlayClips().get(0).getOutPointMs() - 9000) <= 1, "the end out: the webcam too", "" + tl.getOverlayClips().get(0).getOutPointMs());
        film();
        first = title(500, 2500);
        b = tl.beginStructural();
        tl.getClip(0).setInPointMs(1000);
        tl.endStructural(b);
        is("the same start dragged: its length stays", first, 0, 2000);

        // No film taken out: nothing here has a say.
        film();
        Clip cam = webcam(0);
        one = title(6000, 7000);
        b = tl.beginStructural();
        Clip a = tl.getClip(0);
        tl.removeClip(0);
        tl.addClip(0, piece(a, 0, 4000, true));
        tl.addClip(1, piece(a, 4000, 10_000, false));
        tl.endStructural(b);
        is("a split", one, 6000, 7000);
        check(tl.getOverlayClips().size() == 1 && tl.getOverlayClips().get(0) == cam, "a split: the webcam is left alone", "" + tl.getOverlayClips().size());
        film();
        one = title(16_000, 17_000);
        b = tl.beginStructural();
        tl.addClip(1, piece(tl.getClip(0), 2000, 4000, false));
        tl.endStructural(b);
        is("a copy of a part put in", one, 18_000, 19_000);
        film();
        tl.setRippleMode("gap");
        cam = webcam(0);
        one = title(6000, 7000);
        b = tl.beginStructural();
        take("a", 2000, 3000);
        tl.endStructural(b);
        is("the layers are told to stay", one, 6000, 7000);

        // A webcam somebody moved, or cut loose, is a picture like any other; it goes with its film and stays whole.
        for (int k = 0; k < 2; k++) {
            film();
            cam = webcam(0);
            if (k == 0) cam.setOverlayStartMs(4000); else tl.unlinkClip(cam);
            b = tl.beginStructural();
            take("a", 2000, 3000);
            tl.endStructural(b);
            Clip now = tl.getOverlayClips().get(0);
            check(tl.getOverlayClips().size() == 1 && now.getInPointMs() == 0 && now.getOutPointMs() == 10_000 && now.getOverlayStartMs() == (k == 0 ? 3000 : 0),
                    k == 0 ? "a moved webcam stays whole" : "a webcam cut loose stays whole", tl.getOverlayClips().size() + " at " + now.getOverlayStartMs());
        }

        // One that ends before its film does.
        film();
        cam = webcam(0);
        cam.setOutPointMs(4000);
        b = tl.beginStructural();
        take("a", 2000, 3000);
        take("a", 6000, 7000);
        tl.endStructural(b);
        check(tl.getOverlayClips().size() == 2, "a short webcam: two pieces", "" + tl.getOverlayClips().size());
        Clip end = tl.getOverlayClips().get(1);
        check(end.getOverlayStartMs() == 2000 && Math.abs(end.getInPointMs() - 3000) <= 1 && Math.abs(end.getOutPointMs() - 4000) <= 1, "a short webcam: its second on its moment", end.getOverlayStartMs() + ": " + end.getInPointMs() + "-" + end.getOutPointMs());

        // Kept together with the clip: it still goes with its own moment, and is not pulled back to the first piece afterwards.
        film();
        one = title(6000, 7000);
        LinkGroup g = new LinkGroup("g");
        g.properties.add(LinkedProperty.TIME);
        g.members.add(new LinkMember("clip", tl.getClip(0).getId(), false));
        g.members.add(new LinkMember("textOverlay", one.getId(), false));
        tl.addLinkGroup(g);
        tl.rebaselineLinkOffsets();
        b = tl.beginStructural();
        take("a", 2000, 3000);
        tl.endStructural(b);
        is("in a group with the clip", one, 5000, 6000);
        b = tl.beginStructural();
        tl.endStructural(b);
        is("in a group with the clip, after the next edit", one, 5000, 6000);

        // Regions, and a sound that runs on.
        film();
        MarkerWorkspace.Region in = new MarkerWorkspace.Region("in", 2200, 2800, 1), on = new MarkerWorkspace.Region("on", 1500, 4000, 1), far = new MarkerWorkspace.Region("far", 12_000, 13_000, 1);
        marks.regions.add(in);
        marks.regions.add(on);
        marks.regions.add(far);
        AudioClip bed = new AudioClip(android.net.Uri.parse("file:///bed.mp3"), 20_000);
        bed.setInPointMs(0);
        bed.setOutPointMs(20_000);
        bed.setOffsetMs(0);
        tl.addAudioClip(bed);
        b = tl.beginStructural();
        take("a", 2000, 3000);
        tl.endStructural(b);
        check(!marks.regions.contains(in), "a region that lay in the cut is gone", "" + marks.regions.size());
        check(on.inMs == 1500 && on.outMs == 3000, "a region over the cut", on.inMs + "-" + on.outMs);
        check(far.inMs == 11_000 && far.outMs == 12_000, "a region over the next clip", far.inMs + "-" + far.outMs);
        check(bed.getOffsetMs() == 0 && bed.getInPointMs() == 0 && bed.getOutPointMs() == 20_000, "the music stands", bed.getOffsetMs() + ": " + bed.getInPointMs() + "-" + bed.getOutPointMs());

        System.out.println("CutPiecesTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
