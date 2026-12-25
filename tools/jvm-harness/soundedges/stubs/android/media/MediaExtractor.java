package android.media;
public class MediaExtractor {
    public static final int SEEK_TO_PREVIOUS_SYNC = 0;
    private Tape t;
    private long at;
    public void setDataSource(android.content.Context c, android.net.Uri u, java.util.Map<String, String> h) { t = Tape.now; }
    public int getTrackCount() { return 1; }
    public MediaFormat getTrackFormat(int i) {
        return new MediaFormat().with("mime", "audio/raw").with("sample-rate", t.rate).with("channel-count", t.channels);
    }
    public void selectTrack(int i) { }
    public void seekTo(long us, int how) { at = us / 1000 / Tape.PACKET_MS * Tape.PACKET_MS; }
    public long getSampleTime() { return at < t.ms ? at * 1000 : -1; }
    /** The packet says where it is; {@link MediaCodec} makes its sound. */
    public int readSampleData(java.nio.ByteBuffer b, int off) {
        if (at >= t.ms) return -1;
        b.putLong(0, at);
        return 8;
    }
    public boolean advance() { at += Tape.PACKET_MS; return at < t.ms; }
    public void release() { }
}
