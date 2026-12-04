package com.fadcam.ui.faditor.undo;

import java.util.List;
import java.util.function.Consumer;

/**
 * Adds several things as ONE undo step. Each insert records its own action; every one after the first successful
 * insert is folded into it. An insert that fails records nothing, and nothing is ever folded into an earlier edit.
 */
public final class OneStepInsert {
    private OneStepInsert() { }

    public interface History {
        /** Changes whenever a step is recorded or amended. */
        int version();
        void mergeNextIntoTop();
        void clearMergeNextIntoTop();
    }

    public static <T> void run(List<T> items, History history, Consumer<T> insert) {
        boolean started = false;
        for (T item : items) {
            if (started) history.mergeNextIntoTop();
            int before = history.version();
            insert.accept(item);
            history.clearMergeNextIntoTop();
            started |= history.version() != before;
        }
    }
}
