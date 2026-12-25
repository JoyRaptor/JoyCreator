import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.RoomEdit;

import org.json.JSONException;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The room's one way to change a character: a named step, one press of Undo each, redo cleared by a new step, a refused
 * step changes nothing. Run: bash tools/jvm-harness/run-avatar-edit.sh
 */
public class RoomEditTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static String firstArt(CharacterDoc d) {
        final String[] id = {null};
        d.walk((n, depth, p) -> {
            if (id[0] == null && "art".equals(n.type)) id[0] = n.id;
        });
        return id[0];
    }

    static boolean hidden(RoomEdit e, String id) {
        return e.doc().find(id).hidden;
    }

    static long used() throws Exception {
        for (int i = 0; i < 3; i++) {
            System.gc();
            Thread.sleep(50);
        }
        return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20;
    }

    static String voice(char c, int n) {
        char[] w = new char[n];
        java.util.Arrays.fill(w, c);
        return new String(w);
    }

    static String heard(RoomEdit e) {
        org.json.JSONObject t = e.doc().json.optJSONObject("take");
        return t == null ? "none" : t.optJSONObject("voice").optString("wav").substring(0, 1) + t.optJSONObject("voice").optString("wav").length();
    }

    /** A take that talks carries its voice in the file, megabytes of it: the steps after it share one copy, and Undo still brings each voice back. */
    static void talking(String text) throws Exception {
        final int n = 3_000_000;                                    // (about 45 seconds; two minutes are 7.7 million)
        CharacterDoc d = CharacterDoc.parse(text);
        RoomEdit e = new RoomEdit(d, doc -> { });
        e.reset(d);
        final String[] id = {firstArt(e.doc())};
        final String own = heard(e);                                // (the sample has a short take of its own)
        e.apply("Record", doc -> doc.json.put("take", new org.json.JSONObject().put("n", 5).put("voice", new org.json.JSONObject().put("wav", voice('A', n)))));
        long before = used();
        for (int i = 0; i < 12; i++) {
            final int k = i;
            e.apply("Move " + i, doc -> doc.find(id[0]).json.put("x", 1000 + k));
        }
        long more = used() - before;
        ok(more < 20, "twelve small steps on a character that talks keep no copies of its voice: " + more + " MB more");
        e.apply("Record again", doc -> doc.json.put("take", new org.json.JSONObject().put("n", 6).put("voice", new org.json.JSONObject().put("wav", voice('B', n)))));
        e.apply("Clear the take", doc -> doc.json.remove("take"));
        ok("none".equals(heard(e)), "cleared: no voice");
        e.undo();
        ok(("B" + n).equals(heard(e)), "Undo brings the second voice back whole: " + heard(e));
        e.undo();
        ok(("A" + n).equals(heard(e)), "and once more the first: " + heard(e));
        for (int i = 0; i < 12; i++) e.undo();
        ok(("A" + n).equals(heard(e)) && e.doc().find(id[0]).json.optInt("x") < 1000, "the small steps go back, the voice stays");
        e.undo();
        ok(own.equals(heard(e)) && e.undoName() == null, "back to before the recording: " + heard(e) + ", Undo " + e.undoName());
        for (int i = 0; i < 14; i++) e.redo();
        ok(("B" + n).equals(heard(e)) && "Record again".equals(e.undoName()), "Redo to the second voice: " + heard(e));
        // recorded over and over: the oldest steps go before the phone runs out of memory, the newest always stay
        long start = used();
        for (int i = 0; i < 30; i++) {
            final char c = (char) ('a' + i % 26);
            e.apply("Record " + i, doc -> doc.json.put("take", new org.json.JSONObject().put("n", 5).put("voice", new org.json.JSONObject().put("wav", voice(c, n)))));
        }
        long all = used() - start;
        ok(all < 70, "thirty recordings one over another stay bounded: " + all + " MB");
        e.undo();
        ok(("c" + n).equals(heard(e)), "and Undo still goes back one recording: " + heard(e));
    }

    public static void main(String[] a) throws Exception {
        String text = new String(Files.readAllBytes(new File("tasks/avatar/format-tests/v2-crest-hidden.character.json").toPath()), StandardCharsets.UTF_8);
        CharacterDoc d = CharacterDoc.parse(text);
        final int[] heard = {0};
        RoomEdit e = new RoomEdit(d, doc -> heard[0]++);
        e.reset(d);
        String x = firstArt(e.doc());
        final String[] ids = new String[2];
        e.doc().walk((n, depth, p) -> {
            if ("art".equals(n.type)) {
                if (ids[0] == null) ids[0] = n.id;
                else if (ids[1] == null) ids[1] = n.id;
            }
        });
        ok(e.undoName() == null && e.redoName() == null, "a fresh character has nothing to undo or redo");
        ok(e.apply("Hide A", doc -> doc.find(ids[0]).json.put("hidden", true)), "a step is accepted");
        ok(hidden(e, ids[0]), "the step changed the character");
        ok("Hide A".equals(e.undoName()), "Undo is named for the step");
        ok(e.apply("Hide B", doc -> doc.find(ids[1]).json.put("hidden", true)), "a second step is accepted");
        ok(e.undo(), "undo works");
        ok(hidden(e, ids[0]) && !hidden(e, ids[1]), "one press of Undo takes back exactly one step");
        ok("Hide B".equals(e.redoName()), "Redo is named for the step taken back");
        ok(e.redo() && hidden(e, ids[1]), "redo puts the step back");
        e.undo();
        ok(e.apply("Show A", doc -> doc.find(ids[0]).json.remove("hidden")), "a new step after an undo is accepted");
        ok(e.redoName() == null, "a new step clears what could be redone");
        int before = heard[0];
        String undoBefore = e.undoName();
        boolean refused = e.apply("Break", doc -> { throw new JSONException("no"); });
        ok(!refused, "a step that fails is refused");
        ok(e.undoName().equals(undoBefore) && heard[0] == before, "a refused step adds no undo step and tells nobody");
        ok(!hidden(e, ids[0]), "a refused step leaves the character as it was");
        e.undo();
        e.undo();
        ok(!e.undo(), "undo with nothing left says no");
        ok(!hidden(e, ids[0]) && !hidden(e, ids[1]), "all the way back is the file as opened");
        // a take is part of a step: recording a pass is one undo step, and undo puts the old take back
        int oldN = e.doc().json.getJSONObject("take").getInt("n");
        ok(e.apply("Record a pass", doc -> doc.json.put("take", new org.json.JSONObject().put("fps", 30).put("n", 5).put("ch", new org.json.JSONObject()))), "a pass is a step");
        ok(e.doc().json.getJSONObject("take").getInt("n") == 5, "the new take is in the file after the step");
        ok(e.undo() && e.doc().json.getJSONObject("take").getInt("n") == oldN, "undo puts the old take back");
        ok(e.redo() && e.doc().json.getJSONObject("take").getInt("n") == 5, "redo puts the new take back");
        ok(e.apply("Throw the take away", doc -> doc.json.remove("take")) && !e.doc().json.has("take"), "throwing a take away is a step");
        ok(e.undo() && e.doc().json.has("take"), "and undo brings it back");
        // what lives beside the tree is part of a step too (the face session, 11-28: an undone face pin left its record behind,
        // and an undone setting stayed): the settings, the face pins, the stances; never the pictures
        boolean blinksBefore = e.doc().json.optJSONObject("settings") == null || e.doc().json.optJSONObject("settings").optBoolean("blinkAuto", true);
        ok(e.apply("Blinks off", doc -> { org.json.JSONObject st = doc.json.optJSONObject("settings"); if (st == null) { st = new org.json.JSONObject(); doc.json.put("settings", st); } st.put("blinkAuto", false); }), "a setting is a step");
        ok(e.undo() && (e.doc().json.optJSONObject("settings") == null || e.doc().json.optJSONObject("settings").optBoolean("blinkAuto", true)) == blinksBefore, "undo puts the setting back");
        ok(e.apply("Add a face pin", doc -> doc.json.put("facePins", new org.json.JSONArray().put(new org.json.JSONObject().put("id", "fp1").put("point", 61)))), "a face pin is a step");
        ok(e.undo() && !e.doc().json.has("facePins"), "undo takes its record away");
        ok(e.redo() && e.doc().json.optJSONArray("facePins") != null && e.doc().json.optJSONArray("facePins").length() == 1, "redo puts it back");
        Object pics = e.doc().json.opt("pictures");
        e.undo();
        ok(e.doc().json.opt("pictures") == pics, "the pictures are never copied or swapped by a step");
        // a step that changes nothing is not an undo step (a chip already on, a slider let go where it was)
        {
            RoomEdit e2 = new RoomEdit(CharacterDoc.parse(text), doc -> {
            });
            e2.apply("Nothing", doc -> {
            });
            ok(e2.undoName() == null, "a step that changed nothing leaves nothing to undo");
        }
        // the saved point (the auditor, 12-06): undoing back to what the file holds leaves the unsaved dot out.
        // The room's dot is lit exactly when !atSaved() after a step; FAULT=alwayslit is the old room (any step lit it).
        {
            boolean old = "alwayslit".equals(System.getProperty("fault"));
            final String[] ids3 = new String[2];
            final boolean[] oldLit = {false};                                // the old room: every change after opening lit it, a save put it out
            RoomEdit e3 = new RoomEdit(CharacterDoc.parse(text), doc -> oldLit[0] = true);
            e3.reset(CharacterDoc.parse(text));
            e3.markSaved();
            oldLit[0] = false;
            e3.doc().walk((n, depth, p) -> {
                if ("art".equals(n.type)) {
                    if (ids3[0] == null) ids3[0] = n.id;
                    else if (ids3[1] == null) ids3[1] = n.id;
                }
            });
            java.util.function.BooleanSupplier lit = () -> old ? oldLit[0] : !e3.atSaved();
            ok(!lit.getAsBoolean(), "saved point: just opened, the dot is out");
            e3.apply("Hide A", doc -> doc.find(ids3[0]).json.put("hidden", true));
            ok(lit.getAsBoolean(), "saved point: a step lights the dot");
            e3.undo();
            ok(!lit.getAsBoolean(), "saved point: undo back to the file as opened puts the dot out");
            e3.redo();
            ok(lit.getAsBoolean(), "saved point: redo lights it again");
            e3.markSaved();                                                  // the autosave finished here
            oldLit[0] = false;
            ok(!lit.getAsBoolean(), "saved point: after a save the dot is out");
            e3.apply("Hide B", doc -> doc.find(ids3[1]).json.put("hidden", true));
            e3.undo();
            ok(!lit.getAsBoolean(), "saved point: undo back to the last save puts the dot out");
            e3.undo();
            ok(lit.getAsBoolean(), "saved point: undo past the last save lights it (the file holds Hide A)");
            e3.apply("Hide B", doc -> doc.find(ids3[1]).json.put("hidden", true));
            ok(lit.getAsBoolean(), "saved point: a new step after undoing past the save never finds the save again");
            e3.undo();
            ok(lit.getAsBoolean(), "saved point: (still lit: the saved state was replaced, not reachable)");
            // a character never changed (Topps as shipped): every step undone is that character again, the faint dot,
            // even after an autosave kept a change in between (the old room left it purple, "saved")
            final boolean[] changed5 = {false};                              // the old room: faint until the first change, never again
            RoomEdit e5 = new RoomEdit(CharacterDoc.parse(text), doc -> changed5[0] = true);
            e5.reset(CharacterDoc.parse(text));
            e5.markSaved();
            changed5[0] = false;
            java.util.function.BooleanSupplier faint = () -> old ? !changed5[0] : e5.atOpen();
            ok(faint.getAsBoolean(), "as opened: the faint dot");
            e5.apply("Hide A", doc -> doc.find(ids3[0]).json.put("hidden", true));
            e5.markSaved();                                                  // the autosave kept Hide A
            ok(!faint.getAsBoolean(), "as opened: a kept change is not faint");
            e5.undo();
            ok(faint.getAsBoolean() && !e5.atSaved(), "as opened: every step undone is faint again (and the file is put back)");
            e5.redo();
            ok(!faint.getAsBoolean() && e5.atSaved(), "as opened: redo is the kept change again");
            RoomEdit e4 = new RoomEdit(CharacterDoc.parse(text), doc -> {
            });
            e4.reset(CharacterDoc.parse(text));
            e4.markUnsaved();                                                // opened with changes the file does not hold
            ok(!e4.atSaved(), "saved point: a character opened unsaved is never at the saved point");
            // whose step it is ("undo that" said to Joybot asks before it takes the person's)
            RoomEdit e6 = new RoomEdit(CharacterDoc.parse(text), doc -> {
            });
            e6.reset(CharacterDoc.parse(text));
            e6.asJoybot(() -> e6.apply("Joybot: hide A", doc -> doc.find(ids3[0]).json.put("hidden", true)));
            ok(e6.byJoybot(false) && !e6.byJoybot(true), "whose: Joybot's step is his");
            e6.apply("Hide B", doc -> doc.find(ids3[1]).json.put("hidden", true));
            Object mine = e6.top(false);
            ok(!e6.byJoybot(false) && mine != null, "whose: the person's next step is theirs");
            e6.undo();
            ok(e6.byJoybot(false) && !e6.byJoybot(true) && e6.top(true) == mine, "whose: undone and to be redone, each keeps its maker");
        }
        talking(text);
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
