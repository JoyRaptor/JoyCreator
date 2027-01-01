import com.fadcam.ui.faditor.export.ExportNotes;
import com.fadcam.ui.faditor.export.ExportNotes.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-8i: an export that leaves something out, or draws it more simply, says so on the finished
 * screen. The notes cross the process boundary (ExportService -> editor) as one String.
 */
public class ExportNotesTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    /** The OLD behaviour: the skip only logged, so what reached the screen was nothing at all. */
    static String oldCarry(String subject) {
        System.out.println("(log only) visualiser skipped: " + subject);
        return "";
    }

    static boolean addNull() {
        ExportNotes x = new ExportNotes();
        x.add(null, "x");
        return x.isEmpty();
    }

    public static void main(String[] a) {
        // CONTROL: the old path carried no note, so the finished screen had nothing to show.
        ExportNotes old = ExportNotes.fromString(oldCarry("Visualiser"));
        check("CONTROL: old behaviour (log only) leaves nothing to show", old.isEmpty() && old.plainLines().isEmpty());

        // New: the same skip adds a note and it reaches the other side.
        ExportNotes n = new ExportNotes();
        n.add(Kind.LEFT_OUT, "Visualiser");
        ExportNotes back = ExportNotes.fromString(n.write());
        check("new: a left-out note survives the String", back.subjects(Kind.LEFT_OUT).size() == 1
                && back.subjects(Kind.LEFT_OUT).get(0).equals("Visualiser"));
        check("new: it gives a line to show", back.plainLines().size() == 1
                && back.plainLines().get(0).startsWith("Left out of this film: Visualiser"));

        // Empty
        check("empty: writes the empty String", new ExportNotes().write().isEmpty());
        check("empty: reads back empty", ExportNotes.fromString("").isEmpty()
                && ExportNotes.fromString(null).isEmpty() && new ExportNotes().plainLines().isEmpty());

        // Duplicates count once; the same subject with the other kind is a different note
        ExportNotes d = new ExportNotes();
        d.add(Kind.LEFT_OUT, "Beat bars");
        d.add(Kind.LEFT_OUT, "Beat bars");
        d.add(Kind.SIMPLER, "Beat bars");
        check("duplicates: counted once, other kind kept", d.all().size() == 2);
        ExportNotes d2 = ExportNotes.fromString(d.write() + "\n" + d.write());
        check("duplicates: a doubled String still reads as two", d2.all().size() == 2);

        // Order is the order first added
        ExportNotes o = new ExportNotes();
        o.add(Kind.SIMPLER, "C"); o.add(Kind.LEFT_OUT, "A"); o.add(Kind.LEFT_OUT, "B"); o.add(Kind.LEFT_OUT, "A");
        check("order: first-added order is kept through the String",
                ExportNotes.fromString(o.write()).all().equals(o.all()));
        check("order: subjects of a kind in order", o.subjects(Kind.LEFT_OUT).toString().equals("[A, B]"));

        // Awkward names
        String[] names = {
            "a, b, c", "line one\nline two", "she said \"hi\"", "back\\slash", "ends with backslash\\",
            "\\n literally", "tab\there", "crlf\r\nhere", "\u30D3\u30B8\u30E5\u30A2\u30E9\u30A4\u30B6\u30FC",
            "\u0412\u0438\u0437\u0443\u0430\u043B\u0438\u0437\u0430\u0442\u043E\u0440", "emoji \uD83C\uDFB5 bars",
            "colon: in name", "L:S:L:", "", " leading and trailing ", "a\nL:fake note"
        };
        ExportNotes w = new ExportNotes();
        for (int i = 0; i < names.length; i++) w.add(i % 2 == 0 ? Kind.LEFT_OUT : Kind.SIMPLER, names[i]);
        ExportNotes wb = ExportNotes.fromString(w.write());
        check("awkward names: every note comes back equal and in order", wb.all().equals(w.all()));
        check("awkward names: same count", wb.all().size() == names.length);
        List<String> got = new ArrayList<>();
        for (ExportNotes.Note x : wb.all()) got.add(x.subject);
        boolean same = got.size() == names.length;
        for (int i = 0; same && i < names.length; i++) if (!got.get(i).equals(names[i])) same = false;
        check("awkward names: text is exact", same);

        // Damaged input never throws and keeps what is good
        List<ExportNotes.Note> junk = ExportNotes.read("garbage\nX:unknown kind\nL:good\n:\nS");
        check("damaged input: keeps the good line only", junk.size() == 1 && junk.get(0).subject.equals("good"));
        check("a null kind is ignored", addNull());

        // Lines to show
        ExportNotes l = new ExportNotes();
        l.add(Kind.LEFT_OUT, "Visualiser"); l.add(Kind.LEFT_OUT, "Captions"); l.add(Kind.SIMPLER, "Beat bars");
        List<String> lines = l.plainLines();
        check("lines: one for left out, one for simpler",
                lines.size() == 2 && lines.get(0).equals("Left out of this film: Visualiser, Captions")
                        && lines.get(1).equals("Drawn in a simpler way: Beat bars"));

        // clear on the process-wide set
        ExportNotes.current().add(Kind.LEFT_OUT, "x");
        ExportNotes.current().clear();
        check("clear: the process-wide set empties", ExportNotes.current().isEmpty());

        // STU-partolddoc: which parts of a film were made without something
        ExportNotes gone = new ExportNotes();
        gone.add(Kind.LEFT_OUT, "broken.gif");
        List<ExportNotes.Note> before = gone.all();
        check("kept: told before a part was begun, the same in every film", !gone.leftOutIn(0, 5000, before));
        gone.add(Kind.SIMPLER, "Beat bars");
        check("kept: drawn in a simpler way is not missing", !gone.leftOutIn(0, 5000, before));
        gone.leftOut("Talw.md", 6000, 9000);
        gone.leftOut("Talw.md", 6000, 9000);
        check("kept: the part before it", !gone.leftOutIn(0, 5000, before));
        check("not kept: the part that should show it", gone.leftOutIn(5000, 10000, before));
        check("kept: the part after it", !gone.leftOutIn(9500, 15000, before));
        for (long ms = 20000; ms < 20400; ms += 33) gone.leftOut("Captions", ms, ms);
        check("not kept: the part with the moments it was missing in", gone.leftOutIn(20300, 25000, before) && !gone.leftOutIn(21000, 25000, before));
        gone.leftOut("Endless.md", 30000, Long.MAX_VALUE);
        check("not kept: to the end is every part after it", gone.leftOutIn(900000, 905000, before) && !gone.leftOutIn(25000, 29000, before));
        check("once in the list", gone.subjects(Kind.LEFT_OUT).size() == 4);
        gone.add(Kind.LEFT_OUT, "Still");
        check("not kept: nobody can say where", gone.leftOutIn(0, 5000, before));
        gone.clear();
        check("clear: the places too", !gone.leftOutIn(0, Long.MAX_VALUE, before));

        // Thread safety: many threads add overlapping notes
        final ExportNotes t = new ExportNotes();
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> {
                for (int k = 0; k < 500; k++) t.add(Kind.LEFT_OUT, "n" + (k % 50));
            });
            ts[i].start();
        }
        for (Thread th : ts) { try { th.join(); } catch (InterruptedException e) { } }
        check("threads: 8 x 500 adds of 50 names count 50", t.all().size() == 50);

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
