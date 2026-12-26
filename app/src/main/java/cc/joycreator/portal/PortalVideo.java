package cc.joycreator.portal;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

/** The engine's pictures of a watched screen (never JSON), passed on to whoever shows that watch. */
@Keep
final class PortalVideo {

    /** Called on engine threads: take what is needed and return. */
    interface Show {
        void started(String watch, int width, int height);

        void picture(String watch, boolean key, long timeUs, byte[] data);

        void ended(String watch);
    }

    static final PortalVideo INSTANCE = new PortalVideo();

    @Nullable private volatile Show show;

    private PortalVideo() { }

    void show(@Nullable Show to) {
        show = to;
    }

    /** Only if it still is the one. */
    void gone(Show was) {
        if (show == was) show = null;
    }

    @Keep
    public void started(String watch, int width, int height, byte[] config) {
        Show s = show;
        if (s != null) s.started(watch, width, height);
    }

    @Keep
    public void picture(String watch, int seq, long timeUs, boolean key, byte[] data) {
        Show s = show;
        if (s != null) s.picture(watch, key, timeUs, data);
    }

    @Keep
    public void ended(String watch) {
        Show s = show;
        if (s != null) s.ended(watch);
    }
}
