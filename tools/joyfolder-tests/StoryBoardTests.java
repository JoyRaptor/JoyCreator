import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.StoryBoard;
import com.fadcam.joyfolder.StoryBoards;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

/** FLD-d: Story Board data (cards, order, tags, notes) and its store in the Joy Creator folder. */
public class StoryBoardTests {
    static int pass, fail;

    public static void main(String[] a) throws Exception {
        ordering();
        tagsAndNotes();
        roundTrip();
        store();
        links();
        lines();
        steps();
        System.out.println("StoryBoardTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    /** Undo and Redo: one step for each change, and nothing put on the board meanwhile is lost to a Redo. */
    static void steps() throws Exception {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard[] now = {board(folder())};
        java.util.function.Function<String, StoryBoard> find = id -> now[0] != null && now[0].id.equals(id) ? now[0] : null;
        String empty = words(now[0]);
        check(steps.press(false, find) == null && steps.press(true, find) == null, "nothing done yet: neither does anything");
        steps.did(now[0].copy(), "a note", true);
        now[0].addNote("one", 0);
        String one = words(now[0]);
        steps.did(now[0].copy(), "another", false);
        now[0].addNote("two", 0);
        String two = words(now[0]);

        check(steps.next(false, find).said.equals("another") && !steps.next(false, find).joybot, "Undo is about the last change, and knows whose it is");
        now[0] = steps.press(false, find);
        eq(one, words(now[0]));
        now[0] = steps.press(false, find);
        eq(empty, words(now[0]));
        check(steps.press(false, find) == null, "no more to undo");
        check(steps.next(true, find).said.equals("a note") && steps.next(true, find).joybot, "Redo starts with what was undone last");
        now[0] = steps.press(true, find);
        eq(one, words(now[0]));
        now[0] = steps.press(true, find);
        eq(two, words(now[0]));
        check(steps.press(true, find) == null, "no more to redo");
        now[0] = steps.press(false, find);
        eq(one, words(now[0]));

        steps.did(now[0].copy(), "a third", false);   // a new change: the undone one cannot come back
        now[0].addNote("three", 0);
        check(steps.next(true, find) == null, "a new change ends the Redo");
        now[0] = steps.press(false, find);
        eq(one, words(now[0]));

        now[0].pin("Videos/beach.mp4", null);   // pinned from the Library while the board was not in front
        String pinned = words(now[0]);
        check(steps.press(true, find) == null, "a Redo does not wipe out what was pinned meanwhile");
        eq(pinned, words(now[0]));
        steps.forget(now[0].id);
        check(steps.next(false, find) == null, "a deleted board takes its steps along");
    }

    static String words(StoryBoard b) { return new String(b.toBytes(), StandardCharsets.UTF_8); }

    /** Joybot's storyboard_cards: what dragging a card and its sheet do, by words. */
    static void lines() throws Exception {
        StoryBoard b = board(folder());
        StoryBoard.Card beach = b.pin("Videos/beach.mp4", null), city = b.pin("Videos/city.mp4", null), note = b.addNote("Music comes in", 0);
        java.util.function.Function<StoryBoard.Card, String> name = c -> c.kind == StoryBoard.Kind.NOTE ? c.note : c.rel;
        List<String> said = com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList("move 3 to first", "tag beach #opening", "note city = slow start"), name);
        check(b.placeOf(note.id) == 1 && said.size() == 3 && said.get(0).contains("card 1 now"), "a card moves by its number: " + said);
        check(b.card(beach.id).tags.contains("opening") && "slow start".equals(b.card(city.id).note), "a card is tagged and noted by its name");
        check(com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList("move 1 to 1"), name).get(0).contains("already"), "a move to where it is says already");
        String before = new String(b.toBytes(), StandardCharsets.UTF_8);
        check(refused(b, name, "remove beach", "move 9 to 1").contains("no card 9"), "a card that is not there is refused");
        check(before.equals(new String(b.toBytes(), StandardCharsets.UTF_8)), "and the line before it did nothing either");
        check(refused(b, name, "remove videos").contains("More than one"), "two cards fit: asks which");
        check(refused(b, name, "paint it red").contains("don't know"), "nonsense is refused");
        com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList("remove 1", "remove 2"), name);
        check(b.cards().size() == 1 && b.card(city.id) != null, "two numbers mean the board as it was read");
        com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList("note 1 ="), name);
        check(b.card(city.id).note == null, "an empty note clears it");
    }

    static String refused(StoryBoard b, java.util.function.Function<StoryBoard.Card, String> name, String... lines) {
        try { com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList(lines), name); return ""; }
        catch (com.fadcam.joyfolder.StoryBoardLines.Refused e) { return e.getMessage(); }
    }

    static JoyFolder folder() throws IOException {
        File dir = Files.createTempDirectory("boards").toFile();
        dir.deleteOnExit();
        return JoyFolder.open(new FileJoyFs(dir));
    }

    static StoryBoard board(JoyFolder jf) throws IOException {
        return StoryBoards.create(jf, "  Trip  ", 1000L);
    }

    static void ordering() throws IOException {
        StoryBoard b = board(folder());
        eq("Trip", b.name);
        StoryBoard.Card x = b.pin("Recordings/a.mp4", null);
        StoryBoard.Card y = b.pin("Recordings/b.mp4", null);
        StoryBoard.Card again = b.pin("Recordings/a.mp4", null);
        check(again == x, "a file is pinned once; pinning again returns its card");
        check(b.pin(".joycreator/settings.json", null) == null, "app files can't be pinned");
        StoryBoard.Card n = b.addNote("Open on the sunrise", 1);
        eq(3, b.cards().size());
        eq(1, b.placeOf(n.id));                        // a note can go anywhere in the story
        eq(2, b.placeOf(x.id));
        StoryBoard.Card s = b.pinSnapshot("snap-42");
        check(b.pinSnapshot("snap-42") == s, "a Detect snapshot is pinned once");
        check(b.pinSnapshot("") == null && b.pinSnapshot(null) == null, "no snapshot id, no card");
        check(b.move(y.id, 1), "drag to the front");
        eq(1, b.placeOf(y.id));
        check(!b.move(y.id, 1), "a move to the same place is not a step");
        check(b.move(y.id, 99), "past the end clamps to the end");
        eq(4, b.placeOf(y.id));
        eq(List.of("Recordings/a.mp4", "Recordings/b.mp4"), b.filesInOrder());
        StoryBoard before = b.copy();
        check(b.unpin("Recordings/a.mp4"), "unpin by path");
        check(!b.isPinned("Recordings/a.mp4"), "gone from the board");
        eq(4, before.cards().size());                 // the copy kept for Undo is untouched
        check(before.isPinned("Recordings/a.mp4"), "undo copy still has the card");
        StoryBoard.Card z = b.pin("Recordings/c.mp4", null);
        check(!z.id.equals(x.id) && !z.id.equals(y.id) && !z.id.equals(n.id) && !z.id.equals(s.id), "ids never reused");
    }

    static void tagsAndNotes() throws IOException {
        StoryBoard b = board(folder());
        StoryBoard.Card x = b.pin("a.mp4", null);
        StoryBoard.Card y = b.pin("b.png", null);
        check(b.tag(x.id, "  B-roll  "), "tag");
        check(!b.tag(x.id, "b-ROLL"), "same tag in another case is not added twice");
        check(!b.tag(x.id, "   "), "blank tag refused");
        check(b.tag(y.id, "Intro"), "tag 2");
        check(b.tag(y.id, "b-roll"), "tag 3");
        eq(List.of("B-roll", "Intro"), b.tags());
        eq(2, b.withTag("B-ROLL").size());
        check(b.untag(y.id, "B-ROLL"), "untag ignores case");
        eq(1, b.withTag("b-roll").size());
        check(b.setNote(x.id, "the good take"), "note on a file card");
        eq("the good take", b.card(x.id).note);
        check(b.setNote(x.id, "  "), "clearing a note");
        check(b.card(x.id).note == null, "blank note clears a file card's note");
        StoryBoard.Card n = b.addNote("x", 0);
        b.setNote(n.id, "");
        eq("", b.card(n.id).note);                    // a note card stays a card when emptied
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) big.append('a');
        b.setNote(n.id, big.toString());
        eq(StoryBoard.MAX_NOTE, b.card(n.id).note.length());
    }

    static void roundTrip() throws IOException {
        StoryBoard b = board(folder());
        StoryBoard.Card x = b.pin("Clips/a b.mp4", "fp1");
        b.tag(x.id, "Intro");
        b.setNote(x.id, "café ✓");
        b.pinSnapshot("snap-7");
        b.addNote("end", 9);
        StoryBoard r = StoryBoard.parse(b.toBytes());
        check(r != null, "a board reads back");
        eq(b.id, r.id);
        eq("Trip", r.name);
        eq(3, r.cards().size());
        eq("Clips/a b.mp4", r.cards().get(0).rel);
        eq("fp1", r.cards().get(0).fingerprint);
        eq("café ✓", r.cards().get(0).note);
        eq(List.of("Intro"), r.cards().get(0).tags);
        eq("snap-7", r.cards().get(1).snapshot);
        eq("end", r.cards().get(2).note);
        StoryBoard.Card fresh = r.pin("new.mp4", null);
        check(r.card(fresh.id) == fresh && r.cards().stream().filter(c -> c.id.equals(fresh.id)).count() == 1, "ids continue after a reload");
        check(StoryBoard.parse("{".getBytes(StandardCharsets.UTF_8)) == null, "broken file is not a board");
        check(StoryBoard.parse("{\"format\":\"joy-paper\",\"id\":\"a\"}".getBytes(StandardCharsets.UTF_8)) == null, "another format is not a board");
        StoryBoard odd = StoryBoard.parse(("{\"format\":\"joy-storyboard\",\"id\":\"q1\",\"future\":1,\"cards\":["
                + "{\"id\":\"c1\",\"kind\":\"file\",\"rel\":\"a.mp4\"},{\"id\":\"c2\",\"kind\":\"hologram\"},"
                + "{\"id\":\"c3\",\"kind\":\"file\",\"rel\":\".joycreator/x\"},{\"id\":\"c1\",\"kind\":\"note\",\"note\":\"dup\"},"
                + "{\"id\":\"c9\",\"kind\":\"snapshot\"},7]}").getBytes(StandardCharsets.UTF_8));
        check(odd != null, "unknown fields are ignored");
        eq(1, odd.cards().size());                    // unknown kind, app file, duplicate id, snapshot without id, junk: skipped
        eq("Story Board", odd.name);
        check(StoryBoard.parse("{\"format\":\"joy-storyboard\",\"id\":\"../x\"}".getBytes(StandardCharsets.UTF_8)) == null, "unsafe id refused");
    }

    static void store() throws IOException {
        JoyFolder jf = folder();
        eq(0, StoryBoards.load(jf).size());
        write(jf.fs, "Recordings/take 1.mp4", "aaaa");
        write(jf.fs, "Recordings/take 2.mp4", "bbbbbb");
        jf.index.scan(jf.fs);
        StoryBoard b = StoryBoards.create(jf, "", 2000L);
        eq("Story Board", b.name);
        StoryBoard b2 = StoryBoards.create(jf, "Second", 2000L);
        check(!b.id.equals(b2.id), "two boards made at the same moment get different ids");
        check(StoryBoards.pin(jf, b, "Recordings/take 1.mp4") != null, "pin from the Library");
        check(StoryBoards.pin(jf, b, "Recordings/missing.mp4") == null, "a file that isn't there can't be pinned");
        check(StoryBoards.pin(jf, b, "Recordings") == null, "a folder can't be pinned");
        StoryBoards.pin(jf, b, "Recordings/take 2.mp4");
        check(b.cards().get(0).fingerprint != null, "pinned files are fingerprinted");
        List<StoryBoard> all = StoryBoards.load(jf);
        eq(2, all.size());
        eq(2, StoryBoards.find(all, b.id).cards().size());   // saved on pin
        eq(Set.of("Recordings/take 1.mp4", "Recordings/take 2.mp4"), StoryBoards.pinnedRels(all));
        check(jf.index.items().stream().noneMatch(i -> i.path.startsWith(".joycreator")), "boards never show in the Library");

        // A rename outside the app is found again by fingerprint; a deleted file is marked missing, never dropped.
        check(jf.fs.rename("Recordings/take 1.mp4", "sunrise.mp4"), "rename on disk");
        jf.fs.delete("Recordings/take 2.mp4");
        jf.index.scan(jf.fs);
        StoryBoard loaded = StoryBoards.find(StoryBoards.load(jf), b.id);
        check(StoryBoards.relink(jf, loaded), "relink changed something");
        eq("Recordings/sunrise.mp4", loaded.cards().get(0).rel);
        check(!loaded.cards().get(0).missing, "renamed file found");
        check(loaded.cards().get(1).missing, "deleted file marked missing");
        eq(2, loaded.cards().size());
        eq(List.of("Recordings/sunrise.mp4"), loaded.filesInOrder());
        check(!StoryBoards.relink(jf, loaded), "a second relink changes nothing");

        // The Library moves a folder: every card inside follows.
        List<StoryBoard> now = StoryBoards.load(jf);
        eq(1, StoryBoards.renamed(jf, now, "Recordings", "Old/Recordings"));
        eq("Old/Recordings/sunrise.mp4", StoryBoards.find(StoryBoards.load(jf), b.id).cards().get(0).rel);
        eq(0, StoryBoards.renamed(jf, now, "Recordings/sun", "x"));   // a prefix that isn't a folder doesn't match

        // Deleting a board goes to Recently Deleted and leaves the files alone.
        write(jf.fs, "keep.mp4", "k");
        StoryBoard d = StoryBoards.create(jf, "Doomed", 3000L);
        StoryBoards.pin(jf, d, "keep.mp4");
        check(StoryBoards.delete(jf, d, 4000L) != null, "board deleted");
        check(jf.fs.stat("keep.mp4") != null, "its file is untouched");
        check(StoryBoards.find(StoryBoards.load(jf), d.id) == null, "gone from the list");
        eq(1, jf.trashed().size());
        write(jf.fs, StoryBoards.DIR + "/bad.board.json", "{");
        write(jf.fs, StoryBoards.DIR + "/zz.board.json", new String(b.toBytes(), StandardCharsets.UTF_8));  // name doesn't match its id
        eq(2, StoryBoards.load(jf).size());
    }

    static void links() {
        String t = "primary:Joy Creator";
        eq("Recordings/a.mp4", StoryBoards.relFromLink("Recordings/a.mp4", t));                       // already a folder path
        eq("Recordings/a b.mp4", StoryBoards.relFromLink("/storage/emulated/0/Joy Creator/Recordings/a b.mp4", t));
        eq("Recordings/a b.mp4", StoryBoards.relFromLink("file:///storage/emulated/0/Joy%20Creator/Recordings/a%20b.mp4", t));
        eq("x+y.mp4", StoryBoards.relFromLink("file:///sdcard/Joy%20Creator/x+y.mp4", t));               // a plus stays a plus
        eq("a..b.mp4", StoryBoards.relFromLink("/sdcard/Joy Creator/a..b.mp4", t));                       // dots inside a name are fine
        check(StoryBoards.relFromLink("/storage/emulated/0/Joy Creator Old/a.mp4", t) == null, "a sibling folder with a longer name is outside");
        check(StoryBoards.relFromLink("/storage/emulated/0/Movies/a.mp4", t) == null, "outside the folder");
        check(StoryBoards.relFromLink("/storage/emulated/0/Joy Creator/.joycreator/boards/x.board.json", t) == null, "app files never");
        check(StoryBoards.relFromLink("/sdcard/Joy Creator/../Movies/a.mp4", t) == null, "no climbing out");
        check(StoryBoards.relFromLink("../a.mp4", t) == null, "no climbing out of a relative path");
        check(StoryBoards.relFromLink("content://media/external/video/1", t) == null, "content links are the Android side's job");
        check(StoryBoards.relFromLink("/data/user/0/com.fadcam.beta/files/rec.mp4", t) == null, "app-private recordings can't be pinned");
        eq("Art/clip.mp4", StoryBoards.relFromLink("/storage/1A2B-3C4D/Pics/Joy Creator/Art/clip.mp4", "1A2B-3C4D:Pics/Joy Creator"));   // SD card
        eq("clip.mp4", StoryBoards.relFromLink("/storage/emulated/0/clip.mp4", "primary:"));             // folder at the storage top
        check(StoryBoards.relFromLink("/sdcard/Joy Creator/a.mp4", null) == null, "no folder chosen");
    }

    static void write(JoyFs fs, String rel, String s) throws IOException {
        try (OutputStream o = fs.create(rel)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }

    static void eq(Object want, Object got) {
        if (want.equals(got)) pass++;
        else { fail++; System.out.println("FAIL: want " + want + ", got " + got); new Throwable().printStackTrace(System.out); }
    }

    static void check(boolean ok, String what) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + what); new Throwable().printStackTrace(System.out); }
    }
}
