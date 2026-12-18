package com.fadcam.ui.faditor.ai.joybot;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.BookmarkStore;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * BOT1-d: "add a marker" with no Studio on screen (a phone held upright opens Joybot's chat as its own
 * screen, and the Studio behind it lets go of the project). The marker is added, the request is ONE
 * undo step, and the chat's Undo takes the marker back out of bookmarks.json, the file markers live in.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --markerundo
 */
public final class MarkerUndoE2E {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) wipe(x);
        f.delete();
    }

    static DirectRunner.Result ask(android.content.Context ctx, String pid, String tool, Map<String, Object> args) {
        return DirectRunner.run(ctx, pid, Collections.singletonList(new Idea.Step(tool, args)),
                "Joybot: " + tool, null, null);
    }

    static Map<String, Object> at(long ms) {
        Map<String, Object> m = new HashMap<>();
        m.put("at", ms);
        return m;
    }

    static String noStamp(String json) {
        return json.replaceAll("\"lastModified\":\\s*\\d+", "\"lastModified\":0");
    }

    static String firstDiff(String x, String y) {
        int i = 0, n = Math.min(x.length(), y.length());
        while (i < n && x.charAt(i) == y.charAt(i)) i++;
        int from = Math.max(0, i - 120);
        return "at " + i + "\n   before: " + x.substring(from, Math.min(x.length(), i + 120))
                + "\n   after:  " + y.substring(from, Math.min(y.length(), i + 120));
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/markerundo");
        wipe(dir);
        android.content.Context ctx = new android.content.Context(new File(dir, "files"),
                new File(System.getProperty("bench.assets")));
        ProjectStorage st = new ProjectStorage(ctx);
        String json = new String(Files.readAllBytes(new File(System.getProperty("bench.home"),
                "fixtures/studio-basic.project.json").toPath()), StandardCharsets.UTF_8);
        FaditorProject p = st.fromJson(json);
        if (p == null || !st.save(p)) throw new IllegalStateException("fixture did not load/save");
        String pid = p.getId();
        File pdir = st.projectDir(pid);
        // No editor registered with AIChatState: the upright-phone case (the Studio let go in onPause).
        check("no editor holds the project", !JoybotStorage.isLive(pid), "");

        DirectRunner.Result r = ask(ctx, pid, "add_marker", at(2000));
        check("add_marker runs with no Studio on screen", r.error == null, String.valueOf(r.error));
        check("the marker is in bookmarks.json", BookmarkStore.load(pdir).equals(Arrays.asList(2000L)),
                String.valueOf(BookmarkStore.load(pdir)));
        check("the request is one undo step", r.changed && r.step != null && AIChatState.stepCount(pid) == 1,
                "changed=" + r.changed + " steps=" + AIChatState.stepCount(pid));
        check("the step's before still reads as a project", r.step != null && st.fromJson(r.step.before) != null, "");

        DirectRunner.Result r2 = ask(ctx, pid, "add_marker", at(5000));
        check("a second marker is its own step", r2.error == null && AIChatState.stepCount(pid) == 2,
                r2.error + " steps=" + AIChatState.stepCount(pid));
        List<Long> two = BookmarkStore.load(pdir);
        check("both markers saved", two.equals(Arrays.asList(2000L, 5000L)), String.valueOf(two));

        check("the chat's Undo works", DirectRunner.undo(ctx, pid), "");
        check("one Undo takes back only the newest marker", BookmarkStore.load(pdir).equals(Arrays.asList(2000L)),
                String.valueOf(BookmarkStore.load(pdir)));
        check("the chat's second Undo works", DirectRunner.undo(ctx, pid), "");
        check("bookmarks.json is empty again", BookmarkStore.load(pdir).isEmpty(),
                String.valueOf(BookmarkStore.load(pdir)));
        String back = noStamp(st.toJson(st.load(pid))), was = noStamp(st.toJson(st.fromJson(json)));
        check("the project itself is as it was (save time aside)", back.equals(was), back.equals(was) ? "" : firstDiff(was, back));

        // A read-only run must not touch the markers. (Seen 12-17, before and after this fix: something re-saves
        // project.json during a read-only DirectRunner run, so only its save time differs and the run reports a
        // change. Recorded as its own POINTS row; it does not involve the markers.)
        String s1 = noStamp(ChatMarks.with(pdir, st.toJson(st.load(pid))));
        DirectRunner.Result same = ask(ctx, pid, "list_markers", new HashMap<String, Object>());
        String s2 = noStamp(ChatMarks.with(pdir, st.toJson(st.load(pid))));
        check("reading the markers changes nothing but the save time", s1.equals(s2) && same.error == null,
                s1.equals(s2) ? String.valueOf(same.error) : firstDiff(s1, s2));
        if (same.changed) System.out.println("NOTE a read-only run reported a change (save time only; see the POINTS row)");
        check("the markers stay empty after a read", BookmarkStore.load(pdir).isEmpty(), String.valueOf(BookmarkStore.load(pdir)));

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
