package cc.joycreator.updates;

import java.io.IOException;

/** The newest release notes from the repository, for the update prompt. */
public final class OnlineNotes {

    private static final String URL =
            "https://raw.githubusercontent.com/JoyRaptor/JoyCreator/joy-creator/CHANGELOG.md";

    private OnlineNotes() { }

    /** Blocking. Null when there are no notes to show; the Play build never fetches. */
    public static String fetch(Fetcher fetcher, boolean playBuild) {
        if (playBuild) return null;
        try {
            HttpReply reply = fetcher.get(URL);
            return reply.ok() ? reply.body : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
