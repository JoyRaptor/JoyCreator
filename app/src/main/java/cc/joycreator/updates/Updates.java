package cc.joycreator.updates;

import com.fadcam.BuildConfig;
import com.fadcam.FLog;

/** The app's one release check. Everything here blocks: call from a worker thread. */
public final class Updates {

    private static final String TAG = "Updates";
    private static final Fetcher FETCHER = new HttpFetcher();
    private static final UpdateChecker CHECKER = new UpdateChecker(FETCHER, BuildConfig.PLAY_BUILD);

    private Updates() { }

    public static UpdateAnswer check(String currentVersion) {
        UpdateAnswer answer = CHECKER.check(currentVersion);
        if (answer.failed) FLog.w(TAG, "The release feed could not be read");
        return answer;
    }

    /** The last answer that was not a failure, or null. */
    public static UpdateAnswer lastAnswer() {
        return CHECKER.lastAnswer();
    }

    /** The online release notes, or null. */
    static String onlineNotes() {
        return OnlineNotes.fetch(FETCHER, BuildConfig.PLAY_BUILD);
    }
}
