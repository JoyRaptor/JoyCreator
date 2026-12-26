package cc.joycreator.portal;

import java.util.ArrayList;
import java.util.List;

/**
 * When the words in the phone's box go to the computer, and how the cursor there follows the one here. A keyboard and
 * a voice rewrite their guess many times, so nothing is sent while the keyboard is still composing, nor until the text
 * has stood still for {@link #PAUSE_MS} (or Send or Enter was pressed). The box keeps what was sent, so that a later
 * correction of it can be carried over exactly: take back from the first changed letter, type the rest.
 * <p>
 * Cursor moves (a space bar held and slid) go at once as arrow keys, but never while words are still waiting to go.
 * So that a keyboard has something to move through, the box may be padded with filler before and after ({@link
 * #pad}); filler is never sent, and taking some of it away is taking away what stands there on the computer.
 * {@link #lock} ends it all: what was sent is then never touched again. No Android here, so it is tested on the PC.
 */
final class TextSettler {

    /** Long enough for a voice keyboard to revise what it just wrote; short enough not to be waited for. */
    static final long PAUSE_MS = 1200;
    /** Long enough to go back with the space bar and put a word right; after this the box starts afresh. */
    static final long FORGET_MS = 120_000;

    /** What the computer has to do, in this order. Arrows: positive is right, negative left. */
    static final class Edit {
        /** A selection there is first let go, to its end; then these arrows, before taking back. */
        boolean collapse;
        int before;
        final int backspaces;
        final String text;
        /** Arrows after typing: {@code move} plain, then {@code select} with Shift held. */
        int move, select;

        Edit(int backspaces, String text) {
            this.backspaces = backspaces;
            this.text = text;
        }

        boolean empty() {
            return before == 0 && !collapse && backspaces == 0 && text.isEmpty() && move == 0 && select == 0;
        }
    }

    private String lead = "", tail = "";
    /** What the computer has, in the box's places, and where its selection runs from and its cursor is. */
    private String sent = "";
    private int farAnchor, far;
    private String box = "";
    private int anchor, caret;
    private boolean composing;
    private long since;
    /** After something failed: nothing goes by itself until Send or Enter. */
    private boolean held;

    /** Filler before and after the words. Starts afresh; the box should then hold {@link #start()}. */
    void pad(String before, String after) {
        lead = before;
        tail = after;
        held = false;
        fresh("");
    }

    /** What the box holds when there is nothing in it, and where its cursor then stands. */
    String start() {
        return lead + tail;
    }

    int startCaret() {
        return lead.length();
    }

    private void fresh(String rest) {
        sent = lead + tail;
        farAnchor = far = lead.length();
        box = lead + rest + tail;
        anchor = caret = lead.length() + rest.length();
        composing = false;
    }

    /** The box, with the cursor at the end of the words. */
    void feed(String text, boolean nowComposing, long now) {
        int end = text.length() - (text.endsWith(tail) ? tail.length() : 0);
        feed(text, end, end, nowComposing, now);
    }

    /** The box as it is now. Calling it again with nothing new changes nothing. */
    void feed(String text, int selectionFrom, int cursor, boolean nowComposing, long now) {
        int a = clamp(selectionFrom, text.length()), c = clamp(cursor, text.length());
        if (text.equals(box) && nowComposing == composing && a == anchor && c == caret) return;
        box = text;
        anchor = a;
        caret = c;
        composing = nowComposing;
        since = now;
    }

    private static int clamp(int n, int max) {
        return Math.max(0, Math.min(n, max));
    }

    /** What is ready to go, or null. */
    Edit poll(long now) {
        if (held || composing) return null;
        if (box.equals(sent)) return moved() ? take() : null;
        if (now - since < PAUSE_MS && !onlyFillerGone()) return null;
        return take();
    }

    /** Send or Enter: what stands in the box goes now. Null when the computer already has it. */
    Edit flush() {
        held = false;
        return box.equals(sent) && !moved() ? null : take();
    }

    private boolean moved() {
        return !lead.isEmpty() && (anchor != farAnchor || caret != far);
    }

    /** A backspace into the filler goes at once: it is a backspace, not words that may still change. */
    private boolean onlyFillerGone() {
        if (lead.isEmpty() || box.length() >= sent.length() || farAnchor != far || far > lead.length()) return false;
        int from = far - (sent.length() - box.length());
        return from >= 0 && box.equals(sent.substring(0, from) + sent.substring(far));
    }

    /** True while the box holds something the computer does not have, or may still change. */
    boolean pending() {
        return composing || !box.equals(sent);
    }

    /** True when the sent words have stood so long that they should be locked. */
    boolean stale(long now) {
        return !composing && !box.equals(start()) && box.equals(sent) && now - since >= FORGET_MS;
    }

    /** True when so much filler has been moved through or taken away that the box should be set up again. */
    boolean worn(long now) {
        return !lead.isEmpty() && !composing && anchor == caret && box.equals(sent) && now - since >= 700
                && (caret < lead.length() / 4 || box.length() - caret < tail.length() / 4);
    }

    /** Something else may have happened over there. Returns what the box should now hold: only words not yet sent. */
    String lock() {
        fresh(unsent());
        return box;
    }

    /** Words typed here that the computer does not have yet. */
    private String unsent() {
        int same = 0, most = Math.min(sent.length(), box.length());
        while (same < most && sent.charAt(same) == box.charAt(same)) same++;
        int end = 0;
        while (end < most - same && sent.charAt(sent.length() - 1 - end) == box.charAt(box.length() - 1 - end)) end++;
        if (same > 0 && same < box.length() && Character.isLowSurrogate(box.charAt(same))) same--;
        return box.substring(same, box.length() - end);
    }

    /** It did not all arrive. The box holds these words again; nothing is taken back over there for them. */
    void failed(String words) {
        fresh(words);
        held = true;
    }

    private Edit take() {
        String had = sent, want = box;
        Edit out;
        if (had.equals(want)) {
            out = new Edit(0, "");
        } else if (farAnchor != far && replacesSelection(want)) {
            // Typing over a selection takes its place, as it does on the computer.
            int lo = Math.min(farAnchor, far), hi = Math.max(farAnchor, far);
            String over = want.substring(lo, want.length() - (had.length() - hi));
            out = new Edit(over.isEmpty() ? 1 : 0, over);
            farAnchor = far = lo + over.length();
        } else {
            boolean collapse = farAnchor != far;
            if (collapse) farAnchor = far = Math.max(farAnchor, far);
            // What stood after the computer's cursor is normally still there: then only what is before it changed.
            String keep = had.substring(far);
            String oldHead, newHead;
            if (want.endsWith(keep)) {
                oldHead = had.substring(0, far);
                newHead = want.substring(0, want.length() - keep.length());
            } else {
                int end = 0, most = Math.min(had.length(), want.length());
                while (end < most && had.charAt(had.length() - 1 - end) == want.charAt(want.length() - 1 - end)) end++;
                if (end > 0 && Character.isLowSurrogate(had.charAt(had.length() - end))) end--;
                oldHead = had.substring(0, had.length() - end);
                newHead = want.substring(0, want.length() - end);
            }
            List<String> was = letters(oldHead), now = letters(newHead);
            int same = 0, chars = 0;
            while (same < was.size() && same < now.size() && was.get(same).equals(now.get(same))) {
                chars += was.get(same++).length();
            }
            out = new Edit(was.size() - same, newHead.substring(chars));
            out.collapse = collapse;
            out.before = steps(had, far, oldHead.length());
            farAnchor = far = newHead.length();
        }
        sent = want;
        if (lead.isEmpty()) farAnchor = far = want.length();
        else cursor(out);
        return out.empty() ? null : out;
    }

    private boolean replacesSelection(String want) {
        int lo = Math.min(farAnchor, far), hi = Math.max(farAnchor, far);
        return want.length() >= sent.length() - (hi - lo) && want.startsWith(sent.substring(0, lo))
                && want.endsWith(sent.substring(hi));
    }

    /** Bring the computer's cursor and selection to where they are here. */
    private void cursor(Edit out) {
        if (anchor == farAnchor && caret == far) return;
        if (farAnchor != far && anchor == farAnchor && caret != anchor) {       // a selection that grows or shrinks
            out.select = steps(sent, far, caret);
        } else {
            if (farAnchor != far) {                                              // let the old selection go first
                int lo = Math.min(farAnchor, far), hi = Math.max(farAnchor, far);
                boolean toEnd = Math.abs(anchor - hi) < Math.abs(anchor - lo);
                out.move += toEnd ? 1 : -1;
                far = toEnd ? hi : lo;
            }
            out.move += steps(sent, far, anchor);
            out.select = steps(sent, anchor, caret);
        }
        farAnchor = anchor;
        far = caret;
    }

    private static int steps(String s, int from, int to) {
        int lo = clamp(Math.min(from, to), s.length()), hi = clamp(Math.max(from, to), s.length());
        int n = letters(s.substring(lo, hi)).size();
        return to >= from ? n : -n;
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
