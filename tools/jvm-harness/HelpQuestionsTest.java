import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotWords;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a new person asks first gets the right answer, and the buttons the answers name are really called that.
 * Two lists: help_questions.txt (question, room, topic, or - for "he says he doesn't know") and help_labels.txt (topic, words, file, text in the file).
 * Rename a button and this fails, naming the answer that still says the old name. Run by run-helppick.sh.
 */
public final class HelpQuestionsTest {
    private static int pass, fail;
    private static final java.util.regex.Pattern USED = java.util.regex.Pattern.compile("(?:R\\.string\\.|@string/|@plurals/|R\\.plurals\\.)(\\w+)");

    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; return; }
        fail++;
        System.out.println("FAIL  " + what + "  [" + detail + "]");
    }

    private static List<String> lines(String file) throws IOException {
        return Files.readAllLines(Paths.get("tools/jvm-harness/" + file), StandardCharsets.UTF_8);
    }

    private static String read(String file) throws IOException {
        return new String(Files.readAllBytes(Paths.get(file)), StandardCharsets.UTF_8);
    }

    /** Same words, whatever the capitals, the dots after them or the spaces between them. */
    private static String plain(String s) {
        return s.toLowerCase(java.util.Locale.ROOT).replace('’', '\'').replace("…", "").replace("...", "")
                .replace('＋', '+').replaceAll("\\s+", " ").trim();
    }

    /** The text is in the file on a line that is not a comment. */
    private static boolean written(String source, String text) {
        for (String l : source.split("\n")) {
            String t = l.trim();
            if (l.contains(text) && !t.startsWith("//") && !t.startsWith("*") && !t.startsWith("/*") && !t.startsWith("<!--")) {
                return true;
            }
        }
        return false;
    }

    public static void main(String[] argv) throws IOException {
        Map<String, HelpBook.Topic> topics = new HashMap<>();
        for (HelpBook.Topic t : HelpBook.TOPICS) topics.put(t.id, t);

        int asked = 0;
        Set<String> answered = new HashSet<>();
        for (String line : lines("help_questions.txt")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] c = line.split("\t");
            asked++;
            HelpBook.Topic t = HelpBook.find(c[0], JoybotWords.english(), IdeaEngine.Room.valueOf(c[1]));
            if ("-".equals(c[2])) {
                check("'" + c[0] + "' in " + c[1], t == null, "want 'I don't know', got " + (t == null ? "" : t.id));
                continue;
            }
            check("'" + c[0] + "' in " + c[1], t != null && t.id.equals(c[2]),
                    "want " + c[2] + ", got " + (t == null ? "no answer" : t.id));
            answered.add(c[2]);
        }
        check("60 questions or more", asked >= 60, String.valueOf(asked));

        // JBF-m5: which sentences may change what fingers do. A question or a complaint never does.
        for (String t : new String[]{"switch to present", "lock turning", "four fingers sideways do undo", "im presenting", "Can you lock zooming?",
                "every finger paints", "kids are painting", "kids mode", "stop the page from turning", "swithc to kids mode"})
            check("finger order: " + t, com.fadcam.ui.faditor.ai.joybot.FingerTalk.mayBe(t), "not offered to JoyBrush");
        for (String t : new String[]{"how do i lock turning", "the page is turning on its own", "zooming doesn't work", "my pen stopped working again",
                "why is turning locked", "is present mode on?", "the page keeps turning", "what does kids mode do"})
            check("no finger order: " + t, !com.fadcam.ui.faditor.ai.joybot.FingerTalk.mayBe(t), "it would change the settings");

        // The 14 Editor settings by words: what each sentence asks for. A question never changes one.
        for (String[] c : new String[][]{
                {"drawers more see through", "SEE_THROUGH +10"}, {"make the drawers less see-through", "SEE_THROUGH -10"},
                {"drawer transparency 60", "SEE_THROUGH 60"}, {"drawers beside the picture", "WIDE beside"},
                {"set wide screen drawers to drop down", "WIDE drop"}, {"put the second drawer on the other side", "SECOND_SIDE on"},
                {"turn off the second drawer", "SECOND_SIDE off"}, {"left handed drawers", "LEFT on"}, {"i am right handed", "LEFT off"},
                {"use the tall column", "COLUMN on"}, {"turn the safe zone off", "SAFE_ZONE off"}, {"show the safe area", "SAFE_ZONE on"},
                {"stop asking to transcribe", "TRANSCRIBE off"}, {"Editor settings: turn the safe zone on", "SAFE_ZONE on"}, {"ask me to transcribe new videos", "TRANSCRIBE on"},
                {"after a length change always move the layers", "LAYERS_AFTER MOVE"},
                {"keep the objects when i delete a clip", "ORPHANS reanchor"}, {"ask me about objects on a deleted clip", "ORPHANS ask"},
                {"turn off overlap at transitions", "OVERLAP off"}, {"open the waveform visualizer", "WAVEFORM open"},
                {"set sound delay to 120", "SOUND_DELAY 120"}, {"open av sync", "SOUND_DELAY open"},
                {"turn preview in step off", "IN_STEP off"}, {"preview in step on", "IN_STEP on"}, {"make preview in step automatic", "IN_STEP auto"}, {"what is preview in step", null},
                {"make this project self contained", "SELF_CONTAINED open"},
                {"how do i turn off the safe zone", null}, {"what is the safe zone", null}, {"the drawers are broken", null},
                {"make the text more see through", null}, {"add a safe zone sticker", null}, {"transcribe this clip", null}}) {
            com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk.Ask a = com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk.read(c[0]);
            String got = a == null ? null : a.setting + " " + a.value;
            check("setting order: " + c[0], java.util.Objects.equals(got, c[1]), "want " + c[1] + ", got " + got);
        }

        // The screens' own words: a button's text nobody shows any more is as wrong as one that was renamed ("Audio" in the
        // Add sheet became "Music or sound", its old text stayed in the file, and the answer still said Audio, 12-23).
        Set<String> shown = new HashSet<>();
        for (String root : new String[]{"app/src/main", "joybrush-android/src/main", "studiokit/src/main"}) {
            if (!Files.isDirectory(Paths.get(root))) continue;
            try (java.util.stream.Stream<Path> all = Files.walk(Paths.get(root))) {
                for (Path p : (Iterable<Path>) all::iterator) {
                    String n = p.toString().replace('\\', '/');
                    if (n.contains("/res/values-") || !n.matches(".*\\.(java|kt|xml|json)")) continue;
                    java.util.regex.Matcher m = USED.matcher(read(n));
                    while (m.find()) shown.add(m.group(1));
                }
            }
        }
        java.util.regex.Pattern named = java.util.regex.Pattern.compile("name=\"(\\w+)\"");

        Map<String, String> files = new HashMap<>();
        Set<String> labelled = new HashSet<>();
        for (String line : lines("help_labels.txt")) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] c = line.split("\t");
            HelpBook.Topic t = topics.get(c[0]);
            check("topic " + c[0], t != null, "gone from HelpBook");
            if (t == null) continue;
            labelled.add(c[0]);
            check(c[0] + " names " + c[1], plain(t.answer).contains(plain(c[1])),
                    "the answer no longer says it: update help_labels.txt");
            String src = files.get(c[2]);
            if (src == null) {
                Path p = Paths.get(c[2]);
                src = Files.exists(p) ? new String(Files.readAllBytes(p), StandardCharsets.UTF_8) : "";
                files.put(c[2], src);
            }
            java.util.regex.Matcher nm = named.matcher(c[3]);
            if (c[2].contains("/res/values/") && nm.find() && !nm.group(1).startsWith("avatar_starter_")) {   // looked up by name
                check(c[0] + ": '" + c[1] + "' is on a screen", shown.contains(nm.group(1)), "nothing shows " + nm.group(1) + " any more");
            }
            check(c[0] + " says '" + c[1] + "'", written(src, c[3]), "renamed or moved: " + c[3] + " is not in " + c[2]
                    + ". Fix the answer in HelpBook, then the row");
        }
        // Answers with no button to check are few, and each is known here.
        Set<String> none = new HashSet<>(java.util.Arrays.asList("ai", "app_cost", "hands_free", "joybot", "joybot_private",
                "joybrush_colour", "joybrush_hide_ui", "joybrush_turn_page", "joybrush_undo", "offline_use", "sound_layer",
                "speed", "joybot_clear_chat", "studio_push_tab", "studio_pile", "studio_stitch"));
        for (String id : answered) {
            check(id + " has its buttons checked", labelled.contains(id) || none.contains(id), "add rows to help_labels.txt");
        }

        // Wrong once, never again.
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            check(t.id + ": no “more” button", !t.answer.contains("tap “more”"), "the Studio's tools are a swipe up on the strip");
        }

        // "Do it for me" and "Show me how" name an idea and a button the app has (a wrong name shows no button, silently).
        String ideas = read("app/src/main/java/com/fadcam/ui/faditor/ai/joybot/IdeaEngine.java")
                + read("app/src/main/java/com/fadcam/ui/faditor/ai/joybot/PlayerIdeas.java");
        String tools = read("app/src/main/java/com/fadcam/ui/faditor/tools/FaditorToolRegistry.java");
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            if (t.doIt != null && !"slide".equals(t.doIt)) {
                check(t.id + " can do " + t.doIt, ideas.contains("(\"" + t.doIt + "\""), "no such idea");
            }
            if (t.tool != null) check(t.id + " points at " + t.tool, tools.contains("add(t, \"" + t.tool + "\""), "no such tool");
        }

        // A question is answered; it never sets off a change.
        for (String q : new String[]{"why is it paused", "how do I cut the silences", "what is a crossfade", "where is undo",
                "can I reverse a video",
                // hurried (12-23): a slip in "how" or "where" used to turn the question into an order, and the project changed
                "hwo do i cut the silences", "wheres the silence button", "whats a crossfade", "waht are captions",
                "show me how to cut the silences", "tell me how to add captions", "cut the silences how",
                "i dont know how to cut the pauses", "whre do i add captions"}) {
            check("only asks: " + q, HelpBook.asksOnly(q), "taken as an order");
        }
        for (String q : new String[]{"cut the silences", "make this vertical", "undo that", "add captions"}) {
            check("an order: " + q, !HelpBook.asksOnly(q), "taken as a question");
        }
        // Said without a question word: only what reads as an order is done at once; the rest is answered, with its button.
        for (String q : new String[]{"cut the silences", "captions", "cut teh silneces", "take out the ums", "add captions pls",
                "can you cut the pauses", "make it black and white", "black and white", "please transcribe it", "i want captions",
                "get rid of the silences", "find the ums"}) {
            check("does: " + q, HelpBook.orders(q), "only answered");
        }
        for (String q : new String[]{"stop asking to transcribe", "dont add captions", "captions wont show", "no captions",
                "my captions are the wrong colour", "the transcript is missing words", "captions too small", "never cut the pauses",
                "it paused by itself again"}) {
            check("does not do: " + q, !HelpBook.orders(q), "taken as an order");
        }
        System.out.println("HelpQuestionsTest: " + asked + " questions, " + labelled.size() + " answers' buttons; "
                + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
