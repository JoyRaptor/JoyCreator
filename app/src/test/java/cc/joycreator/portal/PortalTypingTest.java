package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Dictation and typing revised over and over: the computer gets exactly the phone's final sentence, once. */
public class PortalTypingTest {

    /** The other end: applies the events, keeps a cursor and a selection, and counts how often anything was typed. */
    private static final class Computer implements PortalTyper.Out {
        final StringBuilder field = new StringBuilder();
        final List<String> typed = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        int cursor, mark, full;
        private boolean shift;

        void has(String words) {
            field.append(words);
            cursor = mark = field.length();
        }

        private void replace(String with) {
            int lo = Math.min(cursor, mark), hi = Math.max(cursor, mark);
            field.replace(lo, hi, with);
            cursor = mark = lo + with.length();
        }

        /** Where the cursor is, shown as "|". */
        String at() {
            return field.substring(0, cursor) + "|" + field.substring(cursor);
        }

        @Override public String command(String json) {
            try {
                if (full > 0) {
                    full--;
                    return "{\"ok\":false,\"error\":\"That device is not keeping up.\"}";
                }
                JSONObject ev = new JSONObject(json).getJSONObject("args").getJSONArray("ev").getJSONObject(0);
                if ("text".equals(ev.getString("t"))) {
                    replace(ev.getString("s"));
                    typed.add(ev.getString("s"));
                } else if ("shift".equals(ev.getString("k"))) {
                    shift = ev.getBoolean("down");
                } else if (ev.getBoolean("down")) {
                    String k = ev.getString("k");
                    keys.add(k);
                    if ("backspace".equals(k)) {
                        if (cursor == mark && cursor > 0) {
                            List<String> l = TextSettler.letters(field.substring(0, cursor));
                            mark = cursor - l.get(l.size() - 1).length();
                        }
                        replace("");
                    } else if ("left".equals(k) || "right".equals(k)) {
                        boolean right = "right".equals(k);
                        if (!shift && cursor != mark) {
                            cursor = right ? Math.max(cursor, mark) : Math.min(cursor, mark);
                        } else if (right && cursor < field.length()) {
                            cursor += TextSettler.letters(field.substring(cursor)).get(0).length();
                        } else if (!right && cursor > 0) {
                            List<String> l = TextSettler.letters(field.substring(0, cursor));
                            cursor -= l.get(l.size() - 1).length();
                        }
                        if (!shift) mark = cursor;
                    }
                }
                return "{\"ok\":true}";
            } catch (JSONException e) {
                throw new AssertionError(e);
            }
        }
    }

    /** The phone's box, with a clock. */
    private static final class Phone {
        final TextSettler settler = new TextSettler();
        final Computer pc = new Computer();
        long now = 1000;

        void say(String text, boolean composing, long after) {
            wait_(after);
            settler.feed(text, composing, now);
        }

        /** Time passes, looked at every 100 ms as the app does. */
        void wait_(long ms) {
            for (long t = 0; t < ms; t += 100) {
                now += Math.min(100, ms - t);
                send(settler.poll(now));
            }
        }

        void send(TextSettler.Edit e) {
            if (e != null) assertEquals("", PortalTyper.send(pc, "pc", PortalTyper.events(e), n -> { }));
        }
    }

    @Test
    public void aStammeredSentenceRevisedADozenTimesArrivesOnce() {
        Phone p = new Phone();
        String[] guesses = {"I", "I I", "I I wan", "I want", "I want to to", "I want to go", "I want to go to the",
                "I want to go to the the", "I want to go to the store", "I want to go to the stair",
                "I want to go to the store to", "I want to go to the store today", "I want to go to the store today."};
        for (String g : guesses) p.say(g, true, 250);
        p.wait_(5000);                                       // still composing: a long breath sends nothing
        assertTrue(p.pc.typed.isEmpty());
        p.say("I want to go to the store today.", false, 100);
        p.wait_(3000);
        assertEquals("I want to go to the store today.", p.pc.field.toString());
        assertEquals(1, p.pc.typed.size());
        assertTrue(p.pc.keys.isEmpty());
    }

    @Test
    public void committedWordsDeletedAndReplacedBeforeThePauseNeverLeave() {
        Phone p = new Phone();
        p.say("meet me at for", false, 100);
        p.say("meet me at ", false, 300);                    // deleteSurroundingText
        p.say("meet me at four", false, 100);
        p.say("Meet me at four", false, 400);
        p.say("Meet me at 4.", false, 400);
        p.wait_(3000);
        assertEquals("Meet me at 4.", p.pc.field.toString());
        assertEquals(1, p.pc.typed.size());
        assertTrue(p.pc.keys.isEmpty());
    }

    @Test
    public void aCorrectionInTheMiddleAfterSendingReplacesExactlyThat() {
        Phone p = new Phone();
        p.pc.has("Dear all, ");                     // was there before
        p.say("The cat sat on the mat", false, 100);
        p.wait_(2000);
        p.say("The dog sat on the mat", false, 500);
        p.wait_(2000);
        assertEquals("Dear all, The dog sat on the mat", p.pc.field.toString());
        assertEquals("dog sat on the mat", p.pc.typed.get(1));
    }

    @Test
    public void autocorrectAndSwipeTyping() {
        Phone p = new Phone();
        p.say("t", true, 100);
        p.say("te", true, 100);
        p.say("teh", true, 100);
        p.say("the ", false, 100);                           // autocorrect on space
        p.say("the quick", true, 300);                       // swiped word, still changeable
        p.say("the quickly", true, 300);
        p.say("the quick ", false, 300);
        p.say("the quick brown", true, 500);
        p.say("the quick brown ", false, 200);
        p.wait_(2000);
        assertEquals("the quick brown ", p.pc.field.toString());
        assertEquals(1, p.pc.typed.size());
    }

    @Test
    public void emojiGoWholeAndAreTakenBackWithOnePress() {
        String family = "👨\u200D👩\u200D👧";
        Phone p = new Phone();
        p.say("hi " + family + "👍\uD83C\uDFFD", false, 100);
        p.wait_(2000);
        p.say("hi " + family + "👍\uD83C\uDFFF", false, 100);
        p.wait_(2000);
        assertEquals("hi " + family + "👍\uD83C\uDFFF", p.pc.field.toString());
        assertEquals(1, p.pc.keys.size());
        p.say("hi 🇬🇧", false, 100);
        p.wait_(2000);
        assertEquals("hi 🇬🇧", p.pc.field.toString());
        assertEquals(3, p.pc.keys.size());
    }

    @Test
    public void aCancelledDictationSendsNothing() {
        Phone p = new Phone();
        p.say("never", true, 100);
        p.say("never mind that", true, 600);
        p.say("", false, 200);
        p.wait_(3000);
        assertTrue(p.pc.typed.isEmpty());
        assertTrue(p.pc.keys.isEmpty());
    }

    @Test
    public void sendGoesAtOnceEvenWhileComposing() {
        Phone p = new Phone();
        p.say("hello", true, 100);
        p.send(p.settler.flush());
        assertEquals("hello", p.pc.field.toString());
        p.say("hello", false, 100);
        p.wait_(3000);
        assertEquals(1, p.pc.typed.size());
    }

    @Test
    public void onceLockedWhatWasSentIsNeverTouched() {
        Phone p = new Phone();
        p.say("one ", false, 100);
        p.wait_(2000);
        p.say("one two", true, 100);
        assertEquals("two", p.settler.lock());                // the program in front changed
        p.say("too", false, 100);
        p.wait_(2000);
        assertEquals("one too", p.pc.field.toString());
        assertTrue(p.pc.keys.isEmpty());
        p.wait_(TextSettler.FORGET_MS);
        assertTrue(p.settler.stale(p.now));
        assertEquals("", p.settler.lock());
        assertNull(p.settler.flush());
    }

    @Test
    public void afterAFailureNothingGoesUntilSendIsPressed() {
        Phone p = new Phone();
        p.settler.failed("again");
        p.wait_(5000);
        assertTrue(p.pc.typed.isEmpty());
        p.send(p.settler.flush());
        assertEquals("again", p.pc.field.toString());
    }

    @Test
    public void aFullLinkIsWaitedForAndNothingIsSkippedOrDoubled() {
        Phone p = new Phone();
        p.pc.full = 5;
        p.say("abc", false, 100);
        p.wait_(2000);
        assertEquals("abc", p.pc.field.toString());
    }

    // ---------------------------------------------------------------- the space bar as a cursor

    private static final String LEAD = "          ", TAIL = "\n\n\n\n\n\n\n\n\n\n";

    /** A padded box with a cursor, changed the ways keyboards change it. */
    private static final class Keyboard {
        final Phone p = new Phone();
        final StringBuilder box = new StringBuilder();
        int from, to;

        Keyboard(String there) {
            p.settler.pad(LEAD, TAIL);
            box.append(LEAD).append(TAIL);
            from = to = LEAD.length();
            p.pc.has(there);
        }

        private void tell(boolean composing, long after) {
            p.wait_(after);
            p.settler.feed(box.toString(), from, to, composing, p.now);
        }

        void type(String words, boolean composing, long after) {
            int lo = Math.min(from, to), hi = Math.max(from, to);
            box.replace(lo, hi, words);
            from = to = lo + words.length();
            tell(composing, after);
        }

        /** The space bar slid: the selection moves, or an arrow key is reported and the box moves it. */
        void slide(int by) {
            from = to = to + by;
            tell(false, 40);
            p.send(p.settler.poll(p.now));
        }

        void select(int by) {
            to += by;
            tell(false, 40);
            p.send(p.settler.poll(p.now));
        }

        void backspace() {
            if (from == to) from--;
            type("", false, 100);
            p.send(p.settler.poll(p.now));
        }
    }

    @Test
    public void slidingTheSpaceBarMovesTheCursorThereAtOnceAndSendsNoFiller() {
        Keyboard k = new Keyboard("old words ");
        k.type("hello world", false, 100);
        k.p.wait_(2000);
        for (int i = 0; i < 5; i++) k.slide(-1);
        assertEquals("old words hello |world", k.p.pc.at());
        k.slide(2);
        assertEquals("old words hello wo|rld", k.p.pc.at());
        for (int i = 0; i < 12; i++) k.slide(-1);              // on past the words, through the filler
        assertEquals("old wo|rds hello world", k.p.pc.at());
        assertEquals(1, k.p.pc.typed.size());
    }

    @Test
    public void wordsTypedAfterACursorMoveGoWhereTheCursorIs() {
        Keyboard k = new Keyboard("");
        k.type("I the dog", false, 100);
        k.p.wait_(2000);
        k.slide(-7);
        k.type("saw ", true, 100);
        k.from -= 4;                                           // the guess is replaced
        k.type("see ", true, 100);
        k.from -= 4;
        k.type("saw ", false, 100);
        k.p.wait_(2000);
        assertEquals("I saw |the dog", k.p.pc.at());
        assertEquals(2, k.p.pc.typed.size());
    }

    @Test
    public void theCursorWaitsWhileWordsAreUnsettled() {
        Keyboard k = new Keyboard("");
        k.type("one", true, 100);
        k.slide(-2);
        assertTrue(k.p.pc.keys.isEmpty());
        assertTrue(k.p.pc.typed.isEmpty());
        k.tell(false, 100);
        k.p.wait_(2000);
        assertEquals("o|ne", k.p.pc.at());
    }

    @Test
    public void aSelectionIsShiftArrowsAndTypingReplacesIt() {
        Keyboard k = new Keyboard("");
        k.type("good dog", false, 100);
        k.p.wait_(2000);
        k.select(-1);
        k.select(-2);
        k.type("cat", false, 100);
        k.p.wait_(2000);
        assertEquals("good cat|", k.p.pc.at());
    }

    @Test
    public void backspaceIntoTheFillerTakesAwayWhatIsThereAtOnce() {
        Keyboard k = new Keyboard("abc");
        k.backspace();
        k.backspace();
        assertEquals("a|", k.p.pc.at());
        assertTrue(k.p.pc.typed.isEmpty());
    }

    @Test
    public void aWornBoxIsSetUpAgainAndNothingGoesOut() {
        Keyboard k = new Keyboard("a long line of older words");
        k.slide(-9);
        k.p.wait_(800);
        assertTrue(k.p.settler.worn(k.p.now));
        assertEquals(LEAD + TAIL, k.p.settler.lock());
        assertNull(k.p.settler.flush());
    }
}
