package androidx.media3.common;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class MediaItem {
    public static final class LocalConfiguration { public android.net.Uri uri; }
    public final LocalConfiguration localConfiguration = new LocalConfiguration();
    public static MediaItem fromUri(android.net.Uri uri) {
        MediaItem m = new MediaItem();
        m.localConfiguration.uri = uri;
        return m;
    }
}
