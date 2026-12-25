package com.fadcam.ui.faditor.ai.actions;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.library.StoryBoardHands;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The open Story Board as actions (FLD-d2, owner 12-10: the ⋮ is gone, its actions live in Joybot's chat). They act
 * through {@link StoryBoardHands} on the board in front, the same calls its chat buttons make, so they work with no AI
 * connected (the buttons) and when asked in words (the AI). Each change is one step of the board's Undo; deleting a
 * board always asks the person on screen first.
 */
final class StoryBoardActions {
    private StoryBoardActions() { }

    private static final String FAMILY = "storyboard";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("storyboard_now", "Read the Story Board that is open")
                .help("Says which board is open, its cards in story order (name, note, tags) and the other boards."
                        + " Call it before answering about the board.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the Story Board")
                .build(), (c, a) -> ActionResult.unchanged(onMain(() -> board().describe())));

        r.add(ActionSpec.of("storyboard_explain", "Explain the Story Board")
                .help("Explains what a Story Board is for and how to use it, in a few plain lines.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the Story Board › Joybot › What is this?")
                .build(), (c, a) -> ActionResult.unchanged(EXPLAIN));

        r.add(ActionSpec.of("storyboard_new", "Start a new board")
                .help("Makes a new, empty Story Board and shows it. A board is one story: \"Saturday at the park\".")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Joybot › New board")
                .text("name", false, "The board's name (optional)")
                .build(), (c, a) -> changed(onMain(() -> board().newBoard(a.str("name")))));

        r.add(ActionSpec.of("storyboard_cards", "Move, note or tag cards")
                .help("Changes the open board's cards; one call is one Undo. lines, one each: \"move <card> to <place>\", \"remove <card>\""
                        + " (its file stays), \"note <card> = <words>\", \"tag <card> #<tag>\", \"untag <card> #<tag>\". <card> is its place as"
                        + " storyboard_now lists it, or its name.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › hold a card and drag, or tap it")
                .param("lines", ActionSpec.Type.STRING_LIST, true, "Lines like \"move 3 to 1\"")
                .build(), (c, a) -> {
                    java.util.List<String> lines = a.list("lines");
                    if (lines.isEmpty()) throw new ActionError("Say what to do with which card.");
                    java.util.List<String> said = onMain(() -> {
                        try { return withBoard().cards(lines); }
                        catch (com.fadcam.joyfolder.StoryBoardLines.Refused e) { throw new ActionError(e.getMessage()); }
                    });
                    boolean any = false;
                    for (String s : said) any |= !s.contains(" already ") && !s.contains(" has no tag ");
                    return any ? changed(String.join("\n", said)) : ActionResult.unchanged(String.join("\n", said) + " Nothing changed.");
                });

        r.add(ActionSpec.of("storyboard_rename", "Rename the board")
                .help("Gives the open board a new name.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Joybot › Rename")
                .text("name", false, "The new name (none: the rename box opens on the board)")
                .build(), (c, a) -> {
                    String n = a.str("name");
                    if (n == null || n.trim().isEmpty()) {
                        String said = onMain(() -> board().askRename());
                        c.route = "room";
                        return ActionResult.unchanged(said);
                    }
                    return changed(onMain(() -> withBoard().rename(n)));
                });

        r.add(ActionSpec.of("storyboard_note", "Add a note card")
                .help("Adds a note card at the end of the story (\"Music comes in here\"). In Studio it becomes a mark.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Joybot › Add a note")
                .text("words", false, "What the note says (none: a new note opens on the board to type in)")
                .build(), (c, a) -> {
                    String w = a.str("words");
                    if (w == null || w.trim().isEmpty()) {
                        String said = onMain(() -> board().askNote());
                        c.route = "room";
                        return ActionResult.unchanged(said);
                    }
                    return changed(onMain(() -> withBoard().addNote(w)));
                });

        r.add(ActionSpec.of("storyboard_switch", "Show another board")
                .help("Shows the board with this name.")
                .wing("APP", FAMILY).effect(Effect.READ).where("the Story Board › board name")
                .text("name", true, "The board's name")
                .build(), (c, a) -> ActionResult.unchanged(onMain(() -> board().switchTo(a.str("name")))));

        r.add(ActionSpec.of("storyboard_send", "Send the board to Studio")
                .help("Makes a new Studio project with the board's clips and pictures in story order; its notes become"
                        + " timeline marks. The board stays as it is.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Send to Studio")
                .build(), (c, a) -> {
                    String said = onMain(() -> board().send());
                    c.route = "room";
                    return ActionResult.unchanged(said);
                });

        r.add(ActionSpec.of("storyboard_look", "Change how the board looks")
                .help("pinboard: paper cards with tape on a cork-coloured board (the default); cards: the Library's flat"
                        + " cards; toggle: the other one.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Joybot › Look")
                .text("look", true, "pinboard, cards or toggle")
                .build(), (c, a) -> {
                    String l = a.str("look") == null ? "toggle" : a.str("look").trim().toLowerCase(java.util.Locale.ROOT);
                    // The board's Undo doesn't hold the look (it is the person's setting), so the way back is said, not promised.
                    String[] did = onMain(() -> {
                        StoryBoardHands.Board b = board();
                        boolean now = "pinboard".equals(b.look()), pin = "toggle".equals(l) ? !now : !l.startsWith("card");
                        return now == pin ? new String[]{null, b.look()} : new String[]{b.setLook(pin), now ? "pinboard" : "cards"};
                    });
                    return did[0] == null ? ActionResult.unchanged("The board already looks like that (" + did[1] + ").")
                            : changed(did[0] + "\n(Undo doesn't cover this: storyboard_look " + did[1] + " puts it back.)");
                });

        r.add(ActionSpec.of("storyboard_delete", "Delete the board")
                .help("Asks the person on the Story Board first, then moves the open board to Trash. The"
                        + " files on it are never touched.")
                .wing("APP", FAMILY).effect(Effect.DESTRUCTIVE).where("the Story Board › Joybot › Delete board")
                .build(), (c, a) -> {
                    String said = onMain(() -> board().askToDelete());
                    c.route = "room";
                    return ActionResult.unchanged(said);
                });

        r.add(ActionSpec.of("storyboard_undo", "Undo the last board change")
                .help("Takes back the last change to the open board (a move, a note, a tag, a card taken off, a rename)."
                        + " When that is the person's own it asks them first: pass its question on, and call it again only once they say yes."
                        + " With redo it puts back what was undone last.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the Story Board › Joybot › Undo")
                .flag("redo", false, "true to press Redo instead")
                .build(), (c, a) -> {
                    boolean redo = Boolean.TRUE.equals(a.bool("redo"));
                    return VisLabActions.undone(redo, gate -> onMain(() -> board().undo(redo, gate)), NO_ROOM);
                });
    }

    /** The one Undo a board refuses: cards were pinned since, and what would come back no longer fits beside them. */
    static final String NO_ROOM = "I can't undo that: the board is full (" + com.fadcam.joyfolder.StoryBoard.MAX_CARDS
            + " cards is the most), so there is no room for what would come back. Nothing changed.";

    static final String EXPLAIN = "A Story Board is where you plan a video before you edit it.\n"
            + "• Pin anything from the Library: on its sheet, tap Pin to Story Board.\n"
            + "• Each card shows its place in the story; hold one and drag to change the order.\n"
            + "• Tap a card for its note and tags; the chips at the top show one tag at a time.\n"
            + "• Note cards (\"music comes in here\") sit in the order like clips.\n"
            + "• After a change, Undo waits at the bottom for a moment, and Redo after an Undo; I have both too.\n"
            + "• Send to Studio makes a new project in that order, with your notes as marks. The board stays.\n"
            + "Ask me anything else about it.";

    // ── helpers ─────────────────────────────────────────────────────────────

    private interface OnMain<T> { T go() throws ActionError; }

    @NonNull
    private static StoryBoardHands.Board board() throws ActionError {
        StoryBoardHands.Board b = StoryBoardHands.open();
        if (b == null) throw new ActionError("No Story Board is open. Open one from the Library first.");
        return b;
    }

    /** The board in front with a board on it: a change to nothing must never be told as done. */
    @NonNull
    private static StoryBoardHands.Board withBoard() throws ActionError {
        StoryBoardHands.Board b = board();
        if (!b.hasBoard()) throw new ActionError("There is no board yet, so nothing changed. Make one first (storyboard_new).");
        return b;
    }

    @NonNull
    private static ActionResult changed(@NonNull String said) {
        return ActionResult.changed(said, new ArrayList<>());
    }

    /** Runs on the main thread (the board's views live there) and waits for the answer. */
    private static <T> T onMain(@NonNull OnMain<T> f) throws ActionError {
        if (Looper.myLooper() == Looper.getMainLooper()) return f.go();
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<ActionError> err = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        MAIN.post(() -> {
            try { out.set(f.go()); } catch (ActionError e) { err.set(e); } catch (RuntimeException e) {
                err.set(new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("That didn't work on the board", e)));
            } finally { latch.countDown(); }
        });
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new ActionError("The board didn't answer in time.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ActionError("Stopped.");
        }
        if (err.get() != null) throw err.get();
        return out.get();
    }
}
