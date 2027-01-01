package android.media;

import android.content.Context;
import android.net.Uri;

import java.util.Map;

/** Harness stub: one track whose pieces play at the times it is given (PickedTest). Android's own says -1 for the track when none are left. */
public class MediaExtractor {
    private final long[] times;
    private final boolean stuck;
    private int at;
    /** @param stuck it says it went on, and stands on its last piece for ever */
    public MediaExtractor(boolean stuck, long... times) { this.stuck = stuck; this.times = times; }
    public MediaExtractor() { this(false); }
    public int getSampleTrackIndex() { return at < times.length ? 0 : -1; }
    public long getSampleTime() { return at < times.length ? times[at] : -1; }
    public boolean advance() {
        if (stuck && at == times.length - 1) return true;
        return ++at < times.length;
    }
    public void setDataSource(Context context, Uri uri, Map<String, String> headers) { }
    public int getTrackCount() { return 1; }
    public MediaFormat getTrackFormat(int i) { return null; }
    public static final int SEEK_TO_CLOSEST_SYNC = 2;
    public void seekTo(long us, int how) { at = 0; }
    public void selectTrack(int i) { }
    public void release() { }
}