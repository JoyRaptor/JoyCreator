package cc.joycreator.library;

import androidx.annotation.NonNull;

/** The library's only way to the internet: one plain download. */
public interface LibraryFetch {

    /**
     * What is at {@code url}, at most {@code most} bytes. It stays on that website: a request passed on to another one
     * is {@link LibraryTrouble.Kind#SENT_ELSEWHERE}, and the other one is never asked.
     */
    @NonNull
    byte[] get(@NonNull String url, int most) throws LibraryTrouble;

    /** The person closed the library: end what is under way. */
    default void stop() { }
}
