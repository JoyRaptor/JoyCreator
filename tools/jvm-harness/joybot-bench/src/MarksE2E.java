import com.fadcam.ui.faditor.ai.joybot.MarkBook;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.project.BookmarkStore;

import java.io.File;

/** R-ST9 through the real chat loop: the marks are as asked, his Undo has its name, and one press puts every mark back. */
final class MarksE2E {
    private MarksE2E() { }

    private static final String MARKED = "Waves@2000/0 Dog@6000/3 [Best bit 1000-3000/2] [2000, 6000]";

    private static File dir(String p) { return TroubleE2E.st.projectDir(p); }

    private static String marks(String p) {
        StringBuilder b = new StringBuilder();
        MarkerWorkspace.State s = MarkBook.load(dir(p));
        for (MarkerWorkspace.Point o : s.sortedPoints()) b.append(o.name).append('@').append(o.timeMs).append('/').append(o.color).append(' ');
        for (MarkerWorkspace.Region o : s.sortedRegions()) {
            b.append('[').append(o.name).append(' ').append(o.inMs).append('-').append(o.outMs).append('/').append(o.color)
                    .append(s.loopEnabled && o.id.equals(s.activeRegionId) ? " loops] " : "] ");
        }
        return b + "" + BookmarkStore.load(dir(p));
    }

    /** Two markers and a region, as the Marks drawer leaves them. */
    private static String marked() throws Exception {
        String p = TroubleE2E.project();
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        s.points.add(new MarkerWorkspace.Point("Waves", 2000, 0));
        s.points.add(new MarkerWorkspace.Point("Dog", 6000, 3));
        s.regions.add(new MarkerWorkspace.Region("Best bit", 1000, 3000, 2));
        if (!MarkBook.save(dir(p), s)) throw new IllegalStateException("marks not saved");
        return p;
    }

    private static void mark(String what, String p, String tool, String args, String then, String undo) throws Exception {
        String was = marks(p);
        TroubleE2E.Told t = EffectsE2E.ask(p, what, tool, args);
        String said = EffectsE2E.answer(t);
        EffectsE2E.check(what + ": as asked", marks(p).equals(then), "is " + marks(p) + " wanted " + then + "   " + said.substring(Math.max(0, said.length() - 400)));
        EffectsE2E.did(what, t, true, undo);
        EffectsE2E.check(what + ": the marks are as they were", marks(p).equals(was), marks(p));
    }

    static void all() throws Exception {
        mark("rename a marker", marked(), "change_marker", "{\"marker\":\"1\",\"name\":\"Big wave\"}",
                "Big wave@2000/0 Dog@6000/3 [Best bit 1000-3000/2] [2000, 6000]", "Undo Joybot's marker change on “Waves”");
        mark("move and colour a marker", marked(), "change_marker", "{\"marker\":\"dog\",\"at\":500,\"colour\":\"GREEN\"}",
                "Dog@500/1 Waves@2000/0 [Best bit 1000-3000/2] [500, 2000]", "Undo Joybot's marker change on “Dog”");
        mark("one colour for all", marked(), "change_marker", "{\"marker\":\"all\",\"colour\":\"RED\"}",
                "Waves@2000/3 Dog@6000/3 [Best bit 1000-3000/2] [2000, 6000]", "Undo Joybot's marker change");
        mark("delete the marker at 6 seconds", marked(), "delete_marker", "{\"marker\":\"0:06\"}",
                "Waves@2000/0 [Best bit 1000-3000/2] [2000]", "Undo Joybot's marker delete of “Dog”");
        mark("delete all markers", marked(), "delete_marker", "{\"marker\":\"all\"}", "[Best bit 1000-3000/2] []", "Undo Joybot's 2 marker deletes");
        mark("a marker with a name", marked(), "add_marker", "{\"at\":4000,\"name\":\"Kite\",\"colour\":\"ORANGE\"}",
                "Waves@2000/0 Kite@4000/2 Dog@6000/3 [Best bit 1000-3000/2] [2000, 4000, 6000]", "Undo Joybot's marker");
        mark("a region, looping", marked(), "set_region", "{\"from\":5000,\"to\":7000,\"name\":\"Ball\",\"colour\":\"PURPLE\",\"loop\":true}",
                "Waves@2000/0 Dog@6000/3 [Best bit 1000-3000/2] [Ball 5000-7000/0 loops] [2000, 6000]", "Undo Joybot's region “Ball”");
        mark("a longer region", marked(), "set_region", "{\"region\":\"best bit\",\"to\":4000}",
                "Waves@2000/0 Dog@6000/3 [Best bit 1000-4000/2] [2000, 6000]", "Undo Joybot's region change on “Best bit”");
        mark("delete a region", marked(), "delete_region", "{\"region\":\"1\"}", "Waves@2000/0 Dog@6000/3 [2000, 6000]", "Undo Joybot's region delete of “Best bit”");
        mark("the first region of a project", TroubleE2E.project(), "set_region", "{\"from\":1000,\"to\":2000,\"name\":\"A\"}", "[A 1000-2000/0] []", "Undo Joybot's region “A”");

        String p = marked();
        long end = EffectsE2E.tl(p).getTotalDurationMs();
        MarkerWorkspace.State only = MarkBook.load(dir(p));
        only.regions.clear();
        MarkBook.save(dir(p), only);
        mark("chapters", p, "chapters_from_markers", "{}",
                "Waves@2000/0 Dog@6000/3 [Intro 0-2000/0] [Waves 2000-6000/1] [Dog 6000-" + end + "/2] [2000, 6000]", "Undo Joybot's 3 regions");

        p = marked();
        EffectsE2E.refused("a marker there isn't", EffectsE2E.ask(p, "delete the cat", "delete_marker", "{\"marker\":\"cat\"}"), "no marker", "“Waves” at 0:02 (purple)");
        EffectsE2E.refused("a region that ends before it begins", EffectsE2E.ask(p, "a region", "set_region", "{\"from\":5000,\"to\":4000}"), "begins before it ends");
        EffectsE2E.refused("two markers in one place", EffectsE2E.ask(p, "move the dog", "change_marker", "{\"marker\":\"dog\",\"at\":2000}"), "already at 0:02");
        String said = EffectsE2E.answer(EffectsE2E.ask(p, "what marks are there", "list_markers", "{}"));
        EffectsE2E.check("the marks are read out", said.contains("1 “Waves” at 0:02 (purple), 2 “Dog” at 0:06 (red). Regions: 1 “Best bit” 0:01–0:03 (orange)."), said.substring(Math.max(0, said.length() - 400)));
        EffectsE2E.check("no refusal touched them", marks(p).equals(MARKED), marks(p));

        // The person has gone on: only his own change goes.
        p = marked();
        EffectsE2E.ask(p, "call the first marker Big wave", "change_marker", "{\"marker\":\"1\",\"name\":\"Big wave\"}");
        MarkerWorkspace.State own = MarkBook.load(dir(p));
        own.points.get(1).color = 1;
        own.points.add(new MarkerWorkspace.Point("Mine", 7000, 2));
        MarkBook.save(dir(p), own);
        EffectsE2E.person(p, pr -> pr.getTimeline().getClip(0).setAudioMuted(true));
        EffectsE2E.check("his Undo leaves the person's own marks", EffectsE2E.hisUndo(p) && marks(p).equals("Waves@2000/0 Dog@6000/1 Mine@7000/2 [Best bit 1000-3000/2] [2000, 6000, 7000]"), marks(p));
    }
}
