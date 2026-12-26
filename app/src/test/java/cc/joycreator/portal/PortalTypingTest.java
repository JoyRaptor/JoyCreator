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

    /** The other end: applies the events, and counts how often anything was typed. */
    private static final class Computer implements PortalTyper.Out {
        final StringBuilder field = new StringBuilder();
        final List<String> typed = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        int full;

        @Override public String command(String json) {
            try {
                if (full > 0) {
                    full--;
                    return "{\"ok\":false,\"error\":\"That device is not keeping up.\"}";
                }
                JSONObject ev = new JSONObject(json).getJSONObject("args").getJSONArray("ev").getJSONObject(0);
                if ("text".equals(ev.getString("t"))) {
                    field.append(ev.getString("s"));
                    typed.add(ev.getString("s"));
                } else if (ev.getBoolean("down")) {
                    String k = ev.getString("k");
                    keys.add(k);
                    if ("backspace".equals(k) && field.length() > 0) {
                        List<String> l = TextSettler.letters(field.toString());
                        field.setLength(field.length() - l.get(l.size() - 1).length());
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
        p.pc.field.append("Dear all, ");                     // was there before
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
}
