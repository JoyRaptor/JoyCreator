import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.HelpPick;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;

import java.util.Arrays;
import java.util.List;

/**
 * BOT2-b: Joybot's instructions carry only the help that fits the question, not the whole HelpBook.
 * Run by run-helppick.sh. {@code -Dhelp.old=true} measures the old behaviour (the whole book in every
 * request): the size and "not the whole book" checks must then FAIL (positive control).
 */
public final class HelpPickTest {
    private static int pass, fail;
    private static final boolean OLD = Boolean.getBoolean("help.old");

    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "  [" + detail + "]"); }
    }

    /** The system message as the chat writes it (persona, the whole book, the tools), then as sent. */
    private static String sent(String question, IdeaEngine.Room room, List<String> previous) {
        String sys = "You are Joybot.\n" + HelpBook.forModel() + "\nTOOLS: ...\n";
        return OLD ? sys : HelpPick.swap(sys, HelpPick.choose(question, room, previous));
    }

    /** The help part of a sent system message. */
    private static String helpPart(String sys) {
        int from = sys.indexOf("HOW THE APP IS LAID OUT");
        int to = sys.indexOf("\nTOOLS: ...");
        return from < 0 || to < 0 ? "" : sys.substring(from, to);
    }

    public static void main(String[] argv) {
        int whole = HelpBook.forModel().length();
        System.out.println("Whole help book (old help part, every request): " + whole + " chars"
                + (OLD ? "   [MEASURING THE OLD BEHAVIOUR]" : ""));
        System.out.println();

        String[][] samples = {
                {"how do I turn on symmetry", "JOYBRUSH", "joybrush_symmetry"},
                {"how do I send my drawing to studio", "JOYBRUSH", "send_to_studio"},
                {"why is my pip silent", "STUDIO", "studio_pip_sound"},
                {"How do I add captions?", "STUDIO", "captions"},
                {"how do I export a gif", "JOYBRUSH", "joybrush_export"},
                {"where are my recordings", "LOBBY", "library"},
                {"how do I use green screen", "STUDIO", "chroma"},
        };
        System.out.printf("%-38s %-9s %8s %8s  %s%n", "question", "room", "before", "after", "topics sent");
        for (String[] s : samples) {
            IdeaEngine.Room room = IdeaEngine.Room.valueOf(s[1]);
            String help = helpPart(sent(s[0], room, null));
            HelpBook.Topic want = topic(s[2]);
            System.out.printf("%-38s %-9s %8d %8d  %s%n", s[0], s[1], whole, help.length(),
                    OLD ? "(all)" : HelpPick.choose(s[0], room, null));
            check("'" + s[0] + "' carries " + s[2] + "'s answer", want != null && help.contains(want.answer), "");
            check("'" + s[0] + "' help part is under a fifth of the book", help.length() < whole / 5,
                    help.length() + " of " + whole);
        }
        System.out.println();

        // Nothing else is lost: every other topic is named in the index, so help_topic can fetch it.
        String sym = helpPart(sent("how do I turn on symmetry", IdeaEngine.Room.JOYBRUSH, null));
        int at = sym.indexOf("OTHER HELP TOPICS");
        String indexLine = at < 0 ? "" : sym.substring(sym.indexOf("): ", at) + 3).trim();
        java.util.Set<String> index = new java.util.HashSet<>(Arrays.asList(indexLine.split(", ")));
        int missing = 0;
        String firstMissing = "";
        for (HelpBook.Topic t : HelpBook.TOPICS) {
            if (!HelpBook.shown(t)) continue;
            if (!sym.contains(t.answer) && !index.contains(t.id)) {
                missing++;
                if (firstMissing.isEmpty()) firstMissing = t.id;
            }
        }
        check("every topic is either sent or named in the index", missing == 0, missing + " missing, e.g. " + firstMissing);
        check("the index points at help_topic", sym.contains("help_topic"), "");
        check("the whole book is not sent", !sym.contains(HelpBook.forModel()), "");

        if (!OLD) {
            // A follow-up keeps the previous message's topics.
            List<String> carried = HelpPick.carry("why is my pip silent", null);
            check("a bare 'yes' after the pip question still carries its topic",
                    HelpPick.choose("yes", IdeaEngine.Room.STUDIO, carried).contains("studio_pip_sound"), "");
            check("'how?' keeps carrying it", HelpPick.carry("how?", carried).equals(carried), "");
            check("a new question carries its own topics next",
                    HelpPick.carry("how do I add captions", carried).contains("captions")
                            && !HelpPick.carry("how do I add captions", carried).contains("studio_pip_sound"), "");

            // Nothing matched: the room's own topics.
            List<String> jb = HelpPick.choose("quantum flux capacitor", IdeaEngine.Room.JOYBRUSH, null);
            boolean allJb = !jb.isEmpty();
            for (String id : jb) allJb &= "joybrush".equals(topic(id).route);
            check("no match in JoyBrush sends JoyBrush's own topics", allJb, String.valueOf(jb));
            List<String> lobby = HelpPick.choose("quantum flux capacitor", IdeaEngine.Room.LOBBY, null);
            boolean allLobby = !lobby.isEmpty();
            for (String id : lobby) allLobby &= topic(id).route == null;
            check("no match in the lobby sends the lobby's own topics", allLobby, String.valueOf(lobby));

            // The best topic is the one the phone's own matcher (HelpBook.find) answers with.
            for (String q : Arrays.asList("how do i cut the ums", "how do I make a title card", "how do I paint",
                    "where are my recordings", "how do I turn on symmetry", "why is my pip silent")) {
                HelpBook.Topic f = HelpBook.find(q);
                List<String> m = HelpPick.matches(q);
                check("'" + q + "' leads with find()'s topic", f != null && !m.isEmpty() && m.get(0).equals(f.id),
                        m + " vs " + (f == null ? null : f.id));
            }

            // help_topic's reader.
            String r = HelpPick.read("joybrush_export");
            check("read by id", r != null && r.startsWith("joybrush_export: "), String.valueOf(r));
            r = HelpPick.read("how do I turn on symmetry");
            check("read by words", r != null && r.startsWith("joybrush_symmetry: "), String.valueOf(r));
            check("read of nothing is null", HelpPick.read("zzqqxx") == null, "");

            // Instructions without the book are left alone.
            check("a prompt without the book is untouched", HelpPick.swap("plain", Arrays.asList("captions")).equals("plain"), "");
        }

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    private static HelpBook.Topic topic(String id) {
        for (HelpBook.Topic t : HelpBook.TOPICS) if (t.id.equals(id)) return t;
        return null;
    }
}
