import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoardSend;
import com.fadcam.joyfolder.StoryBoards;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

/** FLD-d G2: what a Story Board sends to Studio (files in story order, notes as marks) and the board's search. */
public class StoryBoardSendTests {
    static int pass, fail;

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("send").toFile();
        dir.deleteOnExit();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(dir));
        StoryBoard b = StoryBoards.create(jf, "Park", 1L);

        StoryBoard.Card intro = b.addNote("Start on the gate\nthen pan", 0);
        StoryBoard.Card gate = b.pin("Recordings/gate.mp4", "f1");
        StoryBoard.Card dog = b.pin("Pictures/dog.jpg", "f2");
        b.setNote(dog.id, "Hold for 2 s");
        StoryBoard.Card gone = b.pin("Recordings/lost.mp4", "f3");
        gone.missing = true;
        b.pinSnapshot("snap-7");
        b.addNote("   ", 0);
        StoryBoard.Card music = b.addNote("Music comes in here", 0);
        StoryBoard.Card race = b.pin("Recordings/race.mp4", "f4");
        b.addNote("The end", 0);

        StoryBoardSend.Plan p = StoryBoardSend.plan(b);
        eq(Arrays.asList("Recordings/gate.mp4", "Pictures/dog.jpg", "Recordings/race.mp4"), p.files, "files go in story order");
        eq(2, p.leftOut, "a missing file and a Detect snapshot are counted as left out");
        eq(4, p.marks.size(), "three notes with words and one card note become marks; the empty note does not");
        eq(0, p.marks.get(0).beforeFile, "a note before the first file marks its start");
        eq("Start on the gate", p.marks.get(0).text, "a mark keeps the note's first line");
        eq(1, p.marks.get(1).beforeFile, "a card's own note marks the start of that card's piece");
        eq("Hold for 2 s", p.marks.get(1).text, "the card note's words");
        eq(2, p.marks.get(2).beforeFile, "a note marks the start of the next file, missing ones skipped");
        eq(3, p.marks.get(3).beforeFile, "a note at the end marks the end");

        // the board is never changed by sending
        eq(9, b.cards().size(), "sending changes nothing on the board");

        // encode / decode for Studio's start extra
        StoryBoardSend.Mark back = StoryBoardSend.Mark.decode(p.marks.get(1).encode());
        check(back != null && back.beforeFile == 1 && back.text.equals("Hold for 2 s"), "a mark survives the trip to Studio");
        check(StoryBoardSend.Mark.decode("x\tgo") == null && StoryBoardSend.Mark.decode("3\t  ") == null
                && StoryBoardSend.Mark.decode("-1\tno") == null && StoryBoardSend.Mark.decode(null) == null, "bad marks are refused");

        StringBuilder longNote = new StringBuilder();
        for (int i = 0; i < 200; i++) longNote.append('w');
        b.setNote(race.id, longNote.toString());
        String cut = StoryBoardSend.plan(b).marks.get(3).text;
        check(cut.length() == StoryBoardSend.MARK_WORDS && cut.endsWith("…"), "a long note is cut for the mark's name");

        // search
        b.tag(gate.id, "opening");
        check(StoryBoardSend.matches(gate, "Camera gate", "GATE"), "search finds the shown name, case ignored");
        check(StoryBoardSend.matches(gate, "Camera gate", "#opening"), "search finds a tag with #");
        check(StoryBoardSend.matches(gate, "Camera gate", "open camera"), "every word must be somewhere");
        check(!StoryBoardSend.matches(gate, "Camera gate", "open dog"), "a word found nowhere fails the search");
        check(StoryBoardSend.matches(music, null, "music"), "search finds a note card's words");
        check(StoryBoardSend.matches(dog, "dog", "  "), "an empty search shows everything");
        check(StoryBoardSend.hasTag(gate, "OPENING") && !StoryBoardSend.hasTag(dog, "opening")
                && StoryBoardSend.hasTag(dog, null), "tag filter, any case; no tag shows all");
        check(intro.note.startsWith("Start"), "notes are kept whole on the board");

        // Detect's moments (second pass): a snapshot sends its recording with a mark at the moment
        StoryBoard d = StoryBoards.create(jf, "Detect", 2L);
        d.detect = true;
        StoryBoard.Card s1 = d.pinSnapshot("a");
        d.pinSnapshot("b");
        d.pinSnapshot("gone");
        StoryBoard.Card cat = d.pin("Pictures/cat.jpg", "f9");
        d.pinSnapshot("c");
        d.setNote(s1.id, "Dad waves");
        StoryBoardSend.Moments m = uid -> {
            switch (uid) {
                case "a": return new StoryBoardSend.Moment("content://rec/1", 4200L, "PERSON");
                case "b": return new StoryBoardSend.Moment("content://rec/1", 9000L, "pet");
                case "c": return new StoryBoardSend.Moment("content://rec/1", 1000L, null);
                default: return null;
            }
        };
        StoryBoardSend.Plan dp = StoryBoardSend.plan(d, m);
        eq(3, dp.pieces.size(), "two snapshots of one recording in a row share a piece; a file between splits them");
        eq("content://rec/1", dp.pieces.get(0).uri, "a snapshot's piece is its recording");
        eq(Arrays.asList("Pictures/cat.jpg"), dp.files, "files lists only the folder's own files");
        eq(1, dp.leftOut, "a snapshot Detect no longer has is left out");
        eq(2, dp.marks.size(), "one mark per moment that has a name");
        eq("Dad waves", dp.marks.get(0).text, "a snapshot card's note names its mark");
        eq(4200L, dp.marks.get(0).atMs, "the mark sits at the moment");
        eq("Pet", dp.marks.get(1).text, "else Detect's label names it");
        eq(0, dp.marks.get(1).beforeFile, "the second moment is in the same piece");
        eq(9000L, dp.marks.get(1).atMs, "at its own time");
        eq("4 1", StoryBoardSend.plan(d).leftOut + " " + StoryBoardSend.plan(d).pieces.size(),
                "with no lookup, snapshots are left out and the file still goes");
        check(cat.rel.equals("Pictures/cat.jpg"), "the file card is kept");
        StoryBoardSend.Mark mb = StoryBoardSend.Mark.decode(dp.marks.get(0).encode());
        check(mb != null && mb.atMs == 4200L && mb.beforeFile == 0 && mb.text.equals("Dad waves"), "a moment's time survives the trip");
        StoryBoardSend.Mark old = StoryBoardSend.Mark.decode("2\tOld form");
        check(old != null && old.beforeFile == 2 && old.atMs == 0L && old.text.equals("Old form"), "the older two-part form still reads");
        eq("Person", StoryBoardSend.label("PERSON"), "Detect's label reads as a word");
        check(StoryBoardSend.label("  ") == null && StoryBoardSend.label(null) == null, "no label, no name");

        // Detect's board: one per folder, found again, kept through save and copy
        java.util.List<StoryBoard> all = new java.util.ArrayList<>();
        all.add(b);
        StoryBoard made = StoryBoards.detectBoard(jf, all, "Detect", 5L);
        check(made.detect && all.contains(made), "Detect's board is made when there is none");
        check(StoryBoards.detectBoard(jf, all, "Detect", 6L) == made, "and found again after");
        StoryBoard reread = StoryBoard.parse(made.toBytes());
        check(reread != null && reread.detect && made.copy().detect, "the Detect mark survives save and copy");
        check(!StoryBoard.parse(b.toBytes()).detect, "other boards are not Detect's");

        System.out.println("StoryBoardSendTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static void eq(Object want, Object got, String what) {
        check(want.equals(got), what + (want.equals(got) ? "" : " (want " + want + ", got " + got + ")"));
    }

    static void check(boolean ok, String what) {
        if (ok) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }
}
