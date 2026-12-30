package com.fadcam.ui.faditor.ai.actions;

import com.fadcam.ui.faditor.ai.joybot.his.UndoAsk;
import com.fadcam.ui.faditor.ai.joybot.his.WhoseStep;

/**
 * Joybot's "undo that" where his changes and the person's share one list: his goes at once, by name; the person's is named and
 * asked about, and only a later yes takes it, for that one step. And whose the newest step of a drawing is.
 * Run: bash tools/jvm-harness/run-joybot-undoask.sh
 */
public class JoybotUndoAskTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else { fail++; System.out.println("FAIL " + what); }
    }

    /** A room with a list of steps. */
    static final class Room implements UndoAsk.Room<RuntimeException> {
        final java.util.ArrayDeque<String> steps = new java.util.ArrayDeque<>();
        @Override public String press(WhoseStep gate) {
            String s = steps.peekLast();
            if (s == null || !gate.may(s, s.startsWith("J "), s.substring(2))) return null;
            return steps.pollLast().substring(2);
        }
    }

    static String text(UndoAsk.Said s) { return s.words; }

    public static void main(String[] a) {
        Room r = new Room();
        ok(text(UndoAsk.press(false, "1", false, r)).contains("nothing to undo"), "an empty list says so");
        r.steps.add("P Height");
        r.steps.add("J Joybot: make it blue");
        UndoAsk.Said s = UndoAsk.press(false, "2", false, r);
        ok(s.changed && r.steps.size() == 1 && s.words.equals("Took back Joybot's change: “make it blue”."), "his own goes at once, by name: " + s.words);
        s = UndoAsk.press(false, "3", false, r);
        ok(s.asks && !s.changed && r.steps.size() == 1 && s.words.contains("“Height”"), "the person's is asked about: " + s.words);
        ok(s.words.equals(UndoAsk.takeWaiting()) && UndoAsk.takeWaiting() == null, "the chat gets the question, once");
        ok(UndoAsk.press(false, "3", true, r).asks && r.steps.size() == 1, "a yes in the same breath is no yes");
        ok(UndoAsk.press(false, "4", false, r).asks && r.steps.size() == 1, "without a yes it stays");
        r.steps.add("P Width");
        s = UndoAsk.press(false, "5", true, r);
        ok(s.asks && r.steps.size() == 2 && s.words.contains("Width"), "a yes to one step is not a yes to a newer one");
        s = UndoAsk.press(false, "6", true, r);
        ok(s.changed && r.steps.size() == 1 && s.words.equals("Took back your change: “Width”."), "a yes takes it: " + s.words);
        UndoAsk.press(false, "7", false, r);
        UndoAsk.agree();
        ok(UndoAsk.press(false, "7", false, r).changed && r.steps.isEmpty(), "the card's button takes it");
        r.steps.add("P Depth");
        ok(UndoAsk.press(false, "7", false, r).asks, "and the button counted once");
        UndoAsk.forget();
        UndoAsk.agree();
        ok(UndoAsk.press(false, "8", false, r).asks, "left alone is left alone: a late button press takes nothing");
        ok(UndoAsk.press(true, "9", false, r).changed, "Redo never asks");
        r.steps.add("P ");
        ok(UndoAsk.press(false, "10", false, r).words.contains("can't be sure"), "a step with no name is not called theirs for certain");

        s = UndoAsk.press(false, "11", false, gate -> gate.may("x", null, "3 lines on Sky") ? "3 lines on Sky" : null);
        ok(s.asks && s.words.contains("“3 lines on Sky”") && s.words.contains("can't be sure") && !s.words.contains("yours, not mine"), "whose it is unknown: named, and not called theirs: " + s.words);
        s = UndoAsk.press(false, "12", true, gate -> gate.may("x", null, "3 lines on Sky") ? "3 lines on Sky" : null);
        ok(s.words.equals("Took back the last change: “3 lines on Sky”."), "and taken back as such: " + s.words);

        // a room that has the step but can't take it back (a full Story Board) says why, not that there is nothing
        String full = "The board is full.";
        s = UndoAsk.press(false, "13", false, gate -> { gate.may("y", true, "Taken off"); return null; }, full);
        ok(!s.changed && !s.asks && s.words.equals(full), "his own step, refused: " + s.words);
        s = UndoAsk.press(false, "14", false, gate -> { gate.may("z", false, "Taken off"); return null; }, full);
        ok(s.asks && s.words.contains("yours"), "the person's is still asked about first: " + s.words);
        s = UndoAsk.press(false, "15", true, gate -> { gate.may("z", false, "Taken off"); return null; }, full);
        ok(!s.changed && !s.asks && s.words.equals(full), "and after their yes, refused: " + s.words);
        ok(UndoAsk.press(false, "16", false, gate -> null, full).words.contains("nothing to undo"), "an empty list still says there is nothing");
        ok(UndoAsk.press(true, "17", false, gate -> null, full).words.contains("nothing to put back"), "for a Redo too");

        // whose the newest step of a drawing is
        final String[] d = {"5:1", "L1,|B|n1=0", "Undo available\n", "Guides: none."};   // paint, list, undo, guides
        JoyBrushMine m = new JoyBrushMine(new JoyBrushMine.Drawing() {
            @Override public String revision() { return "Cat\n" + d[0] + "\n" + d[1]; }
            @Override public String words() { return "In hand: Pencil ★\n" + d[2] + d[3]; }
        });
        ok(m.any() && !m.newest(), "a drawing just opened: nothing in it is surely his");
        m.paint(() -> { d[0] = "5:2"; return ""; });
        ok(m.newest(), "his stroke is his");
        d[1] = "L1,|B|n1=1";
        ok(m.newest(), "picking a layer changes nothing about that");
        d[0] = "5:3";
        ok(!m.newest(), "the person draws after it: the newest is theirs");
        m.paint(() -> "nothing to do");
        ok(!m.newest(), "a request that changed nothing claims nothing");
        m.layers(() -> { d[3] = "Guides: none. (layer hidden)"; return ""; });
        ok(!m.newest(), "hiding a layer is no step, so the person's stroke under it stays theirs");
        m.layers(() -> { d[1] = "L1,2,|B|n1=1"; return ""; });
        ok(m.newest(), "a layer he adds is his");
        m.setup(() -> { d[3] = "Guides: radial 8."; return ""; });
        ok(m.newest(), "guides he sets are his");
        d[3] = "Guides: grid.";
        ok(!m.newest(), "guides the person sets after are theirs");

        ok(Boolean.FALSE.equals(m.whose(false, false)) && Boolean.TRUE.equals(m.whose(false, true)), "every step of his is marked: the rest are theirs");
        ok(Boolean.FALSE.equals(m.whose(true, false)), "for a Redo too");
        m.setup(() -> { d[3] = "Guides: radial 8."; return m.unmarked(""); });
        ok(Boolean.TRUE.equals(m.whose(false, false)) && m.whose(true, false) == null, "his guides are his; what a Redo brings back can't be told");
        d[0] = "5:9";
        ok(m.whose(false, false) == null, "after his guides, a step without a mark may be either's");

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
