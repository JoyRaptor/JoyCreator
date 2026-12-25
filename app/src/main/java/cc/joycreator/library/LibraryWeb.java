package cc.joycreator.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.web.SafeFetch;

import okhttp3.HttpUrl;

/** The library's downloads through the app's one web fetcher, held to the one website. */
public final class LibraryWeb implements LibraryFetch {

    private static final long LONGEST_MS = 60_000L;   // a large picture on a slow phone line

    private final SafeFetch web;
    @Nullable private volatile SafeFetch.Ask now;

    public LibraryWeb(@NonNull SafeFetch web) { this.web = web; }

    @NonNull
    @Override
    public byte[] get(@NonNull String url, int most) throws LibraryTrouble {
        HttpUrl at = HttpUrl.parse(url);
        if (at == null) throw new LibraryTrouble(LibraryTrouble.Kind.BAD_ADDRESS);
        SafeFetch.Ask ask = new SafeFetch.Ask(url).hosts(at.host()).atMost(most).within(LONGEST_MS);
        now = ask;
        SafeFetch.Got got = web.get(ask);
        if (got.answer == SafeFetch.Answer.OK) return got.bytes;
        throw new LibraryTrouble(why(got), got.sentToHost);
    }

    @Override
    public void stop() {
        SafeFetch.Ask ask = now;
        if (ask != null) ask.stop();
    }

    @NonNull
    private static LibraryTrouble.Kind why(@NonNull SafeFetch.Got got) {
        switch (got.answer) {
            case NO_INTERNET: return LibraryTrouble.Kind.NO_INTERNET;
            case TOO_BIG: return LibraryTrouble.Kind.TOO_BIG;
            case TOO_SLOW: return LibraryTrouble.Kind.TOO_SLOW;
            case REFUSED_ADDRESS:
                if (got.refused == SafeFetch.Refused.HOME) return LibraryTrouble.Kind.HOME_NETWORK;
                if (got.refused == SafeFetch.Refused.UNPROTECTED) return LibraryTrouble.Kind.NO_HTTPS;
                return LibraryTrouble.Kind.SENT_ELSEWHERE;   // the address itself was looked at before, so this is where it was sent on to
            default:
                if (got.status == 404 || got.status == 410) return LibraryTrouble.Kind.NOT_THERE;
                if (got.status == 401 || got.status == 403) return LibraryTrouble.Kind.REFUSED;
                return LibraryTrouble.Kind.SITE_ERROR;
        }
    }
}
