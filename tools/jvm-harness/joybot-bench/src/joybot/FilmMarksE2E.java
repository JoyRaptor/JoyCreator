package com.fadcam.ui.faditor.ai.joybot;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.his.HisBack;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.markers.MarkerWorkspaceStore;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.BookmarkStore;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

/**
 * STU-botmarks: Joybot's own edits carry bookmarks and regions with their film, as they carry layers, and his one Undo brings the
 * clip, the layers and the marks back; its name stays the one it had. With his real tools, without a Studio and beside an open one.
 * Three clips of ten seconds: a, b, c.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --filmmarks
 */
public final class FilmMarksE2E {
    private static final String PID = DoItE2E.PID;
    private static final String MADE = "Waves@12000 [Intro 2000-6000] [Verse 13000-17000] [times 12000] title 14000-16000";
    private static final String CUT = "Waves@2000 [Verse 3000-7000] [times 2000] title 4000-6000";

    private static int pass, fail, n;
    private static android.content.Context ctx;
    private static ProjectStorage st;

    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    private static void same(String what, String want, String got) { check(what, want.equals(got), "is " + got + " | wanted " + want); }

    private static File dir() { return st.projectDir(PID); }

    /** The marks as the next one to open the project finds them, and the title over clip b. */
    private static String told() {
        StringBuilder b = new StringBuilder();
        MarkerWorkspace.State s = MarkBook.load(dir());
        for (MarkerWorkspace.Point p : s.sortedPoints()) b.append(p.name).append('@').append(p.timeMs).append(' ');
        for (MarkerWorkspace.Region r : s.sortedRegions()) b.append('[').append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append("] ");
        b.append("[times ");
        for (long ms : BookmarkStore.load(dir())) b.append(ms);
        b.append("] title ");
        for (TextOverlayItem t : st.load(PID).getTimeline().getTextOverlays()) b.append(t.getStartMs()).append('-').append(t.getEndMs());
        return b.toString();
    }

    private static void fresh(String mode) {
        DoItE2E.put(DoItE2E.clip("a", 4, 9), DoItE2E.clip("b"), DoItE2E.clip("c", 7));
        FaditorProject p = st.load(PID);
        TextOverlayItem t = new TextOverlayItem("Over b", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(14000, 16000);
        p.getTimeline().addTextOverlay(t);
        p.getTimeline().setRippleMode(mode);
        if (!st.save(p)) throw new IllegalStateException("not saved");
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        s.points.add(new MarkerWorkspace.Point("Waves", 12000, 0));
        s.regions.add(new MarkerWorkspace.Region("Intro", 2000, 6000, 1));
        s.regions.add(new MarkerWorkspace.Region("Verse", 13000, 17000, 2));
        if (!MarkBook.save(dir(), s)) throw new IllegalStateException("marks not saved");
        File log = new File(ctx.getFilesDir(), "joybot/history/" + PID + ".gz");
        if (log.exists() && !log.delete()) throw new IllegalStateException("history not cleared");
        AIChatState.drainSteps(PID);
    }

    /** One request of his; its id. */
    private static String he(String tool, Object... args) {
        String id = "film-marks-" + (++n);
        AIChatState.liveWriteRequest = id;
        AIChatState.liveWriteLabel = "Joybot: “make it nice”";
        DirectRunner.Result r = DirectRunner.run(ctx, PID, Collections.singletonList(new Idea.Step(tool, HistoryE2E.args(args))), "Joybot: “make it nice”", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) check("he could " + tool, false, r.error + " / " + r.details);
        return id;
    }

    private static void edit(String what, String want, String undo, String tool, Object... args) {
        fresh("ripple");
        same(what + ": as made", MADE, told());
        String was = DoItE2E.json(), id = he(tool, args);
        same(what + ": the marks went with their film, as the title did", want, told());
        same(what + ": his Undo has its own name", undo, HistoryE2E.full(id));
        check(what + ": one step", AIChatState.stepCount(PID) == 1, "" + AIChatState.stepCount(PID));
        check(what + ": one Undo", DirectRunner.undo(ctx, PID), "");
        same(what + ": and the marks and the title are back", MADE, told());
        same(what + ": and the film", was, DoItE2E.json());
    }

    public static void main(String[] a) throws Exception {
        File root = new File("tools/jvm-harness/out-joybot-runs/filmmarks");
        MarkerUndoE2E.wipe(root);
        ctx = new android.content.Context(new File(root, "files"), new File(System.getProperty("bench.assets")));
        DoItE2E.ctx = ctx;
        DoItE2E.st = st = new ProjectStorage(ctx);
        HistoryE2E.ctx = ctx;

        edit("a clip deleted", CUT, "Undo Joybot's delete of “a”", "delete_clip", "clipId", "a");
        edit("a clip twice as fast", "Waves@7000 [Intro 1000-3000] [Verse 8000-12000] [times 7000] title 9000-11000",
                "Undo Joybot's speed change on “a”", "set_clip_speed", "clipId", "a", "speed", 2.0);
        edit("a piece cut out", "Waves@11000 [Intro 2000-5000] [Verse 12000-16000] [times 11000] title 13000-15000",
                "Undo Joybot's cut", "remove_span", "clipId", "a", "startMs", 3000, "endMs", 4000);
        noMove();
        older();
        gap();
        live();
        notSaved();
        newer();
        timesOnly();
        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** An edit that takes no film out touches neither file. */
    private static void noMove() {
        fresh("ripple");
        long names = MarkerWorkspaceStore.fileFor(dir()).lastModified();
        if (!MarkerWorkspaceStore.fileFor(dir()).setLastModified(names - 60_000)) throw new IllegalStateException("no older time");
        BookmarkStore.fileFor(dir()).setLastModified(names - 60_000);
        he("add_text_overlay", "text", "Hello", "startMs", 1000, "endMs", 2000);
        check("a new title writes no marks", MarkerWorkspaceStore.fileFor(dir()).lastModified() < names - 30_000, "");
    }

    /** Taken back from his history, with the person's own newer work standing. */
    private static void older() {
        fresh("ripple");
        String id = he("delete_clip", "clipId", "a");
        FaditorProject p = st.load(PID);
        p.getTimeline().getClips().get(0).setVolumeLevel(0.4f);
        if (!st.save(p)) throw new IllegalStateException("not saved");
        check("an older cut of his goes from under my newer work", HisBack.takeBack(ctx, PID, id), "");
        same("and the marks and the title are back with it", MADE, told());
        check("my volume stays", Math.abs(st.load(PID).getTimeline().getClips().get(1).getVolumeLevel() - 0.4f) < 0.01, "");

        fresh("ripple");
        id = he("delete_clip", "clipId", "a");
        MarkerWorkspace.State own = MarkBook.load(dir());
        own.regions.get(0).inMs = 3500;
        own.regions.get(0).outMs = 7500;
        MarkBook.save(dir(), own);
        check("a region I moved since stops nothing", HisBack.takeBack(ctx, PID, id), String.valueOf(HisBack.row(ctx, PID, id).plan.why));
        check("and stays where I put it", told().contains("[Verse 3500-7500]"), told());
    }

    /** The person keeps layers where they are: the marks keep their places too. */
    private static void gap() {
        fresh("gap");
        he("delete_clip", "clipId", "a");
        same("with the layers left in their places the marks stay too", MADE, told());
    }

    /** Beside an open Studio, which reads the marks beside the file as it takes the change in. */
    private static final class Studio implements AIChatState.LiveEditor {
        String seen = "";
        boolean takes = true;

        @Override public String snapshotJson() { return st.toJson(st.load(PID)); }

        @Override public boolean adopt(String json, String label, String request) {
            StringBuilder b = new StringBuilder();
            for (MarkerWorkspace.Region r : MarkBook.load(dir()).sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append(' ');
            seen = b.toString();
            return takes && st.save(st.fromJson(json));
        }
    }

    private static void live() {
        fresh("ripple");
        Studio studio = new Studio();
        AIChatState.setLiveEditor(PID, studio);
        try {
            String id = he("delete_clip", "clipId", "a");
            same("the open Studio finds them moved as it takes the cut in", "Verse 3000 ", studio.seen);
            same("and they are", CUT, told());
            check("taken back in the open Studio", HisBack.takeBack(ctx, PID, id), "");
            same("all is back", MADE, told());
        } finally { AIChatState.clearLiveEditor(studio); }
    }

    private static void notSaved() throws Exception {
        fresh("ripple");
        String was = DoItE2E.json(), marks = bytes(MarkerWorkspaceStore.fileFor(dir())), times = bytes(BookmarkStore.fileFor(dir()));
        Studio studio = new Studio();
        studio.takes = false;
        AIChatState.setLiveEditor(PID, studio);
        try {
            DirectRunner.Result r = DirectRunner.run(ctx, PID, Collections.singletonList(new Idea.Step("delete_clip", HistoryE2E.args("clipId", "a"))), "x", null, null);
            check("a Studio that does not take it: he says it did not happen", r.error != null && !r.changed, r.error + " / " + r.details);
        } finally { AIChatState.clearLiveEditor(studio); }
        same("the marks are as they were", MADE, told());
        same("their files too", marks + times, bytes(MarkerWorkspaceStore.fileFor(dir())) + bytes(BookmarkStore.fileFor(dir())));
        same("and the film", was, DoItE2E.json());
    }

    /** Marks a newer Joy Creator made are read, never written: they stay where they were. */
    private static void newer() throws Exception {
        fresh("ripple");
        File f = MarkerWorkspaceStore.fileFor(dir());
        String of = bytes(f), next = of.replaceFirst("(\"schemaVersion\"\\s*:\\s*)1", "$199");
        check("the file is made a newer one", !next.equals(of), of);
        Files.write(f.toPath(), next.getBytes(StandardCharsets.UTF_8));
        String times = bytes(BookmarkStore.fileFor(dir()));
        he("delete_clip", "clipId", "a");
        same("a newer app's marks are not written", next + times, bytes(f) + bytes(BookmarkStore.fileFor(dir())));
        if (!f.delete()) throw new IllegalStateException("not deleted");   // the next one makes its own
    }

    /** An older project with bookmark times and no file for names. */
    private static void timesOnly() {
        fresh("ripple");
        if (!MarkerWorkspaceStore.fileFor(dir()).delete()) throw new IllegalStateException("not deleted");
        BookmarkStore.save(dir(), Collections.singletonList(12000L));
        he("delete_clip", "clipId", "a");
        same("a bookmark without a name goes too", "[2000]", BookmarkStore.load(dir()).toString());
        check("one Undo", DirectRunner.undo(ctx, PID), "");
        same("and it is back", "[12000]", BookmarkStore.load(dir()).toString());
    }

    private static String bytes(File f) throws Exception { return f.exists() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "none"; }
}
