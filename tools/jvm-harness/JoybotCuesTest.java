package com.fadcam.ui.lobby;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Every tool Joybot's agent can run has an animation (owner, 12-04: "Every possible thing that he can receive feedback
 * from in the conversation, he should have some animation for responding"). Scans the app's own tool list (every
 * {@code ActionSpec.of("…")} and ToolRouter's older tools), so a tool added later without an animation fails here.
 * Usage: {@code bash tools/jvm-harness/run-joybot-cues.sh}
 */
public class JoybotCuesTest {
    private static int fails = 0, checks = 0;
    private static void check(boolean ok, String what) { checks++; if (!ok) { fails++; if (fails < 60) System.out.println("FAIL " + what); } }

    static final String AI = "app/src/main/java/com/fadcam/ui/faditor/ai";

    public static void main(String[] a) throws Exception {
        Set<String> acts = acts();
        Set<String> tools = tools();
        check(tools.size() > 120, "found the app's tools: " + tools.size());

        // every animation on the table is one he has
        Set<String> onTable = new HashSet<>();
        for (String[] row : JoybotCues.TABLE) {
            check(acts.contains(row[0]), "animation " + row[0] + " is packed (acts.json)");
            for (int i = 1; i < row.length; i++) check(onTable.add(row[i]), row[i] + " is on the table once, not twice");
        }
        // every tool shows something
        Set<String> own = new HashSet<>(java.util.Arrays.asList(JoybotCues.OWN_SHOW));
        Set<String> missing = new TreeSet<>();
        for (String t : tools) if (JoybotCues.forTool(t) == null && !own.contains(t)) missing.add(t);
        check(missing.isEmpty(), "every tool has an animation; missing: " + missing);
        // the player's quick edits are named from their catalogue (player_edit_<id>), so the scan cannot see them
        check("color-grading".equals(JoybotCues.forTool("player_edit_look_bw")), "a look shows colour grading");
        check("listening".equals(JoybotCues.forTool("player_edit_clean_voice")), "clean my voice shows listening");
        check("cutting-film".equals(JoybotCues.forTool("player_edit_cut_after")), "a trim shows cutting film");
        check(JoybotCues.forTool("player_editx") == null, "only player_edit_ names are quick edits");
        // nothing on the table that is not a tool (a typo would never match)
        Set<String> stale = new TreeSet<>();
        for (String t : onTable) if (!tools.contains(t)) stale.add(t);
        check(stale.isEmpty(), "every name on the table is a real tool; not found: " + stale);

        // the chat's working line, as JoybotAgent writes it
        check("cutting-film".equals(JoybotCues.forTask("split clip")), "a plain run: 'split clip'");
        check("cutting-film".equals(JoybotCues.forTask("Step 2 of up to 8 · split clip")), "a director run: 'Step 2 of up to 8 · split clip'");
        check("inspecting-video".equals(JoybotCues.forTask("looking")), "looking at a picture");
        check("painting".equals(JoybotCues.forTask("joybrush draw")), "drawing in JoyBrush paints");
        check("painting".equals(JoybotCues.forTask("author sprite animation")), "making an animation paints");
        check(JoybotCues.forTask("Transcribing “Intro”") == null, "a tool's own progress words go by their words");

        // the kinds of thinking
        check("brainstorming".equals(JoybotCues.thinkingFor("give me some ideas for a title")), "ideas: brainstorming");
        check("comparing-videos".equals(JoybotCues.thinkingFor("compare these two takes")), "compare: two screens");
        check("choosing-video".equals(JoybotCues.thinkingFor("which clip is best?")), "a choice: A, B, C");
        check("checklists".equals(JoybotCues.thinkingFor("make a plan for the edit")), "a plan: the checklist");
        check("reading-transcript".equals(JoybotCues.thinkingFor("summarise what was said")), "reading: the scroll");
        check(JoybotCues.thinkingFor("trim the end") == null, "a plain job: his plain thinking");
        for (String n : new String[]{"brainstorming", "comparing-videos", "choosing-video", "checklists", "reading-transcript"})
            check(acts.contains(n), "thinking animation " + n + " is packed");

        System.out.println(tools.size() + " tools; " + checks + " checks, " + fails + " failed");
        if (fails > 0) System.exit(1);
        System.out.println("JoybotCuesTest OK");
    }

    static Set<String> acts() throws IOException {
        String json = new String(Files.readAllBytes(Paths.get("app/src/main/assets/joybot/acts.json")), StandardCharsets.UTF_8);
        Set<String> s = new HashSet<>();
        Matcher m = Pattern.compile("\"name\": \"([a-z-]+)\"").matcher(json);
        while (m.find()) s.add(m.group(1));
        return s;
    }

    /** Every tool name the app declares: ActionSpec.of("…") anywhere under ai/, ToolRouter's legacy lists, and the
     *  three the agent adds itself (look, propose_plan, more_tools). */
    static Set<String> tools() throws IOException {
        Set<String> s = new TreeSet<>();
        Pattern spec = Pattern.compile("ActionSpec\\.of\\(\\s*\"([a-z_0-9]+)\"");
        try (Stream<Path> files = Files.walk(Paths.get(AI))) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                Matcher m = spec.matcher(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
                while (m.find()) s.add(m.group(1));
            }
        }
        String router = new String(Files.readAllBytes(Paths.get(AI, "joybot/ToolRouter.java")), StandardCharsets.UTF_8);
        Matcher l = Pattern.compile("legacy\\(([^;]*)\\);").matcher(router);
        while (l.find()) {
            Matcher q = Pattern.compile("\"([a-z_0-9]+)\"").matcher(l.group(1));
            boolean family = true;
            while (q.find()) { if (family) { family = false; continue; } s.add(q.group(1)); }
        }
        // the executor's own switch (older tools that never got an ActionSpec)
        String exec = new String(Files.readAllBytes(Paths.get(AI, "AIToolExecutor.java")), StandardCharsets.UTF_8);
        int from = exec.indexOf("switch (toolName)"), to = exec.indexOf("unknown tool", from);
        check(from > 0 && to > from, "found the executor's tool switch");
        Matcher c = Pattern.compile("case \"([a-z_0-9]+)\":").matcher(from > 0 && to > from ? exec.substring(from, to) : "");
        while (c.find()) s.add(c.group(1));
        s.add("look");
        s.add("looking");              // the agent's working line while it looks at a picture (JoybotAgent)
        s.add("propose_plan");
        s.add("more_tools");
        return s;
    }
}
