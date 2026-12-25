package com.fadcam.ui.faditor;

import android.app.Activity;
import android.view.View;

import com.fadcam.ui.dialogkit.JoyBanner;

/**
 * Studio's "this is a large file, so it's linked": its button still opens Joybot, and it waits for
 * "Added": it used to come up behind the question "Transcribe this video?", and "Added" then took its place unread (12-25).
 */
public class LargeFileNoteTest {
    static int fails;

    static void check(String what, boolean ok) {
        if (!ok) fails++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    static java.util.Set<String> links(String... l) {
        return new java.util.HashSet<>(java.util.Arrays.asList(l));
    }

    /** A method of the source, to the brace that closes it at its own depth ("" when it is not there). */
    static String body(String s, String name) {
        int at = s.indexOf("private " + name);
        int end = at < 0 ? -1 : s.indexOf("\n    }\n", at);
        return end < 0 ? "" : s.substring(at, end);
    }

    public static void main(String[] args) throws Exception {
        View root = new View(), bot = new View();
        View[] there = {null};
        LargeFileNote.show(new Activity(), root, "This is a large file", () -> there[0]);
        check("it waits until \"Added\" has been read (one banner at a time)", JoyBanner.press == null && root.after >= JoyBanner.LONG_MS);
        root.later.run();
        check("it says its words", "This is a large file".contentEquals(JoyBanner.words));
        check("it is a long one", JoyBanner.stays == JoyBanner.LONG_MS);
        check("its button is Ask Joybot", "Ask Joybot".contentEquals(JoyBanner.button));
        check("Joybot is not tapped by the banner itself", bot.taps == 0);
        there[0] = bot;                           // his button is looked for when it is wanted
        JoyBanner.press.run();
        check("the button taps Joybot", bot.taps == 1);
        JoyBanner.press.run();
        check("a second tap as it fades does not tap him again", bot.taps == 1);
        there[0] = null;
        LargeFileNote.show(new Activity(), root, "x", () -> there[0]);
        root.later.run();
        JoyBanner.press.run();
        check("no Joybot on the screen: nothing happens", bot.taps == 1);
        for (int how = 0; how < 2; how++) {
            Activity left = new Activity();
            JoyBanner.press = null;
            LargeFileNote.show(left, root, "x", () -> bot);
            left.finishing = how == 0;
            left.destroyed = how == 1;
            root.later.run();
            check("Studio " + (how == 0 ? "left" : "gone") + " before it is due: no banner", JoyBanner.press == null);
        }
        JoyBanner.press = null;
        LargeFileNote.show(new Activity(), root, "x", () -> bot);
        root.window = View.GONE;                  // Home, right after "Added"
        Runnable due = root.later;
        root.later = null;
        due.run();
        check("another app in front when it is due: nobody would see it, so it is not said", JoyBanner.press == null && root.later != null);
        root.window = View.VISIBLE;
        if (root.later != null) root.later.run();
        check("and it is said once Studio is in front again", JoyBanner.press != null);
        LargeFileNote note = new LargeFileNote();        check("nothing large was taken in: no note, and the project is not looked through", note.added(() -> { throw new AssertionError("looked"); }) < 0);
        note.hold("content://a", 30);
        check("the film was not added after all: no note", note.added(() -> links("content://other")) < 0);
        check("it is in the film now: the note, with its size", note.added(() -> links("content://other", "content://a")) == 30);
        check("and only once", note.added(() -> links("content://a")) < 0);
        note.hold("content://a", 30);
        note.hold("content://b", 50);
        note.hold("content://c", 40);
        check("three added at once: one note, for the largest", note.added(() -> links("content://a", "content://b", "content://c")) == 50);
        check("and none after it", note.added(() -> links("content://a", "content://b", "content://c")) < 0);
        note.hold("content://a", 30);
        note.hold("content://b", 50);
        check("of two, one still being read: a note for the one that is in", note.added(() -> links("content://a")) == 30);
        check("and for the other when it is in", note.added(() -> links("content://a", "content://b")) == 50);

        // How Studio calls it: taking a film in only holds the note; each place that says "Added" lets it go.
        String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), java.nio.charset.StandardCharsets.UTF_8);
        check("Studio: taking a film in shows no note", !body(s, "void noteLargeLinked(").contains("LargeFileNote.show"));
        check("Studio: a film left before its note counts as unsaid the next time Studio opens (what was said is kept by each Studio)",
                s.contains("private final java.util.Set<String> largeWarned =") && s.contains("private final LargeFileNote largeNote ="));
        check("Studio: the note is shown in one place", s.split("LargeFileNote\\.show\\(", -1).length == 2
                && body(s, "void largeFilmAdded(").contains("LargeFileNote.show("));
        check("Studio: \"Added\", with or without the question before it", body(s, "void toastInsertedWhere(").contains("largeFilmAdded()")
                && !s.contains("maybeShowTranscribePrompt(null)"));
        for (String how : new String[]{"void insertAssetAtPlayhead(", "void saySongAdded(", "void onOverlayVideoPicked(", "void startSharedProject(",
                "void applyRelink("}) check("Studio: " + how + "...) lets it go", body(s, how).contains("largeFilmAdded()"));
        check("Studio: dropped on the timeline, the question comes after \"Added\"", body(s, "void insertAssetAtIndex(").contains("maybeShowTranscribePrompt(this::largeFilmAdded)"));
        int pair = s.indexOf("R.string.studio_toast_linked_pair_added");
        check("Studio: a linked pair lets it go", pair > 0 && s.substring(pair, pair + 200).contains("largeFilmAdded()"));
        System.out.println(fails == 0 ? "LargeFileNoteTest: all passed" : "LargeFileNoteTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
