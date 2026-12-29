package com.fadcam.joyfolder;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

/** The Story Board's Undo and Redo: one step for each change, whoever made it. The newest is last in both. */
public final class StoryBoardSteps {
    private static final int MOST = 50;

    /** One change: the board to go to, what the change was, and whether Joybot made it (his "undo that" asks about the person's). */
    public static final class Step {
        final StoryBoard board;
        /** Undo only: the cards the change left on the board, to tell them from those pinned since from elsewhere. */
        final Set<String> after;
        /** Redo only: the board as Undo left it. Something else put on it since then must not be lost to a Redo. */
        final byte[] left;
        public final String said;
        public final boolean joybot;

        Step(StoryBoard board, Set<String> after, byte[] left, String said, boolean joybot) {
            this.board = board;
            this.after = after;
            this.left = left;
            this.said = said;
            this.joybot = joybot;
        }
    }

    private final ArrayDeque<Step> undos = new ArrayDeque<>(), redos = new ArrayDeque<>();

    /** A change was made to {@code after}; {@code before} is a copy from before it. What was undone cannot come back after that. */
    public void did(StoryBoard before, StoryBoard after, String said, boolean joybot) {
        undos.addLast(new Step(before, ids(after), null, said, joybot));
        while (undos.size() > MOST) undos.removeFirst();
        redos.clear();
    }

    /** What the next Undo (or Redo) is about, or null when there is none. {@code now} gives a board by its id. */
    public Step next(boolean redo, Function<String, StoryBoard> now) {
        Step s = (redo ? redos : undos).peekLast();
        if (s == null || !redo) return s;
        StoryBoard b = now.apply(s.board.id);
        if (b != null && Arrays.equals(b.toBytes(), s.left)) return s;
        redos.clear();
        return null;
    }

    /**
     * Takes the change back, or puts it back: the board to show and keep, or null when there is nothing to do. Undo
     * leaves what was pinned from elsewhere since; when the board has no room for that it is null too, and the step
     * stays ({@link #next} still gives it).
     */
    public StoryBoard press(boolean redo, Function<String, StoryBoard> now) {
        Step s = next(redo, now);
        if (s == null) return null;
        StoryBoard was = now.apply(s.board.id);
        StoryBoard to = redo || was == null ? s.board.copy() : s.board.undone(was, s.after);
        if (to == null) return null;
        (redo ? redos : undos).pollLast();
        if (was != null && redo) undos.addLast(new Step(was.copy(), ids(to), null, s.said, s.joybot));
        else if (was != null) redos.addLast(new Step(was.copy(), null, to.toBytes(), s.said, s.joybot));
        return to;
    }

    private static Set<String> ids(StoryBoard b) {
        Set<String> out = new HashSet<>();
        for (StoryBoard.Card c : b.cards()) out.add(c.id);
        return out;
    }

    /** The board is gone, and its steps with it. */
    public void forget(String id) {
        undos.removeIf(s -> s.board.id.equals(id));
        redos.removeIf(s -> s.board.id.equals(id));
    }
}
