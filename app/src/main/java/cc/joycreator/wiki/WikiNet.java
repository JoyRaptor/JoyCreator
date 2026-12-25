package cc.joycreator.wiki;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The one door from the Wikipedia card to the network. The app's shared fetcher stands behind it; tests use recorded answers. */
public interface WikiNet {

    enum How { OK, NO_INTERNET, TOO_SLOW, BUSY, SITE_ERROR, TOO_BIG, WRONG_KIND, REFUSED, STOPPED }

    /** What came back. {@link #body} is there only when {@link #how} is OK. */
    final class Answer {
        @NonNull public final How how;
        @Nullable public final byte[] body;

        private Answer(@NonNull How how, @Nullable byte[] body) {
            this.how = how;
            this.body = body;
        }

        @NonNull public static Answer ok(@NonNull byte[] body) { return new Answer(How.OK, body); }

        @NonNull public static Answer failed(@NonNull How how) { return new Answer(how, null); }
    }

    /** Waits for the answer (never on the main thread). {@code picture}: an image is expected, else JSON. */
    @NonNull Answer get(@NonNull String address, boolean picture);

    /** Give up what is being waited for; its answer is then STOPPED. */
    void stop();
}
