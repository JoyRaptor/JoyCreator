import com.fadcam.ui.library.Find;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Finding a thing the way people look for it: half a word, a slip, a day, a kind, words said in it, Hebrew and Arabic. */
public class FindTest {
    static int n = 0, bad = 0;

    static void check(String what, boolean ok) {
        n++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) bad++;
    }

    static final TimeZone ZONE = TimeZone.getTimeZone("America/New_York");

    /** Local time in New York. */
    static long at(int y, int m, int d, int h) {
        Calendar c = new GregorianCalendar(ZONE, Locale.US);
        c.clear();
        c.set(y, m - 1, d, h, 0, 0);
        return c.getTimeInMillis();
    }

    static final long NOW = at(2026, 12, 24, 10);   // a Thursday

    static LibraryItem item(String name, LibraryKind k, long when) {
        return new LibraryItem(k + ":" + name, k, name, when, 10, false);
    }

    static Map<LibraryKind, List<String>> kinds() {
        Map<LibraryKind, List<String>> m = new EnumMap<>(LibraryKind.class);
        m.put(LibraryKind.DRAWINGS, Arrays.asList("drawings", "drawing", "sketch", "painting"));
        m.put(LibraryKind.RECORDINGS, Arrays.asList("recordings", "recording", "video"));
        m.put(LibraryKind.PROJECTS, Arrays.asList("projects", "project", "video", "movie"));
        m.put(LibraryKind.AUDIO, Arrays.asList("audio", "sound", "music"));
        m.put(LibraryKind.SUPPLIES, Arrays.asList("supplies", "look"));
        return m;
    }

    static List<LibraryItem> things() {
        List<LibraryItem> all = new ArrayList<>();
        LibraryItem p = item("Beach house tour", LibraryKind.PROJECTS, at(2026, 12, 17, 15));
        p.written = new Find.Words("Grand opening Saturday");
        p.spoken = new Find.Words("Welcome back everybody. Today we carried the old piano up the stairs, all of it.");
        p.tags = Arrays.asList("holiday", "kids");
        p.searchAlias = "Untitled";
        all.add(p);
        all.add(item("Dragon", LibraryKind.DRAWINGS, at(2026, 12, 24, 9)));
        all.add(item("Old tree", LibraryKind.DRAWINGS, at(2026, 10, 13, 9)));
        LibraryItem r = item("Screen take", LibraryKind.RECORDINGS, at(2026, 12, 23, 9));
        r.fileName = "JoyCreator_20261223_0900.mp4";
        all.add(r);
        all.add(item("הבית הלבן", LibraryKind.DRAWINGS, at(2026, 11, 2, 9)));
        all.add(item("أغنية المدينة", LibraryKind.AUDIO, at(2026, 11, 3, 9)));
        all.add(item("Soundtrack", LibraryKind.AUDIO, at(2025, 5, 3, 9)));
        LibraryItem look = item("Outrun", LibraryKind.SUPPLIES, at(2026, 12, 24, 8));
        look.builtIn = true;
        all.add(look);
        return all;
    }

    static LibraryFilter ask(String q) {
        LibraryFilter f = new LibraryFilter();
        f.setKindWords(kinds());
        f.setQuery(q, Find.read(q, NOW, ZONE, Locale.US, null));
        return f;
    }

    static String find(String q) {
        StringBuilder b = new StringBuilder();
        for (LibraryItem it : ask(q).apply(things())) b.append(b.length() > 0 ? ", " : "").append(it.name);
        return b.toString();
    }

    static void finds(String q, String want) {
        String got = find(q);
        check("\"" + q + "\" finds " + (want.isEmpty() ? "nothing" : want) + (got.equals(want) ? "" : "   GOT " + got), got.equals(want));
    }

    static String why(String q, String name) {
        List<LibraryItem> all = things();
        LibraryFilter f = ask(q);
        f.look(all);
        for (LibraryItem it : all) {
            if (!it.name.equals(name)) continue;
            LibraryFilter.Why w = f.why(it);
            return w == null ? "" : w.where + " " + w.words;
        }
        return "?";
    }

    static void says(String q, String name, String want) {
        String got = why(q, name);
        check("\"" + q + "\" says of " + name + ": " + (want.isEmpty() ? "nothing more" : want) + (got.equals(want) ? "" : "   GOT " + got), got.equals(want));
    }

    static void span(String q, long from, long to) {
        Find.Query a = Find.read(q, NOW, ZONE, Locale.US, null);
        boolean ok = a.parts.size() == 1 && a.parts.get(0).from == from && a.parts.get(0).to == to;
        check("\"" + q + "\" is that day or days" + (ok ? "" : "   GOT " + a.parts.size() + " parts"
                + (a.parts.isEmpty() ? "" : " " + new java.util.Date(a.parts.get(0).from) + " to " + new java.util.Date(a.parts.get(0).to))), ok);
    }

    public static void main(String[] x) {
        // half a word, words in any order, a mark between them
        finds("bea", "Beach house tour");
        finds("tour beach", "Beach house tour");
        finds("beach-house", "Beach house tour");
        finds("the beach house", "Beach house tour");
        // a slip of the finger, only when nothing is spelled so
        finds("baech", "Beach house tour");
        finds("dargon", "Dragon");
        finds("drgon", "Dragon");
        finds("dragonn", "Dragon");
        finds("cat", "");
        // a kind
        finds("drawings", "Dragon, הבית הלבן, Old tree");
        finds("drawing", "Dragon, הבית הלבן, Old tree");
        finds("sketches of dragon", "");
        finds("sketch dragon", "Dragon");
        finds("video", "Screen take, Beach house tour");
        finds("drawigns", "Dragon, הבית הלבן, Old tree");
        finds("drawi", "Dragon, הבית הלבן, Old tree");
        finds("sound", "أغنية المدينة, Soundtrack");
        finds("soun", "Soundtrack");                       // half a kind's word never floods a name that fits
        // when
        finds("today", "Dragon, Beach house tour");        // spoken in one, changed on the other; never the app's own look
        finds("yesterday", "Screen take");
        finds("last week", "Beach house tour");
        finds("last we", "Beach house tour");              // still typing
        finds("drawings last month", "הבית הלבן");
        finds("drawings from last month", "הבית הלבן");
        finds("october", "Old tree");
        finds("oct 13", "Old tree");
        finds("13 oct", "Old tree");
        finds("2025", "Soundtrack");
        finds("2026-12-23", "Screen take");
        finds("7 days ago", "Beach house tour");
        // words said in it, on it, its file, its other name, its tag
        finds("piano", "Beach house tour");
        finds("grand opening", "Beach house tour");
        finds("20261223", "Screen take");
        finds("kids", "Beach house tour");
        finds("untitled", "Beach house tour");
        finds("rybody", "");                               // half a spoken word counts from its start only
        // Hebrew and Arabic: half a word, vowel points, the sign on the alef, marks that only set the direction
        finds("בית", "הבית הלבן");
        finds("הַבַּיִת", "הבית הלבן");
        finds("\u200Fהבית", "הבית הלבן");
        finds("הלבן בית", "הבית הלבן");
        finds("اغنيه", "أغنية المدينة");
        finds("مدينة", "أغنية المدينة");
        finds("٢٠٢٥", "Soundtrack");
        // why
        says("piano", "Beach house tour", "SPOKEN …the old piano up the stairs,…");
        says("grand", "Beach house tour", "WRITTEN Grand opening Saturday");
        says("kids", "Beach house tour", "TAG kids");
        says("untitled", "Beach house tour", "OTHER_NAME Untitled");
        says("20261223", "Screen take", "FILE JoyCreator_20261223_0900.mp4");
        says("last week", "Beach house tour", "DAY ");
        says("last week piano", "Beach house tour", "SPOKEN …the old piano up the stairs,…");
        says("beach", "Beach house tour", "");
        says("drawings", "Dragon", "");
        says("dargon", "Dragon", "");
        // the days themselves, against a Thursday in winter and across the clock change
        span("today", at(2026, 12, 24, 0), at(2026, 12, 25, 0));
        span("last week", at(2026, 12, 13, 0), at(2026, 12, 20, 0));
        span("this week", at(2026, 12, 20, 0), at(2026, 12, 27, 0));
        span("last month", at(2026, 11, 1, 0), at(2026, 12, 1, 0));
        span("november", at(2026, 11, 1, 0), at(2026, 12, 1, 0));
        span("last year", at(2025, 1, 1, 0), at(2026, 1, 1, 0));
        span("december 30", at(2025, 12, 30, 0), at(2025, 12, 31, 0));   // not yet this year: the last one
        span("december", at(2026, 12, 1, 0), at(2027, 1, 1, 0));
        span("last december", at(2025, 12, 1, 0), at(2026, 1, 1, 0));
        span("march 2025", at(2025, 3, 1, 0), at(2025, 4, 1, 0));
        span("monday", at(2026, 12, 21, 0), at(2026, 12, 22, 0));
        span("thursday", at(2026, 12, 24, 0), at(2026, 12, 25, 0));
        span("last thursday", at(2026, 12, 17, 0), at(2026, 12, 18, 0));
        span("a week ago", at(2026, 12, 13, 0), at(2026, 12, 20, 0));
        span("2 months ago", at(2026, 10, 1, 0), at(2026, 11, 1, 0));
        // the phone's own language, and English beside it
        String[] de = {"Heute", "Gestern", "Diese Woche", "Letzte Woche", "Diesen Monat", "Letzten Monat"};
        long monday = at(2026, 12, 14, 0);
        Find.Query q = Find.read("letzte woche", NOW, ZONE, Locale.GERMANY, de);
        check("German: letzte Woche starts on its Monday", q.parts.size() == 1 && q.parts.get(0).from == monday);
        q = Find.read("Oktober", NOW, ZONE, Locale.GERMANY, de);
        check("German: Oktober", q.parts.size() == 1 && q.parts.get(0).from == at(2026, 10, 1, 0));
        q = Find.read("last week", NOW, ZONE, Locale.GERMANY, de);
        check("English is understood there too", q.parts.size() == 1 && q.parts.get(0).from == monday);
        // the counts on the chips are made with the same eyes as the list
        LibraryFilter f = ask("dargon");
        List<LibraryItem> all = things();
        check("a slip counts on its chip", f.counts(all).get(LibraryKind.DRAWINGS) == 1 && f.allCount(all) == 1);
        // a card found by what was said is another card to the list, so it is painted again
        LibraryItem p = things().get(0);
        check("a card with a reason is painted again", !p.sameShown(p.withWhy("x")) && p.withWhy("x").spoken == p.spoken);
        System.out.println(n + " checks, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
