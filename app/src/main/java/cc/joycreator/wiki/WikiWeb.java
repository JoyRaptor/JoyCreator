package cc.joycreator.wiki;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.web.SafeFetch;

/** The real {@link WikiNet}: the app's one fetcher, held to Wikimedia's own sites. One for each question; stopped, it stays stopped. */
final class WikiWeb implements WikiNet {

    /** When Wikimedia said it is busy, nothing more is asked until then, whichever card asks. */
    private static volatile long quietUntil;
    private static final long LEAST_QUIET_S = 5, MOST_QUIET_S = 600;

    private final SafeFetch fetch;
    private final String agent;
    private boolean stopped;
    @Nullable private SafeFetch.Ask ask;

    WikiWeb(@NonNull SafeFetch fetch, @NonNull String version) {
        this.fetch = fetch;
        this.agent = WikiApi.userAgent(version);
    }

    @NonNull
    @Override
    public Answer get(@NonNull String address, boolean picture) {
        SafeFetch.Ask a = new SafeFetch.Ask(address).agent(agent).hosts(WikiApi.HOSTS)
                .types(picture ? "image/*" : "application/json")
                .atMost(picture ? SafeFetch.MOST_BYTES : 4L << 20)
                .within(picture ? 40_000L : 25_000L);
        synchronized (this) {
            if (stopped) return Answer.failed(How.STOPPED);
            ask = a;
        }
        if (SystemClock.elapsedRealtime() < quietUntil) return Answer.failed(How.BUSY);
        SafeFetch.Got got = fetch.get(a);
        if (got.answer == SafeFetch.Answer.BUSY) {
            quietUntil = SystemClock.elapsedRealtime() + quiet(got.retryAfterSeconds) * 1000L;
        }
        return got.answer == SafeFetch.Answer.OK ? Answer.ok(got.bytes) : Answer.failed(how(got.answer));
    }

    @Override
    public void stop() {
        SafeFetch.Ask a;
        synchronized (this) {
            stopped = true;
            a = ask;
        }
        if (a != null) a.stop();
    }

    /** As long as it asks, but not so long that a slip of the site shuts the card for the day. */
    static long quiet(long retryAfterSeconds) {
        return Math.max(LEAST_QUIET_S, Math.min(MOST_QUIET_S, retryAfterSeconds));
    }

    @NonNull
    static How how(@NonNull SafeFetch.Answer a) {
        switch (a) {
            case OK: return How.OK;
            case NO_INTERNET: return How.NO_INTERNET;
            case TOO_SLOW: return How.TOO_SLOW;
            case BUSY: return How.BUSY;
            case TOO_BIG: return How.TOO_BIG;
            case WRONG_TYPE: return How.WRONG_KIND;
            case REFUSED_ADDRESS: return How.REFUSED;
            case STOPPED: return How.STOPPED;
            default: return How.SITE_ERROR;
        }
    }
}
