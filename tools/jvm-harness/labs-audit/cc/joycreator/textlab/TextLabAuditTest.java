package cc.joycreator.textlab;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;

/**
 * Codex audit 11-15, TextLab: typing in the room's undo (LAB-06), the unsaved-work draft and its undo steps
 * (KNOWN-LAB-01) and the export's stop on its last step (LAB-04), with the REAL TlUndo, TlDraft and StopStream.
 * Run by tools/jvm-harness/run-labs-audit.sh.
 */
public final class TextLabAuditTest {

    private static int pass, fail;

    public static void main(String[] a) throws Exception {
        typingIsOneStep();
        typingForgetsRedo();
        aDraftKeepsEverything();
        badDraftsAreRefused();
        aFullPhoneKeepsWhatFits();
        stopEndsTheCopy();
        aChangeOfNothingCostsNoPress();
        aRoomTakesAwayOnlyItsOwnDraft();
        aDraftThatWentAwayIsWrittenAgain();
        joybotKeepsUnsavedWork();
        joybotsChangeAfterAPickHasItsUndo();
        everyScreenWithPopUpsHasAThemeThatCanDrawThem();
        aSaveOverYourOwnLookKeepsTheFilesName();
        undoBackToWhatWasSavedLooksSaved();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ---- T19 follow-up: a room and its own draft --------------------------------------------------

    static void aRoomTakesAwayOnlyItsOwnDraft() throws Exception {
        File f = new File(Files.createTempDirectory("tldraft2").toFile(), "textlab/draft.json");
        String older = TlDraft.keep(f, "{\"mine\":1}", null);
        // TlDraft moves the new file onto the old one. Android and Linux replace it; Windows' renameTo refuses.
        if (File.separatorChar == '\\') TlDraft.delete(f);
        TlDraft.keep(f, "{\"other\":2}", null);          // a second room, opened over the first, keeps its own
        TlDraft.drop(f, older);                            // the first room has nothing unsaved any more
        check("a room does not take away another room's unsaved work", f.isFile());
        TlDraft.drop(f, null);                             // a clean room that never wrote a draft
        check("a room that wrote nothing takes nothing away", f.isFile());
        TlDraft.drop(f, "{\"other\":2}");
        check("a room takes its own draft away", !f.isFile());
    }

    static void aDraftThatWentAwayIsWrittenAgain() throws Exception {
        File f = new File(Files.createTempDirectory("tldraft3").toFile(), "textlab/draft.json");
        String mine = TlDraft.keep(f, "{\"a\":1}", null);
        TlDraft.delete(f);                                  // another room let it go
        TlDraft.keep(f, "{\"a\":1}", mine);               // this one goes out of sight again, unchanged
        check("unchanged unsaved work is written again when its file is gone", f.isFile());
    }

    // ---- T9: Joybot ------------------------------------------------------------------------------

    static void joybotKeepsUnsavedWork() {
        check("Joybot may not swap a look with unsaved changes", TlJoybotStep.pickWouldLose(true, false, false));
        check("unless the person said to drop them", !TlJoybotStep.pickWouldLose(true, false, true));
        check("a saved look is free to swap", !TlJoybotStep.pickWouldLose(false, false, false));
        check("a title's look swaps as tapping a chip does", !TlJoybotStep.pickWouldLose(true, true, false));
    }

    static void joybotsChangeAfterAPickHasItsUndo() {
        TlJoybotStep s = new TlJoybotStep();
        check("the first change of a request makes its step", s.first("a"));
        check("the next joins it", !s.first("a"));
        s.lookReplaced();                                   // the same request picks another look: undo starts empty
        check("a change after a pick makes a step again", s.first("a"));
        check("a change with no request makes none here", !s.first(null));
    }

    // ---- T11: opening a .joypack -----------------------------------------------------------------

    /** The pop-up kit is a Material dialog: a screen with a plain Android theme crashes as it builds one. */
    static void everyScreenWithPopUpsHasAThemeThatCanDrawThem() throws Exception {
        String manifest = new String(Files.readAllBytes(new File("app/src/main/AndroidManifest.xml").toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<activity\\s[^>]*>").matcher(manifest);
        java.util.List<String> bad = new java.util.ArrayList<>();
        int seen = 0;
        while (m.find()) {
            String tag = m.group();
            java.util.regex.Matcher name = java.util.regex.Pattern.compile("android:name=\"([^\"]+)\"").matcher(tag);
            if (!name.find()) continue;
            String n = name.group(1);
            String path = "app/src/main/java/" + (n.startsWith(".") ? "com/fadcam" + n.replace('.', '/') : n.replace('.', '/'));
            File src = new File(path + ".java");
            if (!src.isFile()) src = new File(path + ".kt");
            if (!src.isFile()) continue;
            seen++;
            String code = new String(Files.readAllBytes(src.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            boolean popUps = code.contains("StudioDialog.") || code.contains("JoyDialogBuilder")
                    || code.contains("MaterialAlertDialogBuilder(this") || code.contains("TlSheet.");
            if (popUps && tag.contains("android:theme=\"@android:style/")) bad.add(n);
        }
        check("the manifest's screens were read (" + seen + ")", seen > 20);
        check("no screen with pop-ups has a plain Android theme " + bad, bad.isEmpty());
    }

    // ---- LAB-06 -----------------------------------------------------------------------------------

    static void typingIsOneStep() {
        TlUndo u = new TlUndo();
        String look = "{\"id\":\"dust\"}";
        u.typed(look, "TEXT", "Words");    // T -> TEXTH (first letter)
        u.typed(look, "TEXTH", "Words");
        u.typed(look, "TEXTHI", "Words");
        check("typing is an undo step", u.canUndo());
        TlUndo.Step s = u.undo(look, "TEXTHIS");
        check("one press takes back the whole run", s != null && "TEXT".equals(s.words) && !u.canUndo());
        TlUndo.Step r = u.redo(look, "TEXT");
        check("and redo brings the run back", r != null && "TEXTHIS".equals(r.words));

        TlUndo v = new TlUndo();
        v.typed(look, "A", "Words");
        v.endTyping();                      // left the box
        v.typed(look, "AB", "Words");
        check("leaving the box ends a run", v.undo(look, "ABC") != null && v.canUndo());
    }

    static void typingForgetsRedo() {
        TlUndo u = new TlUndo();
        u.before("{\"k\":1}", "HOT", "Shine");   // a slider moved
        TlUndo.Step s = u.undo("{\"k\":2}", "HOT");
        check("undo of the slider", s != null && u.canRedo());
        u.typed("{\"k\":1}", "HOT", "Words");    // then the person types
        check("typing forgets the old redo (it would put the old words back)", !u.canRedo());
        TlUndo.Step t = u.undo("{\"k\":1}", "HOTTER");
        check("and the typing is what Undo takes back", t != null && "HOT".equals(t.words));
    }

    // ---- KNOWN-LAB-01 -----------------------------------------------------------------------------

    static void aDraftKeepsEverything() throws Exception {
        TlUndo u = new TlUndo();
        u.before("{\"s\":1}", "ONE", "Shine");
        u.before("{\"s\":2}", "ONE", "Colour");
        u.undo("{\"s\":3}", "ONE");               // one step ahead, two back... now one back, one ahead
        TlDraft d = new TlDraft("{\"s\":2,\"name\":\"Dust\"}", "ONE MORE", "{\"s\":1}", "ONE",
                "folder:Supplies/Looks/Dust.text.json", "Dust", u.save());
        File f = new File(Files.createTempDirectory("tldraft").toFile(), "textlab/draft.json");
        TlDraft.write(f, d.toJson());
        TlDraft back = TlDraft.read(f);
        check("the draft reads back", back != null);
        if (back == null) return;
        check("its look, words and saved state", back.look.equals(d.look) && back.words.equals("ONE MORE")
                && back.savedLook.equals("{\"s\":1}") && back.savedWords.equals("ONE"));
        check("the look it was editing", "folder:Supplies/Looks/Dust.text.json".equals(back.key) && "Dust".equals(back.name));
        TlUndo w = new TlUndo();
        w.load(back.undo);
        check("its undo and redo steps", w.canUndo() && w.canRedo() && "Shine".equals(w.undoWhat()) && "Colour".equals(w.redoWhat()));
        TlUndo.Step s = w.undo("{\"s\":2}", "ONE MORE");
        check("the undo step is the same one", s != null && "{\"s\":1}".equals(s.look) && !w.canUndo());
        TlDraft.delete(f);
        check("deleted when no longer needed", TlDraft.read(f) == null);
    }

    static void badDraftsAreRefused() {
        check("nothing", TlDraft.parse(null) == null && TlDraft.parse("") == null);
        check("not JSON", TlDraft.parse("draft") == null);
        check("a later version", TlDraft.parse("{\"version\":2,\"look\":\"{}\"}") == null);
        check("a look that does not read", TlDraft.parse("{\"version\":1,\"look\":\"not a look\"}") == null);
        check("a good one", TlDraft.parse("{\"version\":1,\"look\":\"{}\",\"words\":\"HI\"}") != null);
    }

    /** Room for {@code left} bytes in one file, then the phone is full. */
    private static com.fadcam.joyfolder.WholeFile.Opener room(int left) {
        return f -> {
            final java.io.OutputStream o = new java.io.FileOutputStream(f);
            return new java.io.OutputStream() {
                int n = left;
                @Override public void write(int b) throws java.io.IOException { write(new byte[]{(byte) b}, 0, 1); }
                @Override public void write(byte[] b, int off, int len) throws java.io.IOException {
                    o.write(b, off, Math.min(n, len));
                    n -= len;
                    if (n < 0) throw new java.io.IOException("write failed: ENOSPC (No space left on device)");
                }
                @Override public void close() throws java.io.IOException { o.close(); }
            };
        };
    }

    // ---- 12-25: a full phone ----------------------------------------------------------------------

    static void aFullPhoneKeepsWhatFits() throws Exception {
        File dir = new File(Files.createTempDirectory("tldraft4").toFile(), "textlab"), f = new File(dir, "draft.json");
        String before = TlDraft.keep(f, new TlDraft("{\"s\":1}", "BEFORE", "{}", "", null, "Dust", new TlUndo().save()).toJson(), null);
        TlUndo u = new TlUndo();
        for (int i = 0; i < 60; i++) u.before("{\"s\":" + i + ",\"long\":\"" + "x".repeat(400) + "\"}", "W" + i, "Shine");
        String now = new TlDraft("{\"s\":2}", "NOW", "{}", "", "folder:a", "Dust", u.save()).toJson();
        String kept = null;
        try { kept = TlDraft.keep(f, now, before, room(4000)); } catch (java.io.IOException e) { /* nothing was kept */ }
        TlDraft back = TlDraft.read(f);
        check("no room for the Undo steps: the look and the words are kept", back != null && "NOW".equals(back.words) && "{\"s\":2}".equals(back.look) && "folder:a".equals(back.key));
        TlUndo w = new TlUndo();
        if (back != null) w.load(back.undo);
        check("and Undo is only empty, not broken", back != null && !w.canUndo());
        check("the room knows what it wrote, so it can take it away again", kept != null && back != null && kept.equals(back.source));
        boolean said = false;
        try { TlDraft.keep(f, now, null, room(20)); } catch (java.io.IOException e) { said = com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e); }
        check("no room at all: said as that", said);
        check("the draft that was there stays", TlDraft.read(f) != null);
        check("and no half file is left", dir.list().length == 1);
        TlDraft.keep(f, now, kept);
        back = TlDraft.read(f);
        w = new TlUndo();
        if (back != null) w.load(back.undo);
        check("room again: the Undo steps are kept too", w.canUndo());
        // a draft cut off halfway is no draft, wherever it is cut
        int opened = 0;
        for (int i = 0; i < now.length(); i += 97) if (TlDraft.parse(now.substring(0, i)) != null) opened++;
        check("a draft cut off anywhere is never taken for whole (" + opened + ")", opened == 0);
    }

    // ---- LAB-04 -----------------------------------------------------------------------------------

    static void stopEndsTheCopy() throws Exception {
        boolean[] stop = {false};
        InputStream in = new StopStream(new ByteArrayInputStream(new byte[1 << 20]), () -> stop[0]);
        byte[] buf = new byte[4096];
        int got = in.read(buf);
        check("reads while not stopped", got > 0);
        stop[0] = true;
        boolean stopped = false;
        try {
            in.read(buf);
        } catch (ExportStopped s) {
            stopped = true;
        }
        check("Stop ends the copy at the next piece", stopped);
    }

    // ---- 11-24 undo sweep: a slider tapped without moving, a colour dialog closed unchanged ----

    static void aChangeOfNothingCostsNoPress() {
        TlUndo u = new TlUndo();
        u.before("{\"a\":1}", "HI", "Size");
        u.settledAt("{\"a\":2}", "HI");                        // a real change: the step stays
        check("a real change keeps its step", u.canUndo());
        u.before("{\"a\":2}", "HI", "Glow");
        u.settledAt("{\"a\":2}", "HI");                        // touched, not moved: dropped
        TlUndo.Step s = u.undo("{\"a\":2}", "HI");
        check("a change of nothing is not a step: one Undo goes back past the real change",
                s != null && s.look.equals("{\"a\":1}") && !u.canUndo());
        TlUndo t = new TlUndo();
        t.typed("{}", "H", "Words");
        t.settledAt("{}", "H");                                // never drops a typing run
        check("a typing run is never dropped by settling", t.canUndo());
    }

    // ---- found on the Note 9, 12-05: the old name came back after Save as / Rename ------------------

    static void aSaveOverYourOwnLookKeepsTheFilesName() throws Exception {
        // the room still holds the look it was copied from; the file is the person's new one
        org.json.JSONObject room = new org.json.JSONObject("{\"name\":\"Blaze\",\"replaces\":\"blaze\",\"glow\":2}");
        org.json.JSONObject file = new org.json.JSONObject("{\"name\":\"TEST Finish Look\",\"from\":\"blaze\",\"glow\":1}");
        TlLookIdentity.keep(room, file);
        check("a save over your own look keeps its name", "TEST Finish Look".equals(room.optString("name")));
        check("a Save-as copy never becomes a stand-in for a built-in", !room.has("replaces"));
        check("and remembers what it was made from", "blaze".equals(room.optString("from")));
        check("while the edit itself stays", room.optInt("glow") == 2);
    }

    static void undoBackToWhatWasSavedLooksSaved() throws Exception {
        String before = "{\"name\":\"Old name\",\"glow\":1}";
        org.json.JSONObject renamedFile = new org.json.JSONObject("{\"name\":\"New name\",\"glow\":1}");
        org.json.JSONObject saved = new org.json.JSONObject(before), undone = new org.json.JSONObject(before);
        TlLookIdentity.keep(saved, renamedFile);
        TlLookIdentity.keep(undone, renamedFile);
        check("Undo after a rename keeps the new name", "New name".equals(undone.optString("name")));
        check("and undoing back to what was saved counts as saved", saved.toString().equals(undone.toString()));
    }

    static void check(String what, boolean ok) {
        if (ok) pass++;
        else fail++;
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
    }
}
