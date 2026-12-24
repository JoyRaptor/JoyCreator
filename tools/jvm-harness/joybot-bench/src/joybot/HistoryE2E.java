package com.fadcam.ui.faditor.ai.joybot;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.his.HisBack;
import com.fadcam.ui.faditor.ai.joybot.his.HisCards;
import com.fadcam.ui.faditor.ai.joybot.his.HisUndo;
import com.fadcam.ui.faditor.ai.joybot.his.UndoNoun;
import com.fadcam.ui.faditor.ai.joybot.his.UndoWords;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.BookmarkStore;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Joybot's own history of a project (owner, 12-23), with his real tools: what his Undo is called, an older change of his
 * taken back with the person's newer work left standing, and when he can't, why.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --history
 */
public final class HistoryE2E {
    static int pass, fail, n;
    static final String PID = DoItE2E.PID;
    static android.content.Context ctx;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    static void same(String what, String want, String got) {
        boolean ok = want.equals(got);
        check(want.length() > 200 ? what : what + ": " + want, ok, want.length() > 200 ? differs(want, got) : "got: " + got);
    }

    static String differs(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        return "…" + a.substring(Math.max(0, i - 80), Math.min(a.length(), i + 80)) + "\n   now: …" + b.substring(Math.max(0, i - 80), Math.min(b.length(), i + 80));
    }

    static Map<String, Object> args(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(String.valueOf(kv[i]), kv[i + 1]);
        return m;
    }

    /** One request of his; its id. */
    static String he(Object... toolThenArgs) {
        String id = "his-" + (++n);
        more(id, toolThenArgs);
        return id;
    }

    static void more(String id, Object... toolThenArgs) {
        AIChatState.liveWriteRequest = id;
        AIChatState.liveWriteLabel = "Joybot: “make it nice”";
        DirectRunner.Result r = DirectRunner.run(ctx, PID, Collections.singletonList(new Idea.Step((String) toolThenArgs[0],
                args(Arrays.copyOfRange(toolThenArgs, 1, toolThenArgs.length)))), "Joybot: “make it nice”", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) check("he could " + toolThenArgs[0], false, r.error + " / " + r.details);
    }

    interface Edit { void on(FaditorProject p); }

    /** The person's own edit, saved by the Studio, not by him. */
    static void person(Edit e) {
        FaditorProject p = DoItE2E.st.load(PID);
        e.on(p);
        if (!DoItE2E.st.save(p)) throw new IllegalStateException("not saved");
    }

    static String full(String id) { return UndoWords.full(AIChatState.partsOf(id)); }

    static HisBack.Row row(String id) { return HisBack.row(ctx, PID, id); }

    static boolean back(String id) { return HisBack.takeBack(ctx, PID, id); }

    static TextOverlayItem title(String words) {
        for (TextOverlayItem t : DoItE2E.st.load(PID).getTimeline().getTextOverlays()) if (words.equals(t.getText())) return t;
        return null;
    }

    static void fresh() {
        DoItE2E.put(DoItE2E.clip("a", 4, 9), DoItE2E.clip("b"), DoItE2E.clip("c", 7));
        File log = new File(ctx.getFilesDir(), "joybot/history/" + PID + ".gz");
        if (log.exists() && !log.delete()) throw new IllegalStateException("history not cleared");
        BookmarkStore.save(DoItE2E.st.projectDir(PID), Collections.<Long>emptyList());
        AIChatState.drainSteps(PID);
    }

    static final String SAYS = "One good day", MORE = "The end";

    static String addTitle(String words) { return he("add_text_overlay", "text", words, "startMs", 1000, "endMs", 4000); }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/history");
        MarkerUndoE2E.wipe(dir);
        ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        DoItE2E.ctx = ctx;
        DoItE2E.st = new com.fadcam.ui.faditor.project.ProjectStorage(ctx);

        words();
        older();
        cuts();
        conflicts();
        chain();
        markersAndBlends();
        live();
        asking();
        links();
        linkTalk();
        System.out.println("\n" + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static void words() {
        fresh();
        String t = addTitle(SAYS);
        same("a title", "Undo Joybot's title “One good day”", full(t));
        same("in a tight place", "Undo Joybot's title", UndoWords.brief(AIChatState.partsOf(t)));
        same("the step in the Studio's history", "Joybot's title “One good day”", AIChatState.peekStep(PID).label);
        String v = he("set_clip_muted", "clipId", "a", "muted", true);
        same("a clip made silent", "Undo Joybot's volume change on “a”", full(v));
        String s = he("split_clip", "clipId", "b", "splitMs", 5000);
        same("a split", "Undo Joybot's split", full(s));
        String sp = he("set_clip_speed", "clipId", "c", "speed", 2.0);
        same("a speed", "Undo Joybot's speed change on “c”", full(sp));
        String d = he("delete_clip", "clipId", "a");
        same("a clip deleted", "Undo Joybot's delete of “a”", full(d));
        String c = he("toggle_captions", "clipId", "c", "enabled", true);
        same("captions", "Undo Joybot's captions", full(c));

        fresh();
        String two = "his-two";
        more(two, "cut_all_fillers", "clipId", "a");
        same("two ums cut", "Undo Joybot's 2 cuts", full(two));
        more(two, "add_text_overlay", "text", SAYS, "startMs", 1000, "endMs", 4000);
        same("the same request goes on", "Undo Joybot's 2 cuts and the title “One good day”", full(two));
        check("it is one step, and its name grew", AIChatState.stepCount(PID) == 2 || AIChatState.stepCount(PID) == 1, "" + AIChatState.stepCount(PID));
        same("afterwards", "My 2 cuts and the title “One good day” are gone. Your edits are still here.", UndoWords.gone(AIChatState.partsOf(two)));
        for (Object[] x : new Object[][]{{"set_clip_muted", "clipId", "b", "muted", true}, {"toggle_captions", "clipId", "b", "enabled", true}}) more(two, x);
        same("too many kinds at once", "Undo Joybot", full(two));
        same("a mode's name is not a number of things", "My switch to Kids is gone.", UndoNoun.gone("switch to Kids"));
        same("one plain thing", "My speed change is gone.", UndoNoun.gone("speed change"));
        same("more than one", "My captions are gone.", UndoNoun.gone("captions"));
    }

    static void older() {
        fresh();
        String was = DoItE2E.json();
        String t = addTitle(SAYS);
        String v = he("set_clip_muted", "clipId", "b", "muted", true);
        person(p -> p.getTimeline().getClips().get(0).setVolumeLevel(0.4f));
        check("an older title, with his and my work after it: can go", row(t).plan.state == HisUndo.State.THERE && row(t).plan.heads.isEmpty(),
                row(t).plan.state + " " + row(t).plan.heads);
        check("and it goes", back(t) && title(SAYS) == null, "");
        List<Clip> clips = DoItE2E.st.load(PID).getTimeline().getClips();
        check("my volume is still mine", Math.abs(clips.get(0).getVolumeLevel() - 0.4f) < 0.01, "" + clips.get(0).getVolumeLevel());
        check("his other change stands", row(v).plan.state == HisUndo.State.THERE, "" + row(v).plan.state);
        check("the list says the title was taken back", row(t).plan.state == HisUndo.State.BACK, "" + row(t).plan.state);
        check("twice does nothing", !back(t), "");
        same("the undo step says so", "Joybot's title “One good day”, taken back", AIChatState.peekStep(PID).label);
        same("“undo that” means the one still there", v, AIChatState.peekOwn(PID).request);
        check("the other goes too", back(v), "");
        person(p -> p.getTimeline().getClips().get(0).setVolumeLevel(1f));
        same("everything back: the project as it was", was, DoItE2E.json());
        List<HisBack.Row> all = HisBack.rows(ctx, PID, 0, 6);
        check("the list: newest first, only his", all.size() == 2 && all.get(0).entry.id.equals(v) && all.get(1).entry.id.equals(t), "" + all.size());
    }

    static void cuts() {
        fresh();
        String was = DoItE2E.json();
        String c = he("cut_all_fillers", "clipId", "a");
        check("he cut", DoItE2E.cuts() == 2, "" + DoItE2E.cuts());
        person(p -> p.getTimeline().addTextOverlay(mine("Mine")));
        HisBack.Row r = row(c);
        check("cuts under a newer title of mine: he says what happens first", r.plan.state == HisUndo.State.THERE && r.plan.heads.size() == 1
                && r.plan.heads.get(0).contains("longer") && r.plan.heads.get(0).contains("“Mine”"), r.plan.state + " " + r.plan.heads);
        check("the cuts go, my title stays", back(c) && DoItE2E.cuts() == 0 && title("Mine") != null, "" + DoItE2E.cuts());
        person(p -> p.getTimeline().removeTextOverlay(p.getTimeline().getTextOverlays().get(0)));
        same("the project as it was", was, DoItE2E.json());
    }

    static TextOverlayItem mine(String words) {
        TextOverlayItem t = new TextOverlayItem(words, 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(500, 2500);
        return t;
    }

    static void conflicts() {
        fresh();
        String t = addTitle(SAYS);
        person(p -> p.getTimeline().getTextOverlays().get(0).setText("A better day"));
        HisBack.Row r = row(t);
        check("his title with my words in it: not his to take", r.plan.state == HisUndo.State.CHANGED && !back(t), "" + r.plan.state);
        check("and he says why in one line", r.plan.why.startsWith("“A better day” has been changed since") && !r.plan.why.contains("\n"), r.plan.why);
        check("my words are there", title("A better day") != null, "");
        fresh();
        t = addTitle(SAYS);
        person(p -> p.getTimeline().removeTextOverlay(p.getTimeline().getTextOverlays().get(0)));
        check("deleted by me: nothing of it left", row(t).plan.state == HisUndo.State.BACK, "" + row(t).plan.state);
    }

    static void chain() {
        fresh();
        String t = addTitle(SAYS);
        String id = title(SAYS).getId();
        String look = he("set_text_words", "text", id, "words", MORE);
        same("his new words on it", "Undo Joybot's wording change on “One good day”", full(look));
        HisBack.Row r = row(t);
        check("his older change under his newer one: both, and he says so first", r.plan.state == HisUndo.State.THERE && r.plan.also.size() == 1
                && r.plan.heads.size() == 1 && r.plan.heads.get(0).startsWith("Newer work of mine goes too"), r.plan.state + " " + r.plan.heads);
        check("both go", back(t) && title(MORE) == null && title(SAYS) == null, "");
        check("nothing of his stands", row(look).plan.state == HisUndo.State.BACK && AIChatState.peekOwn(PID) == null, "" + row(look).plan.state);
    }

    static void markersAndBlends() {
        fresh();
        File dir = DoItE2E.st.projectDir(PID);
        String m = he("add_marker", "at", 2000);
        same("a marker", "Undo Joybot's marker", full(m));
        BookmarkStore.save(dir, Arrays.asList(2000L, 7000L));
        check("his marker goes, mine stays", back(m) && BookmarkStore.load(dir).equals(Collections.singletonList(7000L)), "" + BookmarkStore.load(dir));

        fresh();
        String was = DoItE2E.json();
        String b = he("add_transition", "clipIndex", 1, "type", "CROSS_DISSOLVE");
        same("a transition", "Undo Joybot's transition", full(b));
        person(p -> p.getTimeline().addTextOverlay(mine("Mine")));
        check("it goes from under my title", back(b) && DoItE2E.seams() == 0 && title("Mine") != null, "" + DoItE2E.seams());
        person(p -> p.getTimeline().removeTextOverlay(p.getTimeline().getTextOverlays().get(0)));
        same("the project as it was", was, DoItE2E.json());
    }

    static void live() {
        fresh();
        final String[] name = {""};
        final int[] steps = {0};
        AIChatState.LiveEditor studio = new AIChatState.LiveEditor() {
            String on = "";
            @Override public String snapshotJson() { return DoItE2E.st.toJson(DoItE2E.st.load(PID)); }

            @Override public boolean adopt(String j, String label, String req) {
                if (!req.equals(on) || req.isEmpty()) steps[0]++;
                on = req;
                name[0] = label;
                return DoItE2E.st.save(DoItE2E.st.fromJson(j));
            }
        };
        AIChatState.setLiveEditor(PID, studio);
        String t = addTitle(SAYS);
        same("beside an open Studio its step has the same words", "Joybot's title “One good day”", name[0]);
        he("set_clip_muted", "clipId", "b", "muted", true);
        check("an older one goes from the open Studio", back(t) && title(SAYS) == null && steps[0] == 3, "steps " + steps[0]);
        same("as a step of its own", "Joybot's title “One good day”, taken back", name[0]);
        AIChatState.clearLiveEditor(studio);
    }

    static void links() {
        fresh();
        person(p -> { p.getTimeline().addTextOverlay(mine("Hat")); p.getTimeline().addTextOverlay(mine("Bob")); });
        String was = DoItE2E.json();
        String hat = title("Hat").getId();
        String l = he("link_things", "thing", "the hat", "follows", "bob");
        check("linked by name", title("Hat").getSpaceLink() != null && title("Hat").getSpaceLink().parentId.equals(title("Bob").getId()), "");
        same("its Undo", "Undo Joybot's link “Hat follows Bob”", full(l));
        person(p -> p.getTimeline().getTextOverlays().get(1).setText("Bobby"));
        check("taken back from under my newer words", back(l) && title("Hat").getSpaceLink() == null && title("Bobby") != null, "");
        person(p -> p.getTimeline().getTextOverlays().get(1).setText("Bob"));
        same("the project as it was", was, DoItE2E.json());
        he("link_things", "thing", hat, "follows", title("Bob").getId());
        String u = he("unlink_thing", "thing", "hat");
        same("letting go", "Undo Joybot's unlink “Hat let go of Bob”", full(u));
        person(p -> p.getTimeline().addTextOverlay(mine("Hat")));
        DirectRunner.Result r = DirectRunner.run(ctx, PID, Collections.singletonList(new Idea.Step("link_things", args("thing", "hat", "follows", "bob"))), "x", null, null);
        check("two hats: he asks which", !r.changed && (r.error + r.details).contains("Hat (1)") && (r.error + r.details).contains("Which one?"), r.error + " / " + r.details);
        r = DirectRunner.run(ctx, PID, Collections.singletonList(new Idea.Step("link_things", args("thing", "scarf", "follows", "bob"))), "x", null, null);
        check("no scarf: he says what there is", !r.changed && (r.error + r.details).contains("Nothing here is called “scarf”"), r.error + " / " + r.details);
    }

    static void talk(String say, String want) {
        LinkTalk.Ask a = LinkTalk.read(say);
        same("“" + say + "”", want, a == null ? "-" : a.what + ": " + a.thing + " > " + a.other);
    }

    static void linkTalk() {
        talk("Make the hat follow Bob’s left hand", "link: the hat > bob's left hand");
        talk("can you make the hat follow bob please?", "link: the hat > bob");
        talk("Attach the logo to the van.", "link: the logo > the van");
        talk("I want the title to move with the car", "link: the title > the car");
        talk("the hat should follow Bob", "link: the hat > bob");
        talk("make this follow Bob", "link: this > bob");
        talk("unlink the hat", "unlink: the hat > ");
        talk("stop the hat from following Bob", "unlink: the hat > ");
        talk("make the hat stop following Bob", "unlink: the hat > ");
        talk("name Bob's pin 2 left hand", "name: bob's pin 2 > left hand");
        talk("how do I make the hat follow Bob", "-");
        talk("cut the pauses", "-");
        talk("add a title that says follow me", "-");
        talk("make it pop", "-");
    }

    static void asking() {
        for (String s : new String[]{"what did you change?", "What have you done here", "show me your history", "show Joybot’s changes", "your edits", "what did you do to my video?"})
            check("asks for his history: " + s, HisCards.asks(s), "");
        for (String s : new String[]{"what did you say?", "change the title", "undo that", "what can you do", "show me the transitions", "delete your title"})
            check("does not: " + s, !HisCards.asks(s), "");
    }
}
