package cc.joycreator.textlab;

import androidx.annotation.Nullable;

/**
 * Joybot's requests in the TextLab room: which change of a request makes its one undo step, and when picking another
 * look has to be refused. Pure Java: the JVM harness tests it.
 */
final class TlJoybotStep {

    @Nullable private String last;

    /** True for the first change of request {@code group}: it remembers how the look was. */
    boolean first(@Nullable String group) {
        if (group == null) return false;
        boolean first = !group.equals(last);
        last = group;
        return first;
    }

    /** Another look was put on screen (its undo list starts empty). */
    void lookReplaced() {
        last = null;   // the request's next change makes a step on the new look
    }

    /** True when putting another look on screen would throw away work nobody agreed to lose. */
    static boolean pickWouldLose(boolean unsaved, boolean titleLook, boolean discardAgreed) {
        // a title's look swaps as tapping a chip does: Studio still has the look the title wears
        return unsaved && !titleLook && !discardAgreed;
    }
}
