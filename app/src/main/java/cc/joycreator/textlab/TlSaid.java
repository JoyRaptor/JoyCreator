package cc.joycreator.textlab;

import androidx.annotation.NonNull;

/** Reads a line {@link TextLabRoom#change} answered: a change that did nothing is never told as done (12-24). */
public final class TlSaid {
    private TlSaid() { }

    /** True for a line that says why it did nothing. */
    public static boolean refusal(@NonNull String said) {
        return said.startsWith("No slider called ") || said.startsWith("No piece called ") || said.startsWith("No font called ")
                || said.startsWith("No background called ") || said.startsWith("Not understood: ") || said.startsWith("This look's letters are glass tubes");
    }
}
