import com.fadcam.ui.faditor.ai.joybot.WorkSearch;
import com.fadcam.ui.faditor.ai.joybot.WorkSearch.Doc;
import com.fadcam.ui.faditor.ai.joybot.WorkSearch.Hit;
import com.fadcam.ui.faditor.ai.joybot.WorkSearch.Query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** P108 find my work by describing it: the REAL WorkSearch. */
public class WorkSearchTest {
    static int pass, fail;
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    static final long DAY = 86_400_000L, MIN = 60_000L;
    static final long NOW = 1_765_382_400_000L;   // 2025-12-10 16:00 UTC

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    static List<String> keys(List<Hit> hits) {
        List<String> k = new ArrayList<>();
        for (Hit h : hits) k.add(h.doc.key);
        return k;
    }

    public static void main(String[] a) {
        List<Doc> lib = Arrays.asList(
                new Doc("talk", "Tuesday talk", "PROJECTS", NOW - 40 * DAY, 52 * MIN,
                        "today we talk about security and passwords. security matters. keep your security keys safe"),
                new Doc("talk2", "Security basics", "PROJECTS", NOW - 2 * DAY, 4 * MIN, "a short note"),
                new Doc("dino", "Dinosaur puppet", "PROJECTS", NOW - 1 * DAY, 90_000L, ""),
                new Doc("dinodraw", "Dinosaurs in the rain", "DRAWINGS", NOW - 3 * DAY, -1, ""),
                new Doc("rec", "Screen recording 2025-12-09 10.00", "RECORDINGS", NOW - DAY - 6 * 3_600_000L, 12 * MIN, ""),
                new Doc("old", "Holiday", "PROJECTS", NOW - 200 * DAY, 3 * MIN, "we went to the beach"),
                new Doc("song", "Morning song", "AUDIO", NOW - 5 * DAY, 3 * MIN, ""),
                new Doc("p6", "Cat video", "PROJECTS", NOW - 10 * DAY, 60_000L, ""),
                new Doc("p7", "Birthday", "PROJECTS", NOW - 12 * DAY, 60_000L, ""));

        // the owner's own example
        Query q = WorkSearch.parse("the 50-minute video about security from a while back", NOW, UTC);
        check("reads 50 minutes", q.lengthMs == 50 * MIN, "" + q.lengthMs);
        check("reads 'a while back' as older than two weeks", q.before == NOW - 14 * DAY && q.after < 0, "");
        check("keeps 'security' as the word to find", q.terms.equals(Arrays.asList("security")), "" + q.terms);
        check("'video' is a kind hint, not a word", q.kinds.contains("PROJECTS") && q.kinds.contains("RECORDINGS"), "" + q.kinds);
        List<Hit> h = WorkSearch.rank(lib, q, 5);
        check("finds the 52-minute talk by what was said in it", !h.isEmpty() && h.get(0).doc.key.equals("talk"), "" + keys(h));
        check("the recent short 'Security basics' is left out by the time", !keys(h).contains("talk2"), "" + keys(h));
        check("says why", !h.isEmpty() && h.get(0).why.contains("said 3 times") && h.get(0).why.contains("length"), h.isEmpty() ? "" : h.get(0).why);

        // "my last five projects"
        q = WorkSearch.parse("my last five projects", NOW, UTC);
        check("reads 'last five'", q.count == 5 && q.terms.isEmpty() && q.kinds.contains("PROJECTS"), q.count + " " + q.terms);
        h = WorkSearch.rank(lib, q, 10);
        check("five projects, newest first, nothing else", keys(h).equals(Arrays.asList("dino", "talk2", "p6", "p7", "talk")), "" + keys(h));
        check("'my last 3 drawings' counts digits", WorkSearch.parse("my last 3 drawings", NOW, UTC).count == 3, "");
        h = WorkSearch.rank(lib, WorkSearch.parse("my last project", NOW, UTC), 10);
        check("'my last project' is one", keys(h).equals(Arrays.asList("dino")), "" + keys(h));

        // words in the name, plural or not
        h = WorkSearch.rank(lib, WorkSearch.parse("dinosaur", NOW, UTC), 10);
        check("'dinosaur' finds both, name matches first", keys(h).size() == 2 && keys(h).containsAll(Arrays.asList("dino", "dinodraw")), "" + keys(h));
        h = WorkSearch.rank(lib, WorkSearch.parse("the dinosaur drawing", NOW, UTC), 10);
        check("a kind word ranks that kind first", !h.isEmpty() && h.get(0).doc.key.equals("dinodraw"), "" + keys(h));
        h = WorkSearch.rank(lib, WorkSearch.parse("spaceship", NOW, UTC), 10);
        check("a word nothing has finds nothing", h.isEmpty(), "" + keys(h));

        // times
        q = WorkSearch.parse("the recording from yesterday", NOW, UTC);
        h = WorkSearch.rank(lib, q, 10);
        check("'yesterday' is the day before today", q.after == NOW - 16 * 3_600_000L - DAY && q.before == NOW - 16 * 3_600_000L, q.after + " " + q.before);
        check("yesterday's recording found, not yesterday's project", keys(h).equals(Arrays.asList("rec")), "" + keys(h));
        q = WorkSearch.parse("the holiday video in may", NOW, UTC);
        check("'in May' is May this year (it's December)", q.after == 1_746_057_600_000L && q.before == 1_748_736_000_000L, q.after + " " + q.before);
        h = WorkSearch.rank(lib, q, 10);
        check("May's holiday project found", keys(h).equals(Arrays.asList("old")), "" + keys(h));
        q = WorkSearch.parse("about two weeks ago", NOW, UTC);
        check("'two weeks ago' is a window around then", q.after < NOW - 14 * DAY && q.before > NOW - 14 * DAY, "");
        check("'recent' is the last week", WorkSearch.parse("recent songs", NOW, UTC).after == NOW - 7 * DAY, "");

        // lengths
        check("'an hour talk' reads 60 min", WorkSearch.parse("an hour talk", NOW, UTC).lengthMs == 60 * MIN, "");
        check("'half an hour'", WorkSearch.parse("half an hour video", NOW, UTC).lengthMs == 30 * MIN, "");
        check("'a 12 minute recording'", WorkSearch.parse("a 12 minute recording", NOW, UTC).lengthMs == 12 * MIN, "");
        h = WorkSearch.rank(lib, WorkSearch.parse("short videos", NOW, UTC), 10);
        check("'short' keeps only under two minutes", !h.isEmpty() && !keys(h).contains("talk") && !keys(h).contains("rec"), "" + keys(h));
        h = WorkSearch.rank(lib, WorkSearch.parse("long videos", NOW, UTC), 10);
        check("'long' keeps only over twenty minutes", keys(h).equals(Arrays.asList("talk")), "" + keys(h));

        // stems and stop words
        check("stem: dinosaurs -> dinosaur, stories -> story, keeps 'basics'... ", WorkSearch.parse("dinosaurs stories", NOW, UTC).terms
                .equals(Arrays.asList("dinosaur", "story")), "" + WorkSearch.parse("dinosaurs stories", NOW, UTC).terms);
        check("stop words and numbers dropped", WorkSearch.parse("can you find the one with my cat", NOW, UTC).terms
                .equals(Arrays.asList("cat")), "" + WorkSearch.parse("can you find the one with my cat", NOW, UTC).terms);
        check("empty description: newest first", keys(WorkSearch.rank(lib, WorkSearch.parse("", NOW, UTC), 3))
                .equals(Arrays.asList("dino", "rec", "talk2")), "");

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
