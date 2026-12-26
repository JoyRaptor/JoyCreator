package cc.joycreator.portal;

import java.util.ArrayList;
import java.util.List;

/**
 * When the words in the phone's box go to the computer. A keyboard and a voice rewrite their guess many times, so
 * nothing is sent while the keyboard is still composing, nor until the text has stood still for {@link #PAUSE_MS}
 * (or Send or Enter was pressed). The box keeps what was sent, so that a later correction of it can be carried over
 * exactly: take back from the first changed letter, type the rest. {@link #lock} ends that: what was sent is then
 * never touched again. No Android here, so it is tested on the PC.
 */
final class TextSettler {

    /** Long enough for a voice keyboard to revise what it just wrote; short enough not to be waited for. */
    static final long PAUSE_MS = 1200;
    /** A correction of sent words comes within seconds; after this the computer's copy is left alone. */
    static final long FORGET_MS = 15_000;

    /** What the computer has to do: take back this many letters, then type this. */
    static final class Edit {
        final int backspaces;
        final String text;

        Edit(int backspaces, String text) {
            this.backspaces = backspaces;
            this.text = text;
        }
    }

    private String sent = "";
    private String box = "";
    private boolean composing;
    private long since;
    /** After something failed: nothing goes by itself until Send or Enter. */
    private boolean held;

    /** The box as it is now. Calling it again with nothing new changes nothing. */
    void feed(String text, boolean nowComposing, long now) {
        if (text.equals(box) && nowComposing == composing) return;
        box = text;
        composing = nowComposing;
        since = now;
    }

    /** What is ready to go, or null. */
    Edit poll(long now) {
        if (held || composing || box.equals(sent) || now - since < PAUSE_MS) return null;
        return take();
    }

    /** Send or Enter: what stands in the box goes now. Null when the computer already has it. */
    Edit flush() {
        held = false;
        return box.equals(sent) ? null : take();
    }

    /** True while the box holds something the computer does not have, or may still change. */
    boolean pending() {
        return composing || !box.equals(sent);
    }

    /** True when the sent words have stood so long that they should be locked. */
    boolean stale(long now) {
        return !composing && !box.isEmpty() && box.equals(sent) && now - since >= FORGET_MS;
    }

    /** Something else may have happened over there. Returns what the box should now hold: only words not yet sent. */
    String lock() {
        String rest = "";
        if (box.length() > sent.length()) {
            int at = sent.length();
            if (at > 0 && at < box.length() && Character.isLowSurrogate(box.charAt(at))) at--;
            rest = box.substring(at);
        }
        sent = "";
        box = rest;
        composing = false;
        return rest;
    }

    /** It did not all arrive. The box holds these words again; nothing is taken back over there for them. */
    void failed(String words) {
        sent = "";
        box = words;
        composing = false;
        held = true;
    }

    private Edit take() {
        List<String> had = letters(sent), want = letters(box);
        int same = 0, chars = 0;
        while (same < had.size() && same < want.size() && had.get(same).equals(want.get(same))) {
            chars += had.get(same++).length();
        }
        Edit out = new Edit(had.size() - same, box.substring(chars));
        sent = box;
        return out;
    }

    /** What one press of Backspace takes away: a surrogate pair, a joined emoji, a flag or an accent goes whole. */
    static List<String> letters(String s) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            int start = i, first = s.codePointAt(i);
            i += Character.charCount(first);
            if (flag(first) && i < s.length() && flag(s.codePointAt(i))) i += Character.charCount(s.codePointAt(i));
            while (i < s.length()) {
                int c = s.codePointAt(i);
                if (c == 0x200D && i + 1 < s.length()) {          // joiner: it and what it joins
                    i += 1 + Character.charCount(s.codePointAt(i + 1));
                } else if (extends_(c)) {
                    i += Character.charCount(c);
                } else {
                    break;
                }
            }
            out.add(s.substring(start, i));
        }
        return out;
    }

    private static boolean flag(int c) {
        return c >= 0x1F1E6 && c <= 0x1F1FF;
    }

    private static boolean extends_(int c) {
        int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || c >= 0x1F3FB && c <= 0x1F3FF          // skin tones
                || c >= 0xE0020 && c <= 0xE007F;         // flag tags
    }
}
