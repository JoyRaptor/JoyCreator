package com.fadcam.ui.faditor.export;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-8k: the steps an export goes through after the encoder is done, each with its own plain line
 * on the screen and in the notification (it used to say "Finalizing" and nothing else for minutes).
 * Pure Java (no Android), tested off the phone ({@code tools/jvm-harness/run-finishsteps.sh}).
 *
 * <p>The step reaches the editor on the progress broadcast that already exists: the line is the
 * phase text, the progress stays at 100 percent for the other listeners, and the item count carries
 * {@link #ITEMS_MARK} so the editor knows it is a finishing step.</p>
 */
public final class FinishingSteps {
    private FinishingSteps() {}

    public static final String JOIN = "join";          // chunked export: parts and sound joined
    public static final String LOUDNESS = "loudness";  // evening out the loudness (3 passes)
    public static final String CLEAN = "clean";        // Clean Audio chain (the same 3 passes)
    public static final String SAVE = "save";          // copy/move into the chosen folder
    public static final String DONE = "done";          // the "done" broadcast
    public static final String PRUNE = "prune";        // cache pruning, after "done"

    /** The item count a finishing-step progress broadcast carries (a real count is never negative). */
    public static final int ITEMS_MARK = -2;

    /** How many passes the loudness and Clean Audio steps run (measure, apply, check). */
    public static final int LOUDNESS_PASSES = 3;

    public static boolean isMark(int itemCount) {
        return itemCount == ITEMS_MARK;
    }

    /**
     * The finishing steps in the order they run. Clean Audio runs the loudness passes too, so when
     * both are on only "clean" shows. "done" always comes before "prune".
     */
    public static List<String> plan(boolean loudnessOn, boolean cleanOn, boolean chunked,
                                    boolean copyNeeded) {
        List<String> steps = new ArrayList<>();
        if (chunked) steps.add(JOIN);
        if (cleanOn) steps.add(CLEAN);
        else if (loudnessOn) steps.add(LOUDNESS);
        if (copyNeeded) steps.add(SAVE);
        steps.add(DONE);
        steps.add(PRUNE);
        return steps;
    }
}
