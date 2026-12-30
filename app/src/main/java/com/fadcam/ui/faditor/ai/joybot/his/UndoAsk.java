package com.fadcam.ui.faditor.ai.joybot.his;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * "Undo that" in a room where Joybot's changes and the person's share one Undo list (owner's rule, 12-23: his Undo names what it
 * takes back, and never quietly takes the person's own). A step of Joybot's goes at once, by name. A step of the person's is
 * named and asked about first; the yes holds for that one step only, so whatever they do next is asked about afresh.
 */
public final class UndoAsk {
    private UndoAsk() { }

    /** A room's Undo (or Redo), pressed once if {@code gate} lets it; what it took back ("" = no name), null = there was nothing. */
    public interface Room<E extends Exception> { @Nullable String press(@NonNull WhoseStep gate) throws E; }

    /** What came of it: words for the person, whether something changed, and whether he is waiting for a yes. */
    public static final class Said {
        public final String words;
        public final boolean changed, asks;

        Said(String words, boolean changed, boolean asks) {
            this.words = words;
            this.changed = changed;
            this.asks = asks;
        }
    }

    /** The step he asked about, in which request, and whether the person pressed the card's yes. */
    @Nullable private static Object asked;
    private static String askedIn = "";
    private static boolean agreed;
    @Nullable private static String waiting;

    /**
     * @param request this request's token: a yes given in the same breath as the question is not the person's
     * @param saidYes the person's own words in this request are a yes to his question
     */
    @NonNull
    public static <E extends Exception> Said press(boolean redo, @NonNull String request, boolean saidYes, @NonNull Room<E> room) throws E {
        return press(redo, request, saidYes, room, null);
    }

    /** @param cant what to say when the room has a step and was let, yet leaves it (a full board has no room for what comes back) */
    @NonNull
    public static <E extends Exception> Said press(boolean redo, @NonNull String request, boolean saidYes, @NonNull Room<E> room,
                                                   @Nullable String cant) throws E {
        final String[] ask = {null};
        final Boolean[] his = {false};
        final boolean[] let = {false};
        String what = room.press((step, mine, name) -> {
            his[0] = mine;
            if (redo || Boolean.TRUE.equals(mine) || yes(step, request, saidYes)) return let[0] = true;
            ask[0] = question(mine, name);
            ask(step, request, ask[0]);
            return false;
        });
        if (ask[0] != null) return new Said(ask[0], false, true);
        forget();
        if (what == null && let[0] && cant != null) return new Said(cant, false, false);
        if (what == null) return new Said(redo ? "There's nothing to put back here." : "There's nothing to undo here.", false, false);
        return new Said(done(redo, his[0], what), true, false);
    }

    @NonNull
    static String question(@Nullable Boolean his, @Nullable String name) {
        // JoyBrush can't name every step, nor always say whose it is: then he says that
        if (blank(name)) return "I can't be sure that change is mine; it may be yours. Take it back anyway?";
        if (his == null) return "The last change here is “" + bare(name) + "”. I can't be sure it's mine; it may be yours. Take it back?";
        return "The last change here is yours, not mine: “" + bare(name) + "”. Take it back?";
    }

    @NonNull
    static String done(boolean redo, @Nullable Boolean his, @NonNull String what) {
        String whose = Boolean.TRUE.equals(his) ? "Joybot's change" : his == null || blank(what) ? "the last change" : "your change";
        return (redo ? "Put back " : "Took back ") + whose + (blank(what) ? "." : ": “" + bare(what) + "”.");
    }

    /** "Joybot: hide Hair" is "hide Hair" when the sentence already says whose it is. */
    @NonNull
    private static String bare(@NonNull String name) {
        String n = name.trim();
        return n.startsWith("Joybot: ") ? n.substring(8).trim() : n;
    }

    private static boolean blank(@Nullable String s) { return s == null || s.trim().isEmpty(); }

    private static synchronized boolean yes(@NonNull Object step, @NonNull String request, boolean saidYes) {
        return step.equals(asked) && (agreed || saidYes && !request.isEmpty() && !request.equals(askedIn));
    }

    private static synchronized void ask(@NonNull Object step, @NonNull String request, @NonNull String words) {
        asked = step;
        askedIn = request;
        agreed = false;
        waiting = words;
    }

    /** The person pressed "Take it back" on the card: the next press may take the step he asked about, and only that one. */
    public static synchronized void agree() { if (asked != null) agreed = true; }

    /** The person left it, or asked for something else. */
    public static synchronized void forget() {
        asked = null;
        askedIn = "";
        agreed = false;
        waiting = null;
    }

    /** The question the chat shows with its two buttons, once; null when none waits. */
    @Nullable
    public static synchronized String takeWaiting() {
        String w = waiting;
        waiting = null;
        return w;
    }
}
