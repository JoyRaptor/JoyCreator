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
        killedMidSave();
        fullPhone();
        editedFile();
        goneSinceTheLastRead();
        manyCards();
        halfAnEmoji();
        nothingChanged();
        pinnedMeanwhile();
        pinnedMeanwhileOnAFullBoard();
        undoKeepsWhatWasPinnedElsewhere();
        redoAfterThat();
        undoOnAFullBoard();
        undoWhenTheSameFileWasPinnedAgain();
        undoLeavesOffWhatWasUnpinnedElsewhere();
        undoNeverGivesACardAnothersNumber();
        undoWhenAPictureWasMovedOrRemoved();
        undoTakesTheTagAndPlaceNotTheCard();
        manyUndosWithPinsBetween();
        joybotsChangesFollowTheSameRules();
        cardsAcross();
        sendButtonShake();
        System.out.println("StoryBoardTests: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    /** FLD-d3, the owner's picks of 12-29: two across on an upright phone, three when asked, more by itself where there is room. */
    static void cardsAcross() {
        for (int w : new int[]{320, 360, 412, 549, 599}) {
            check(com.fadcam.joyfolder.StoryBoardFit.columns(w, false) == 2, "an upright phone " + w + " dp wide shows two across, got " + com.fadcam.joyfolder.StoryBoardFit.columns(w, false));
            check(com.fadcam.joyfolder.StoryBoardFit.columns(w, true) == 3, "and three when the person set three, got " + com.fadcam.joyfolder.StoryBoardFit.columns(w, true));
        }
        check(com.fadcam.joyfolder.StoryBoardFit.columns(1079, false) == 5, "the owner's phone on its side shows five, got " + com.fadcam.joyfolder.StoryBoardFit.columns(1079, false));
        check(com.fadcam.joyfolder.StoryBoardFit.columns(800, false) >= 3 && com.fadcam.joyfolder.StoryBoardFit.columns(1280, false) >= 5, "a tablet shows more by itself");
        int last2 = 0, last3 = 0;
        boolean grows = true, more = true;
        for (int w = 200; w <= 2600; w++) {
            int two = com.fadcam.joyfolder.StoryBoardFit.columns(w, false), three = com.fadcam.joyfolder.StoryBoardFit.columns(w, true);
            grows &= two >= last2 && three >= last3 && two >= 2;
            more &= three > two;
            last2 = two;
            last3 = three;
        }
        check(grows, "a wider board never shows fewer across, and never fewer than two");
        check(more, "three across is always more than the usual, at every width");
    }

    /** FLD-d3: the one short shake of Send to Studio when the board seems done. */
    static void sendButtonShake() {
        com.fadcam.joyfolder.StoryBoardNudge n = new com.fadcam.joyfolder.StoryBoardNudge();
        check(!n.shake("a", null, 2, false, false), "not at the board's end: no shake");
        check(!n.shake("a", null, 1, true, false), "one piece is not a story yet: no shake");
        check(!n.shake("a", null, 2, true, true), "reduced motion: never");
        check(n.shake("a", null, 2, true, false), "at the end, two pieces, never sent: one shake");
        check(!n.shake("a", null, 2, true, false), "once: the same board at its end again does not shake again");
        check(n.shake("b", null, 3, true, false), "the board changed: once more");
        check(!n.shake("b", null, 3, true, false), "and only once");
        check(!n.shake("c", "c", 3, true, false), "as it was when last sent: no shake");
        check(n.shake("d", "c", 3, true, false), "changed since the last send: a shake");
        check(!n.shake("c", "c", 3, true, false) && !n.shake("d", "c", 3, true, false), "an undo back to what was sent, then the redo: no second shake for the same board");
        com.fadcam.joyfolder.StoryBoardNudge m = new com.fadcam.joyfolder.StoryBoardNudge();
        check(!m.shake("a", null, 5, true, true) && m.shake("a", null, 5, true, false), "a shake held back by reduced motion is not used up");
    }

    /** Undo and Redo: one step for each change, and nothing put on the board meanwhile is lost to a Redo. */
    static void steps() throws Exception {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard[] now = {board(folder())};
        java.util.function.Function<String, StoryBoard> find = id -> now[0] != null && now[0].id.equals(id) ? now[0] : null;
        String empty = cards(now[0]);
        check(steps.press(false, find) == null && steps.press(true, find) == null, "nothing done yet: neither does anything");
        change(steps, now[0], "a note", true, b -> b.addNote("one", 0));
        String one = cards(now[0]);
        change(steps, now[0], "another", false, b -> b.addNote("two", 0));
        String two = cards(now[0]);

        check(steps.next(false, find).said.equals("another") && !steps.next(false, find).joybot, "Undo is about the last change, and knows whose it is");
        now[0] = steps.press(false, find);
        eq(one, cards(now[0]));
        now[0] = steps.press(false, find);
        eq(empty, cards(now[0]));
        check(steps.press(false, find) == null, "no more to undo");
        check(steps.next(true, find).said.equals("a note") && steps.next(true, find).joybot, "Redo starts with what was undone last");
        now[0] = steps.press(true, find);
        eq(one, cards(now[0]));
        now[0] = steps.press(true, find);
        eq(two, cards(now[0]));
        check(steps.press(true, find) == null, "no more to redo");
        now[0] = steps.press(false, find);
        eq(one, cards(now[0]));

        change(steps, now[0], "a third", false, b -> b.addNote("three", 0));   // a new change: the undone one cannot come back
        check(steps.next(true, find) == null, "a new change ends the Redo");
        now[0] = steps.press(false, find);
        eq(one, cards(now[0]));

        now[0].pin("Videos/beach.mp4", null);   // pinned from the Library while the board was not in front
        String pinned = cards(now[0]);
        check(steps.press(true, find) == null, "a Redo does not wipe out what was pinned meanwhile");
        eq(pinned, cards(now[0]));
        steps.forget(now[0].id);
        check(steps.next(false, find) == null, "a deleted board takes its steps along");
    }

    /** The board without the number its next card gets: that one never goes back. */
    static String cards(StoryBoard b) { return words(b).replaceFirst("\"next\":\\d+,", ""); }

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
        String party = "Party ".repeat(9) + "at\uD83C\uDF89 the end of the day";   // the cut at 57 letters falls inside the emoji
        String cut = com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList("move 1 to 1"), c -> party).get(0);
        check(StandardCharsets.UTF_8.newEncoder().canEncode(cut), "a long name is never cut through an emoji: " + cut);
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

    // ── the hunt of 12-25: a real person's board, and a phone that stops half way ─────────────────────────

    /** The app being killed: not an exception anything tidies up after. */
    static class Killed extends Error { }

    /** A folder on a phone that is killed at the {@code dieAt}-th change it makes, or has no room for more than {@code room} bytes. */
    static class Phone extends FileJoyFs {
        int changes, dieAt = Integer.MAX_VALUE, lists, reads;
        long room = Long.MAX_VALUE;

        Phone(File root) { super(root); }

        private void change() { if (++changes >= dieAt) throw new Killed(); }

        @Override public List<Entry> list(String rel) { lists++; return super.list(rel); }
        @Override public Entry stat(String rel) { lists++; return super.stat(rel); }   // on a phone a question about one file lists its folder
        @Override public java.io.InputStream open(String rel) throws IOException { reads++; return super.open(rel); }
        @Override public boolean rename(String rel, String name) { change(); return super.rename(rel, name); }
        @Override public boolean delete(String rel) { change(); return super.delete(rel); }

        @Override public OutputStream create(String rel) throws IOException {
            change();
            OutputStream to = super.create(rel);
            return new java.io.FilterOutputStream(to) {
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    if (++changes >= dieAt) { to.write(b, off, len / 2); to.close(); throw new Killed(); }   // half of it
                    if (len > room) throw new IOException("No space left on device");
                    to.write(b, off, len);
                }
            };
        }
    }

    static File dir() throws IOException {
        File d = Files.createTempDirectory("boards").toFile();
        d.deleteOnExit();
        return d;
    }

    /** Killed at every step of a save: after the next start the board is there, as it was or as it was saved. */
    static void killedMidSave() throws IOException {
        int lost = 0, steps = 0;
        for (int at = 1; at < 40; at++) {
            File d = dir();
            StoryBoard b = board(JoyFolder.open(new FileJoyFs(d)));
            Phone phone = new Phone(d);
            JoyFolder jf = JoyFolder.open(phone);
            StoryBoard open = StoryBoards.load(jf).get(0);
            open.addNote("the change", 0);
            phone.changes = 0;
            phone.dieAt = at;
            boolean died = false;
            try { StoryBoards.save(jf, open); } catch (Killed k) { died = true; }
            if (!died) break;
            steps++;
            StoryBoard back = StoryBoards.find(StoryBoards.load(JoyFolder.open(new FileJoyFs(d))), b.id);
            if (back == null || !(words(back).equals(words(b)) || words(back).equals(words(open)))) {
                lost++;
                System.out.println("  killed at step " + at + " of a save: the board " + (back == null ? "is not there" : "is neither the old nor the new"));
            }
        }
        check(steps >= 4, "the save was cut off in " + steps + " places");
        eq(0, lost);

        for (int at = 1; at < 40; at++) {              // Detect's own board, killed while it is made: never a second one next time
            File d = dir();
            Phone phone = new Phone(d);
            JoyFolder jf = JoyFolder.open(phone);
            phone.changes = 0;
            phone.dieAt = at;
            try {
                StoryBoards.detectBoard(jf, StoryBoards.load(jf), "Detect", 5000L);
                break;
            } catch (Killed k) { }
            jf = JoyFolder.open(new FileJoyFs(d));
            StoryBoards.detectBoard(jf, StoryBoards.load(jf), "Detect", 6000L);
            eq(1, StoryBoards.load(jf).size());
        }
    }

    /** No room left: the boards still open, a save that fails says so, and the board on the phone stays whole. */
    static void fullPhone() throws IOException {
        File d = dir();
        Phone phone = new Phone(d);
        JoyFolder jf = JoyFolder.open(phone);
        write(phone, "a.mp4", "aaaa");
        write(phone, "b.mp4", "bbbbbbbb");
        StoryBoard b = board(jf);
        StoryBoards.pin(jf, b, "a.mp4");
        StoryBoards.pin(jf, b, "b.mp4");
        String kept = words(b);
        phone.room = 0;
        b.addNote("no room for this", 0);
        boolean said = false;
        try { StoryBoards.save(jf, b); } catch (IOException noRoom) { said = true; }
        check(said, "a save with no room says so");
        eq(kept, words(StoryBoard.parse(jf.readAll(StoryBoards.relOf(b)))));      // the file is whole
        eq(words(b), words(StoryBoards.load(jf).get(0)));                          // and the change is not lost by reading again
        phone.room = Long.MAX_VALUE;
        StoryBoards.load(jf);
        eq(words(b), words(StoryBoard.parse(jf.readAll(StoryBoards.relOf(b)))));   // saved as soon as there is room
        phone.room = 0;
        phone.delete("b.mp4");
        jf.index.scan(phone);
        List<StoryBoard> read = StoryBoards.load(jf);
        try {
            for (StoryBoard x : read) StoryBoards.relink(jf, x);
            check(read.get(0).cards().get(1).missing, "and a file that has gone shows as missing");
        } catch (IOException e) {
            check(false, "a full phone still opens its boards: " + e.getMessage());
        }
    }

    /** A pinned drawing that is painted on again is still that drawing, and is found again when it is renamed after that. */
    static void editedFile() throws IOException {
        JoyFolder jf = folder();
        write(jf.fs, "Art/fox.png", "a fox");
        jf.index.scan(jf.fs);
        StoryBoard b = board(jf);
        StoryBoards.pin(jf, b, "Art/fox.png");
        write(jf.fs, "Art/fox.png", "a fox with a hat");
        jf.index.scan(jf.fs);
        StoryBoards.relink(jf, b);
        check(!b.cards().get(0).missing, "a pinned file that was changed is not missing");
        eq(List.of("Art/fox.png"), b.filesInOrder());
        jf.fs.rename("Art/fox.png", "fox in a hat.png");
        jf.index.scan(jf.fs);
        StoryBoards.relink(jf, b);
        eq("Art/fox in a hat.png", b.cards().get(0).rel);

        // renamed, and another file put in its place: the card stays with the file it was made for
        write(jf.fs, "Art/fox in a hat 2.png", "somebody else");
        jf.fs.rename("Art/fox in a hat.png", "best fox.png");
        jf.fs.rename("Art/fox in a hat 2.png", "fox in a hat.png");
        jf.index.scan(jf.fs);
        StoryBoards.relink(jf, b);
        eq("Art/best fox.png", b.cards().get(0).rel);
    }

    /** Deleted in a file manager after the app last read the folder: the board looks for itself, it does not trust that reading. */
    static void goneSinceTheLastRead() throws IOException {
        JoyFolder jf = folder();
        write(jf.fs, "a.mp4", "aaaa");
        write(jf.fs, "b.mp4", "bb");
        jf.index.scan(jf.fs);
        StoryBoard b = board(jf);
        StoryBoards.pin(jf, b, "a.mp4");
        StoryBoards.pin(jf, b, "b.mp4");
        jf.fs.delete("a.mp4");
        StoryBoards.relink(jf, b);
        check(b.cards().get(0).missing && !b.cards().get(1).missing, "a film deleted behind the app's back shows as missing");
        eq(List.of("b.mp4"), b.filesInOrder());
        write(jf.fs, "a.mp4", "aaaa");
        StoryBoards.relink(jf, b);
        check(!b.cards().get(0).missing, "and is back when it is put back");
    }

    /** 400 cards from three folders, in an app that has not read the folder yet: each folder is asked about once or twice, not once a card. */
    static void manyCards() throws IOException {
        File d = dir();
        JoyFolder made = JoyFolder.open(new FileJoyFs(d));
        StoryBoard b = board(made);
        for (int i = 0; i < 400; i++) {
            String rel = "F" + (i % 3) + "/clip " + i + ".mp4";
            write(made.fs, rel, "clip " + i);
            b.pin(rel, com.fadcam.joyfolder.Fingerprint.of(made.fs, rel));
        }
        StoryBoards.save(made, b);
        Phone phone = new Phone(d);
        JoyFolder jf = JoyFolder.open(phone);
        StoryBoard read = StoryBoards.load(jf).get(0);
        phone.lists = 0;
        StoryBoards.relink(jf, read);
        check(phone.lists <= 12, "400 cards asked the phone " + phone.lists + " times for a listing");
        check(read.cards().stream().noneMatch(c -> c.missing), "all 400 are found");
    }

    /** Words cut at their longest never end in half an emoji: it was saved as a question mark. */
    static void halfAnEmoji() throws IOException {
        StoryBoard b = board(folder());
        StoryBoard.Card c = b.pin("a.mp4", null);
        String party = "\uD83C\uDF89";
        b.tag(c.id, "t".repeat(StoryBoard.MAX_TAG - 1) + party);
        b.setNote(c.id, "n".repeat(StoryBoard.MAX_NOTE - 1) + party);
        StoryBoard read = StoryBoard.parse(b.toBytes());
        eq("t".repeat(StoryBoard.MAX_TAG - 1), read.cards().get(0).tags.get(0));
        check("n".repeat(StoryBoard.MAX_NOTE - 1).equals(read.cards().get(0).note), "a long note is cut before the emoji");
        eq("m".repeat(79), StoryBoards.create(folder(), "m".repeat(79) + party, 1L).name);
        b.setNote(c.id, "x".repeat(com.fadcam.joyfolder.StoryBoardSend.MARK_WORDS - 2) + party + " and more");
        eq("x".repeat(com.fadcam.joyfolder.StoryBoardSend.MARK_WORDS - 2) + "\u2026", com.fadcam.joyfolder.StoryBoardSend.plan(b).marks.get(0).text);
    }

    /** Pinned from the Library while this copy was being changed: both changes stay, once each. */
    static void pinnedMeanwhile() throws IOException {
        StoryBoard here = board(folder());
        here.pin("a.mp4", null);
        here.pin("b.mp4", null);
        java.util.Set<String> known = new java.util.HashSet<>();
        for (StoryBoard.Card c : here.cards()) known.add(c.id);
        StoryBoard there = here.copy();
        there.pin("c.mp4", null);
        there.pin("d.mp4", null);
        here.remove(here.cardFor("a.mp4").id);
        here.pin("d.mp4", null);                                  // takes the id c.mp4 has on the other copy
        eq(0, here.adopt(there, known));                          // none without room
        eq(List.of("b.mp4", "d.mp4", "c.mp4"), here.filesInOrder());
        eq(3L, here.cards().stream().map(c -> c.id).distinct().count());
        eq(0, here.adopt(there, known));
        eq(3, here.cards().size());                               // once each
    }

    /** The same on a board that is full by now: the card that finds no room is counted, so the person can be told. */
    static void pinnedMeanwhileOnAFullBoard() throws IOException {
        StoryBoard here = board(folder());
        for (int i = 1; i < StoryBoard.MAX_CARDS; i++) here.pin("clip " + i + ".mp4", null);
        Set<String> known = ids(here);
        StoryBoard there = here.copy();
        there.pin("one more.mp4", null);
        here.addNote("the last place", 0);
        eq(1, here.adopt(there, known));
        eq(StoryBoard.MAX_CARDS, here.cards().size());
        check(!here.isPinned("one more.mp4"), "it is not on the board");
    }

    static Set<String> ids(StoryBoard b) {
        Set<String> out = new java.util.HashSet<>();
        for (StoryBoard.Card c : b.cards()) out.add(c.id);
        return out;
    }

    // ── Undo, and what was pinned from the Library since the change ──────

    /** One change, as StoryBoardActivity.change() makes it. */
    static void change(com.fadcam.joyfolder.StoryBoardSteps steps, StoryBoard b, String said, boolean joybot, java.util.function.Consumer<StoryBoard> c) {
        StoryBoard before = b.copy();
        c.accept(b);
        steps.did(before, b, said, joybot);
    }

    /** a (tagged) and b on the board; a taken off, one step; then {@code pinned} arrives from the Library. */
    static StoryBoard takenOffThenPinned(com.fadcam.joyfolder.StoryBoardSteps steps, String pinned) throws IOException {
        StoryBoard here = board(folder());
        here.tag(here.pin("a.mp4", null).id, "opening");
        here.pin("b.mp4", null);
        change(steps, here, "taken off", false, b -> b.unpin("a.mp4"));
        here.pin(pinned, null);
        return here;
    }

    static List<String> files(StoryBoard b) { return b == null ? null : b.filesInOrder(); }

    /** Undo takes back the person's own change, and only that: a card pinned from the Library since stays. */
    static void undoKeepsWhatWasPinnedElsewhere() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = takenOffThenPinned(steps, "c.mp4");
        eq(List.of("a.mp4", "b.mp4", "c.mp4"), files(steps.press(false, id -> here)));
    }

    /** Redo is there after such an Undo and gives the board as it was, and Undo works again after it. */
    static void redoAfterThat() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = takenOffThenPinned(steps, "c.mp4");
        StoryBoard undone = steps.press(false, id -> here);
        StoryBoard again = steps.press(true, id -> undone);
        eq(List.of("b.mp4", "c.mp4"), files(again));
        StoryBoard back = steps.press(false, id -> again);
        eq(List.of("a.mp4", "b.mp4", "c.mp4"), files(back));
        back.pin("d.mp4", null);                                   // and once more, with another one pinned after it
        check(steps.press(true, id -> back) == null, "a Redo would lose it: refused");
        check(back.isPinned("d.mp4"), "it stays");
    }

    /** No room for both: Undo is refused and kept, rather than a card dropped. */
    static void undoOnAFullBoard() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = board(folder());
        for (int i = 1; i <= StoryBoard.MAX_CARDS; i++) here.pin("clip " + i + ".mp4", null);
        change(steps, here, "taken off", false, b -> b.unpin("clip 7.mp4"));
        here.pin("one more.mp4", null);
        check(steps.press(false, id -> here) == null, "a full board refuses the Undo");
        check(steps.next(false, id -> here) != null, "and keeps the step for when there is room");
        here.unpin("one more.mp4");
        StoryBoard undone = steps.press(false, id -> here);
        check(undone != null && undone.placeOf(undone.cardFor("clip 7.mp4").id) == 7, "with room it comes back to its place");
    }

    /** Taken off, and the same file pinned again from the Library: Undo gives the old card, not two of them. */
    static void undoWhenTheSameFileWasPinnedAgain() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = takenOffThenPinned(steps, "a.mp4");
        StoryBoard undone = steps.press(false, id -> here);
        eq(List.of("a.mp4", "b.mp4"), files(undone));
        eq(List.of("opening"), undone.cards().get(0).tags);
        eq(List.of("b.mp4", "a.mp4"), files(steps.press(true, id -> undone)));

        com.fadcam.joyfolder.StoryBoardSteps more = new com.fadcam.joyfolder.StoryBoardSteps();   // the same for one of Detect's
        StoryBoard moments = board(folder());
        String first = moments.pinSnapshot("s1").id;
        change(more, moments, "taken off", false, b -> b.remove(first));
        moments.pinSnapshot("s1");
        eq(1, more.press(false, id -> moments).cards().size());
    }

    /** Unpinned from the Library since: Undo of another change does not bring it back. */
    static void undoLeavesOffWhatWasUnpinnedElsewhere() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = board(folder());
        here.pin("a.mp4", null);
        here.pin("b.mp4", null);
        change(steps, here, "tagged", false, b -> b.tag(b.cardFor("a.mp4").id, "opening"));
        here.unpin("b.mp4");
        StoryBoard undone = steps.press(false, id -> here);
        eq(List.of("a.mp4"), files(undone));
        eq(List.of(), undone.tags());
    }

    /** A new card made after such an Undo never takes the number of the card that was pinned elsewhere. */
    static void undoNeverGivesACardAnothersNumber() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = takenOffThenPinned(steps, "c.mp4");
        String pinned = here.cardFor("c.mp4").id;
        StoryBoard undone = steps.press(false, id -> here);
        check(!undone.addNote("new", 0).id.equals(pinned), "a new card has a number of its own");
        eq(undone.cards().size(), ids(undone).size());
    }

    /** The pictures of cards moved or removed since: that was no change on the board, so Undo leaves it as it is now. */
    static void undoWhenAPictureWasMovedOrRemoved() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = board(folder());
        here.pin("a.jpg", "old");
        here.pin("b.jpg", null);
        change(steps, here, "tagged", false, b -> b.tag(b.cardFor("a.jpg").id, "opening"));
        StoryBoard.Card c = here.pin("c.jpg", null);
        c.missing = true;                                          // as StoryBoards.relink marks them
        here.cardFor("b.jpg").missing = true;
        here.cardFor("a.jpg").fingerprint = "new";
        here.cardFor("a.jpg").rel = "Photos/a.jpg";
        StoryBoard undone = steps.press(false, id -> here);
        check(undone.card(c.id) != null && undone.card(c.id).missing, "pinned since, its picture gone: still there, still marked");
        check(undone.cards().get(1).missing, "one from before is still marked too");
        eq(List.of("Photos/a.jpg"), files(undone));
        eq("new", undone.cards().get(0).fingerprint);
        eq(List.of(), undone.tags());

        StoryBoard again = steps.press(true, id -> undone);         // Redo leaves them as they are now too
        eq(List.of("Photos/a.jpg"), files(again));
        eq("new", again.cards().get(0).fingerprint);
        check(again.cards().get(1).missing && again.card(c.id) != null && again.card(c.id).missing, "still marked after Redo");
        eq(List.of("opening"), again.tags());

        StoryBoard back = steps.press(false, id -> again);
        back.cards().get(0).rel = "Films/a.jpg";          // moved between Undo and Redo
        StoryBoard last = steps.press(true, id -> back);
        eq(List.of("Films/a.jpg"), files(last == null ? back : last));   // refused or not, never the old path
    }

    /** A card pinned since, given a tag and a place that Undo then takes away: the card stays, without them. */
    static void undoTakesTheTagAndPlaceNotTheCard() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard[] now = {board(folder())};
        java.util.function.Function<String, StoryBoard> find = id -> now[0];
        String a = now[0].pin("a.mp4", null).id;
        now[0].pin("b.mp4", null);
        change(steps, now[0], "tagged", false, b -> b.tag(a, "opening"));
        String c = now[0].pin("c.mp4", null).id;
        change(steps, now[0], "tagged", false, b -> b.tag(c, "opening"));
        change(steps, now[0], "moved", false, b -> b.move(c, 1));
        now[0] = steps.press(false, find);
        eq(List.of("a.mp4", "b.mp4", "c.mp4"), files(now[0]));
        eq(2, now[0].withTag("opening").size());
        now[0] = steps.press(false, find);
        eq(1, now[0].withTag("opening").size());
        now[0] = steps.press(false, find);
        eq(List.of("a.mp4", "b.mp4", "c.mp4"), files(now[0]));
        eq(List.of(), now[0].tags());
    }

    /** Several Undos and Redos in a row with pins in between, the second change made by Joybot. */
    static void manyUndosWithPinsBetween() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard[] now = {board(folder())};
        java.util.function.Function<String, StoryBoard> find = id -> now[0];
        String a = now[0].pin("a.mp4", null).id;
        now[0].pin("b.mp4", null);
        change(steps, now[0], "tagged", false, b -> b.tag(a, "opening"));
        now[0].pin("c.mp4", null);
        change(steps, now[0], "moved", true, b -> joybot(b, "move 3 to first"));
        for (int round = 0; round < 2; round++) {
            boolean d = round == 1;
            check(steps.next(false, find).joybot, "Joybot's step is his");
            now[0] = steps.press(false, find);
            eq(d ? List.of("a.mp4", "b.mp4", "c.mp4", "d.mp4") : List.of("a.mp4", "b.mp4", "c.mp4"), files(now[0]));
            check(!steps.next(false, find).joybot, "the one before it is the person's");
            now[0] = steps.press(false, find);
            eq(d ? List.of("a.mp4", "b.mp4", "c.mp4", "d.mp4") : List.of("a.mp4", "b.mp4", "c.mp4"), files(now[0]));
            eq(List.of(), now[0].tags());
            check(steps.press(false, find) == null, "no more to undo");
            StoryBoard one = steps.press(true, find);
            if (one != null) now[0] = one;
            eq(List.of("opening"), now[0].tags());
            check(steps.next(true, find) != null && steps.next(true, find).joybot, "Joybot's step is his in Redo too");
            StoryBoard two = steps.press(true, find);
            if (two != null) now[0] = two;
            eq(d ? List.of("c.mp4", "a.mp4", "b.mp4", "d.mp4") : List.of("c.mp4", "a.mp4", "b.mp4"), files(now[0]));
            if (!d) now[0].pin("d.mp4", null);
        }
        now[0] = steps.press(false, find);
        now[0].pin("e.mp4", null);                                 // between two Undos
        now[0] = steps.press(false, find);
        eq(List.of("a.mp4", "b.mp4", "c.mp4", "d.mp4", "e.mp4"), files(now[0]));
        StoryBoard one = steps.press(true, find);
        if (one != null) now[0] = one;
        eq(List.of("a.mp4", "b.mp4", "c.mp4", "d.mp4", "e.mp4"), files(now[0]));
        eq(List.of("opening"), now[0].tags());
        check(steps.press(true, find) == null, "the Redo from before that pin would lose it: refused");
    }

    /** What Joybot takes off, tags and writes in one go is one step, under the same rules. */
    static void joybotsChangesFollowTheSameRules() throws IOException {
        com.fadcam.joyfolder.StoryBoardSteps steps = new com.fadcam.joyfolder.StoryBoardSteps();
        StoryBoard here = board(folder());
        here.pin("a.mp4", null);
        here.pin("b.mp4", null);
        here.pin("x.mp4", null);
        change(steps, here, "Joybot", true, b -> joybot(b, "tag b #music", "remove a"));
        here.pin("c.mp4", null);
        here.unpin("x.mp4");
        StoryBoard undone = steps.press(false, id -> here);
        eq(List.of("a.mp4", "b.mp4", "c.mp4"), files(undone));
        eq(List.of(), undone.tags());
        StoryBoard again = steps.press(true, id -> undone);
        eq(List.of("b.mp4", "c.mp4"), files(again));
        eq(List.of("music"), again == null ? null : again.tags());
    }

    static void joybot(StoryBoard b, String... lines) {
        try {
            com.fadcam.joyfolder.StoryBoardLines.run(b, java.util.Arrays.asList(lines), c -> c.kind == StoryBoard.Kind.NOTE ? c.note : c.rel);
        } catch (com.fadcam.joyfolder.StoryBoardLines.Refused e) {
            throw new IllegalStateException(e);
        }
    }

    /** Done pressed on a note left as it was is no change, so it must not become an Undo that does nothing. */
    static void nothingChanged() throws IOException {
        StoryBoard b = board(folder());
        StoryBoard.Card c = b.pin("a.mp4", null), n = b.addNote("Music", 0);
        check(!b.setNote(c.id, " "), "no note, and still none: nothing changed");
        check(b.setNote(c.id, "the good take") && !b.setNote(c.id, "the good take"), "the same words again: nothing changed");
        check(!b.rename(" " + b.name + " ") && !b.rename(" ") && b.rename("Other"), "a name typed as it was: nothing changed");
        check(!b.setNote(n.id, "Music") && b.setNote(n.id, "") && !b.setNote(n.id, ""), "nor on a note card");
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
