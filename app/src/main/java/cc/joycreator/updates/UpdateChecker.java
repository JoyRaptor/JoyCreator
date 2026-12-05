package cc.joycreator.updates;

import java.io.IOException;

/** Looks at the release feed and remembers the last answer that could be read. */
public final class UpdateChecker {

    private final Fetcher fetcher;
    private final boolean playBuild;
    private volatile UpdateAnswer last;

    /** @param playBuild the store updates that build, so it never touches the network and offers nothing */
    public UpdateChecker(Fetcher fetcher, boolean playBuild) {
        this.fetcher = fetcher;
        this.playBuild = playBuild;
    }

    /** Blocking: call from a worker thread. */
    public UpdateAnswer check(String currentVersion) {
        UpdateAnswer answer = look(currentVersion);
        if (!answer.failed) last = answer;
        return answer;
    }

    /** The last answer that was not a failure, or null. */
    public UpdateAnswer lastAnswer() {
        return last;
    }

    private UpdateAnswer look(String currentVersion) {
        if (playBuild) return UpdateAnswer.nothing();
        try {
            HttpReply reply = fetcher.get(ReleaseFeed.FEED_URL);
            return reply.ok() ? ReleaseFeed.read(reply.body, currentVersion) : UpdateAnswer.failure();
        } catch (IOException | RuntimeException e) {
            return UpdateAnswer.failure();
        }
    }
}
