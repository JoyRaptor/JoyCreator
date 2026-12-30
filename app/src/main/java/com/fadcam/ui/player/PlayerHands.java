package com.fadcam.ui.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The open player, lent to Joybot (REB-REC, owner's picks 12-10: the old ⋮ sheet's actions live in Joybot's chat),
 * on the model of JoyBrush's JoybotHands. The player attaches itself while it is in front and detaches as it goes;
 * Joybot's buttons and tools call these and never touch the player's views. Main thread.
 */
public final class PlayerHands {

    /** What one action did: words for the chat, and how to take it back (null when there is nothing to undo). */
    public static final class Result {
        @NonNull public final String said;
        @Nullable public final Runnable undo;

        public Result(@NonNull String said, @Nullable Runnable undo) {
            this.said = said;
            this.undo = undo;
        }
    }

    /** Called back when an action that works in the background (Recently deleted) has finished. */
    public interface Then {
        void done(@NonNull Result r);
    }

    /** The open video and everything Joybot can do to it. */
    public interface Video {
        @NonNull String uri();
        @NonNull String name();
        long durationMs();
        long positionMs();
        float speed();
        boolean playsWithScreenOff();
        /** Minutes left on the sleep timer, 0 when none is set. */
        int sleepMinutesLeft();

        @NonNull Result share();
        @NonNull Result editInStudio();
        /** LIB-v5: asks for a new name on the player (a file of the Joy Creator folder only). */
        @NonNull Result askToRename();
        /** R-LI3: this name, straight away (the file keeps its type and its place). */
        void renameTo(@NonNull String name, @NonNull Then then);
        /** R-LI3: into this folder of the Joy Creator folder ("" is the top), straight away. */
        void moveTo(@NonNull String dir, @NonNull Then then);
        /** What is playing, as the Library knows it; null when it isn't a file of the Joy Creator folder. */
        @Nullable com.fadcam.ui.library.LibraryItem inFolder();
        /** LIB-v5: asks where it goes on the player (a file of the Joy Creator folder only). */
        @NonNull Result askToMove();
        /** LIB-v3: the Library, scrolled to it; the player closes. */
        @NonNull Result showInLibrary();
        /** LIB-m2: saves the exact frame showing now, full size, beside the video (the undo puts it in Trash). */
        void saveFrame(@NonNull com.fadcam.ui.library.VideoKeep.Picture kind, @NonNull Then then);
        /** LIB-m1: saves the video's sound as its own file beside it (the undo puts it in Trash). */
        void saveSound(@NonNull com.fadcam.ui.library.VideoKeep.Sound kind, @NonNull Then then);
        @NonNull Result info();
        /**
         * Asks the person on the player (Delete is always confirmed); on yes it moves the video to Recently deleted,
         * closes the player and offers Undo. Returns at once with what was asked.
         */
        @NonNull Result askToTrash();
        @NonNull Result keepPlayingWithScreenOff(boolean on);
        /** False when it plays (or can't); true when it is paused. */
        boolean paused();
        /** Its Play and Pause button, pressed only when it isn't already so. */
        @NonNull Result play(boolean on);
        /** The playhead to this moment (kept inside the video); the undo puts it back. */
        @NonNull Result seek(long ms);
        /** The player's own silence, off again. */
        @NonNull Result soundOn();
        /** 0 clears it. */
        @NonNull Result sleepTimer(int minutes);
        @NonNull Result setSpeed(float speed);
        /** How the player looks (PLAY-g4): one part of it, on or off now. */
        boolean look(@NonNull LookPart part);
        @NonNull Result setLook(@NonNull LookPart part, boolean on);

        // ── PTK-1, the player toolkit; PTK-r (12-18): edits are a recipe on the original ──
        /** True when the file has a picture (a sound file gets the sound tools only). */
        boolean hasPicture();
        /** False when what plays has no sound at all (the sound tools are not offered). */
        boolean hasSound();
        /** True when the file plays with edits on. */
        boolean edited();
        /**
         * Adds this edit to the file's recipe (the original is never changed, nothing is written beside it); the
         * player then shows the new version. The result's undo takes the edit off again. Shrink to send and GIF
         * write their file instead (the undo bins it).
         */
        void quickEdit(@NonNull com.fadcam.ui.player.edit.QuickEdit e, @NonNull java.util.Map<String, Double> values,
                       @NonNull java.util.Map<String, String> texts, @NonNull Then then);
        /** Android's file picker for a sound or a picture; {@code then} gets its uri and name (never called on a cancel). */
        void pickFile(boolean sound, @NonNull java.util.function.BiConsumer<String, String> then);
        /** A slider in the chat is being dragged: show its value on the player (a time, a speed, a tilt). */
        void preview(@NonNull com.fadcam.ui.player.edit.QuickEdit.Preview kind, double value);
        /** The drag ended: the player goes back to how it was (the playhead stays where it was dragged). */
        void previewEnd();
        /** Answers Joybot's offer to tidy older saved versions (removals go to Recently deleted). */
        void tidy(@NonNull com.fadcam.ui.player.edit.EditTrail.Choice c, @NonNull Then then);
        /** Writes the edited version as its own video beside the original (after a free-space check). */
        void saveAsNew(@NonNull Then then);
        /** Back to the original: every edit off; the undo puts them all back. */
        void revert(@NonNull Then then);
    }

    /** Something the chat shows next, left by the player or an action (PTK-1): a slider, a group of tools, an offer. */
    public static final class FollowUp {
        public enum Kind { SLIDER, GROUP, OFFER }
        @NonNull public final Kind kind;
        /** The tool (SLIDER) or the group (GROUP). */
        @Nullable public final String id;
        @Nullable public final com.fadcam.ui.player.edit.EditTrail.Offer offer;

        private FollowUp(@NonNull Kind kind, @Nullable String id, @Nullable com.fadcam.ui.player.edit.EditTrail.Offer offer) {
            this.kind = kind;
            this.id = id;
            this.offer = offer;
        }

        public static FollowUp slider(@NonNull String tool) { return new FollowUp(Kind.SLIDER, tool, null); }
        public static FollowUp group(@NonNull String group) { return new FollowUp(Kind.GROUP, group, null); }
        public static FollowUp offer(@NonNull com.fadcam.ui.player.edit.EditTrail.Offer o) { return new FollowUp(Kind.OFFER, null, o); }
    }

    @Nullable private static FollowUp followUp;

    /** Leaves something for the chat to show next (a newer one replaces it). */
    public static void followUp(@NonNull FollowUp f) { followUp = f; }

    /** What the chat should show next, once; null when nothing waits. */
    @Nullable
    public static FollowUp takeFollowUp() {
        FollowUp f = followUp;
        followUp = null;
        return f;
    }

    @Nullable private static Video open;
    /** Joybot's changes to the open video, newest last: one undo each (owner: one press, one step). */
    private static final java.util.ArrayDeque<Runnable> undos = new java.util.ArrayDeque<>();
    /** What each of Joybot's was ("speed change"); the person's own taps on the strip have none. */
    private static final java.util.WeakHashMap<Runnable, String> nouns = new java.util.WeakHashMap<>();

    private PlayerHands() {}

    static void attach(@NonNull Video v) { open = v; }

    static void detach(@NonNull Video v) {
        if (open != v) return;
        open = null;
        undos.clear();                       // each video's undos are its own
    }

    /** One change Joybot made, to take back later: {@code noun} is what his Undo calls it. */
    public static void remember(@NonNull Runnable undo, @NonNull String noun) {
        nouns.put(undo, noun);
        remember(undo);
    }

    /** What the newest change's Undo is called: "Undo Joybot's speed change", or plain "Undo" for the person's own. */
    @NonNull
    public static String undoWords() {
        String n = undos.isEmpty() ? null : nouns.get(undos.peekLast());
        return n == null ? "Undo" : com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.brief(n);
    }

    /** One change the person made on the player's own strip, to take back later. */
    public static void remember(@NonNull Runnable undo) {
        undos.addLast(undo);
        while (undos.size() > 20) undos.removeFirst();
    }

    /** The newest change still there to take back, or null: a card's Undo is only for its own change. */
    @Nullable
    public static Runnable newest() { return undos.peekLast(); }

    /** Takes back the newest change if {@code gate} lets it; what it was, null when there was none (or it was left). */
    @Nullable
    public static String undo(@NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) {
        Runnable u = undos.peekLast();
        if (u == null) return null;
        String n = nouns.get(u), what = n == null ? "the last edit on the player's strip" : n;
        if (!gate.may(u, n != null, what)) return null;
        undos.pollLast();
        u.run();
        return what;
    }

    /** The player in front, or null when none is open. */
    @Nullable
    public static Video open() { return open; }
}
